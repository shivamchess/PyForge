"""
Honest two-tier pure-Python runtime package manager (pip) for PyForge.

Tier 1 (Live Runtime Pip):
  Resolves pure-Python wheels (*-none-any.whl) from PyPI's JSON API, downloads
  into cache_dir with live streaming logs, extracts into writable user_site,
  writes RECORD tracking, and supports recursive dependency install, version
  pinning (pkg==1.2.3), uninstall, metadata lookup, and wheel cache stats.

Tier 2 (Native C/C++/Rust Extensions):
  Android enforces W^X / SELinux exec restrictions on writable app data dirs
  and lacks a default host compiler. Native extensions (numpy, pandas, pillow,
  matplotlib) are therefore bundled at APK build time via Chaquopy with 16 KB
  page-aligned .so binaries. Packages without a cp313 Android wheel (such as
  scipy or pydantic-core) are honestly flagged instead of faking compilation.
"""

from __future__ import annotations

import csv
import importlib
import importlib.metadata
import json
import os
import re
import shutil
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile


def _normalize(name: str) -> str:
    return re.sub(r"[-_.]+", "-", name).lower().strip()


def _parse_spec(spec: str) -> tuple[str, str | None]:
    spec = spec.strip()
    if "==" in spec:
        name, ver = spec.split("==", 1)
        return name.strip(), ver.strip()
    m = re.match(r"^([A-Za-z0-9_.\-]+)", spec)
    return (m.group(1) if m else spec), None


def _is_pure_python_wheel(filename: str) -> bool:
    return filename.endswith(".whl") and ("-none-any.whl" in filename)


def _fetch_json(url: str, timeout: int = 20) -> dict:
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "PyForge-IDE/1.0 (Android Chaquopy 3.13)"},
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def _check_chaquopy_index(pkg_name: str, abi: str = "arm64_v8a") -> str | None:
    norm = _normalize(pkg_name)
    url = f"https://chaquo.com/pypi-13.1/{norm}/"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "PyForge-IDE/1.0"})
        with urllib.request.urlopen(req, timeout=10) as resp:
            html = resp.read().decode("utf-8", errors="ignore")
        matches = re.findall(rf"{re.escape(norm.replace('-', '_'))}[^\"<>]*cp313[^\"<>]*{abi}\.whl", html, re.I)
        if not matches:
            matches = re.findall(rf"[^\"<>]*cp313[^\"<>]*{abi}\.whl", html, re.I)
        return matches[-1] if matches else None
    except Exception:
        return None


def _emit(log_cb, level: str, message: str) -> None:
    if log_cb is not None:
        log_cb.onLog(level, message)


def _extract_req_name(req_str: str) -> str | None:
    # Ignore optional extras & markers targeting other platforms/older Python
    if ";" in req_str:
        base, marker = req_str.split(";", 1)
        marker_l = marker.lower()
        if "extra ==" in marker_l or "extra==" in marker_l:
            return None
        if "win32" in marker_l and "android" not in marker_l:
            return None
        if "darwin" in marker_l or "sys_platform == 'cygwin'" in marker_l:
            return None
        if "python_version <" in marker_l:
            m = re.search(r"python_version\s*<\s*['\"](\d+\.\d+)", marker_l)
            if m:
                try:
                    maj, mn = [int(x) for x in m.group(1).split(".")]
                    if (3, 13) >= (maj, mn):
                        return None
                except ValueError:
                    pass
    else:
        base = req_str
    base = re.sub(r"\[[^\]]*\]", "", base).strip()
    m = re.match(r"^([A-Za-z0-9_.\-]+)", base)
    return m.group(1) if m else None


def install_package(spec: str, user_site: str, cache_dir: str, log_cb=None, _visited=None) -> str:
    """Install a pure-Python package (+ pure-Python deps) from PyPI into user_site."""
    if _visited is None:
        _visited = set()

    os.makedirs(user_site, exist_ok=True)
    os.makedirs(cache_dir, exist_ok=True)
    if user_site not in sys.path:
        sys.path.insert(0, user_site)

    raw_name, pinned_version = _parse_spec(spec)
    norm = _normalize(raw_name)
    if norm in _visited:
        return json.dumps({"ok": True, "package": norm, "skipped": True})
    _visited.add(norm)

    if pinned_version is None and _is_already_installed(norm):
        _emit(log_cb, "info", f"Requirement already satisfied: {raw_name}")
        return json.dumps({"ok": True, "package": raw_name, "alreadyInstalled": True})

    url = (
        f"https://pypi.org/pypi/{urllib.parse.quote(raw_name)}/{urllib.parse.quote(pinned_version)}/json"
        if pinned_version
        else f"https://pypi.org/pypi/{urllib.parse.quote(raw_name)}/json"
    )

    _emit(log_cb, "info", f"Collecting {spec} from PyPI...")
    try:
        meta = _fetch_json(url)
    except urllib.error.HTTPError as exc:
        msg = f"PyPI lookup failed for '{spec}' (HTTP {exc.code})"
        _emit(log_cb, "error", msg)
        return json.dumps({"ok": False, "error": msg})
    except Exception as exc:
        msg = f"Network error fetching '{spec}': {exc}"
        _emit(log_cb, "error", msg)
        return json.dumps({"ok": False, "error": msg})

    info = meta.get("info", {})
    version = info.get("version", pinned_version or "")
    files = meta.get("urls") or meta.get("releases", {}).get(version, [])
    pure_wheels = [f for f in files if _is_pure_python_wheel(f.get("filename", ""))]

    if not pure_wheels:
        android_whl = _check_chaquopy_index(raw_name)
        if android_whl:
            msg = (
                f"'{raw_name}' contains native C/C++ binaries (not pure Python). "
                f"A cp313 wheel exists on Chaquopy's index ({android_whl}), "
                f"but Android W^X policies require bundling native .so libraries at APK build time."
            )
            _emit(log_cb, "warn", msg)
            return json.dumps({"ok": False, "error": msg, "tier": "native_prebuilt", "wheel": android_whl})
        msg = (
            f"'{raw_name}' has no pure-Python wheel (*-none-any.whl) and no cp313 Android wheel "
            f"in Chaquopy's index. Native C/C++/Rust compilation is unsupported on Android; "
            f"use Termux/PRoot for full toolchain builds."
        )
        _emit(log_cb, "error", msg)
        return json.dumps({"ok": False, "error": msg, "tier": "toolchain_required"})

    # Prefer py3-none-any over py2.py3-none-any
    pure_wheels.sort(key=lambda w: 0 if "py3-none-any" in w["filename"] else 1)
    wheel = pure_wheels[0]
    whl_name = wheel["filename"]
    whl_url = wheel["url"]
    whl_path = os.path.join(cache_dir, whl_name)

    if not os.path.isfile(whl_path):
        _emit(log_cb, "info", f"Downloading {whl_name} ({(wheel.get('size', 0) / 1024.0):.1f} KB)...")
        try:
            req = urllib.request.Request(whl_url, headers={"User-Agent": "PyForge-IDE/1.0"})
            with urllib.request.urlopen(req, timeout=60) as resp, open(whl_path, "wb") as out:
                while True:
                    chunk = resp.read(65536)
                    if not chunk:
                        break
                    out.write(chunk)
        except Exception as exc:
            if os.path.exists(whl_path):
                os.remove(whl_path)
            msg = f"Failed to download {whl_name}: {exc}"
            _emit(log_cb, "error", msg)
            return json.dumps({"ok": False, "error": msg})
    else:
        _emit(log_cb, "info", f"Using cached {whl_name}")

    # Recursively resolve pure-Python runtime dependencies
    requires = info.get("requires_dist") or []
    for req_str in requires:
        dep_name = _extract_req_name(req_str)
        if dep_name and not _is_already_installed(_normalize(dep_name)):
            res_raw = install_package(dep_name, user_site, cache_dir, log_cb, _visited)
            res = json.loads(res_raw)
            if not res.get("ok"):
                _emit(log_cb, "warn", f"Skipped optional/native dependency '{dep_name}': {res.get('error')}")

    _emit(log_cb, "info", f"Installing {whl_name} into user site-packages...")
    try:
        with zipfile.ZipFile(whl_path, "r") as zf:
            zf.extractall(user_site)
        importlib.invalidate_caches()
    except Exception as exc:
        msg = f"Failed extracting {whl_name}: {exc}"
        _emit(log_cb, "error", msg)
        return json.dumps({"ok": False, "error": msg})

    _emit(log_cb, "success", f"Successfully installed {info.get('name', raw_name)}=={version}")
    return json.dumps(
        {
            "ok": True,
            "package": info.get("name", raw_name),
            "version": version,
            "wheel": whl_name,
        }
    )


def _is_already_installed(norm_name: str) -> bool:
    for dist in importlib.metadata.distributions():
        d_name = _normalize(dist.metadata.get("Name", "") or "")
        if d_name == norm_name:
            return True
    return False


def uninstall_package(pkg_name: str, user_site: str, log_cb=None) -> str:
    norm = _normalize(pkg_name)
    user_site_abs = os.path.abspath(user_site)
    target_dist = None

    for dist in importlib.metadata.distributions(path=[user_site_abs]):
        d_name = _normalize(dist.metadata.get("Name", "") or "")
        if d_name == norm:
            target_dist = dist
            break

    if target_dist is None:
        if _is_already_installed(norm):
            msg = f"'{pkg_name}' is bundled read-only in the APK and cannot be uninstalled at runtime."
            _emit(log_cb, "warn", msg)
            return json.dumps({"ok": False, "error": msg})
        msg = f"Package '{pkg_name}' is not installed in user site-packages."
        _emit(log_cb, "error", msg)
        return json.dumps({"ok": False, "error": msg})

    removed = 0
    dist_path = str(getattr(target_dist, "_path", ""))
    record_file = os.path.join(dist_path, "RECORD") if dist_path else ""
    dirs_to_check = set()

    if record_file and os.path.isfile(record_file):
        with open(record_file, "r", encoding="utf-8", errors="ignore") as fh:
            for row in csv.reader(fh):
                if not row:
                    continue
                rel = row[0]
                full = os.path.normpath(os.path.join(user_site_abs, rel))
                if full.startswith(user_site_abs) and os.path.isfile(full):
                    os.remove(full)
                    removed += 1
                    dirs_to_check.add(os.path.dirname(full))

    if dist_path and os.path.isdir(dist_path) and os.path.abspath(dist_path).startswith(user_site_abs):
        shutil.rmtree(dist_path, ignore_errors=True)

    for d in sorted(dirs_to_check, key=len, reverse=True):
        try:
            if d.startswith(user_site_abs) and d != user_site_abs and not os.listdir(d):
                os.rmdir(d)
        except OSError:
            pass

    importlib.invalidate_caches()
    _emit(log_cb, "success", f"Uninstalled {pkg_name} ({removed} files removed)")
    return json.dumps({"ok": True, "package": pkg_name, "removedFiles": removed})


def list_installed(user_site: str) -> str:
    user_abs = os.path.abspath(user_site)
    seen: dict[str, dict] = {}
    for dist in importlib.metadata.distributions():
        name = dist.metadata.get("Name") or "unknown"
        norm = _normalize(name)
        version = dist.version or ""
        summary = (dist.metadata.get("Summary") or "").strip()
        loc = str(getattr(dist, "_path", ""))
        is_user = os.path.abspath(loc).startswith(user_abs) if loc else False
        entry = {
            "name": name,
            "version": version,
            "summary": summary[:120],
            "source": "user" if is_user else "bundled",
        }
        # Prefer user override if same package appears in both
        if norm not in seen or is_user:
            seen[norm] = entry

    items = sorted(seen.values(), key=lambda x: x["name"].lower())
    return json.dumps(items)


def search_pypi(query: str) -> str:
    """Query exact PyPI project metadata (PyPI retired XML-RPC search; uses JSON API)."""
    q = query.strip()
    if not q:
        return json.dumps([])
    try:
        meta = _fetch_json(f"https://pypi.org/pypi/{urllib.parse.quote(q)}/json", timeout=10)
        info = meta.get("info", {})
        files = meta.get("urls", [])
        pure = any(_is_pure_python_wheel(f.get("filename", "")) for f in files)
        return json.dumps(
            [
                {
                    "name": info.get("name", q),
                    "version": info.get("version", ""),
                    "summary": (info.get("summary") or "")[:140],
                    "tier": "pure_python" if pure else "native_check",
                }
            ]
        )
    except Exception:
        return json.dumps([])


def cache_stats(cache_dir: str, user_site: str) -> str:
    def dir_size(path: str) -> tuple[int, int]:
        total = 0
        count = 0
        if not os.path.isdir(path):
            return 0, 0
        for root, _, files in os.walk(path):
            for fn in files:
                fp = os.path.join(root, fn)
                try:
                    total += os.path.getsize(fp)
                    count += 1
                except OSError:
                    pass
        return total, count

    c_bytes, c_files = dir_size(cache_dir)
    u_bytes, u_files = dir_size(user_site)
    return json.dumps(
        {
            "cacheBytes": c_bytes,
            "cacheFiles": c_files,
            "userSiteBytes": u_bytes,
            "userSiteFiles": u_files,
        }
    )


def clear_cache(cache_dir: str) -> int:
    freed = 0
    if not os.path.isdir(cache_dir):
        return 0
    for fn in os.listdir(cache_dir):
        fp = os.path.join(cache_dir, fn)
        if os.path.isfile(fp):
            try:
                freed += os.path.getsize(fp)
                os.remove(fp)
            except OSError:
                pass
    return freed
