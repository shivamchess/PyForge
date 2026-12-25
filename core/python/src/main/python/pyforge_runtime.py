"""
PyForge embedded Python 3.13 runtime bootstrap.

Handles:
- Streaming stdout / stderr with write-through buffering and ANSI support
- Cooperative interactive stdin / input() / getpass()
- Asynchronous thread interruption via PyThreadState_SetAsyncExc (Ctrl+C)
- Matplotlib Agg plt.show() non-blocking PNG hook
- Pillow Image.show() native preview hook
- Socket localhost bind detection for Flask / HTTP / FastAPI servers
- Writable user site-packages integration
- AST syntax checking and local Jedi-style symbol completion
- Interactive REPL console (code.InteractiveConsole)
"""

from __future__ import annotations

import ast
import builtins
import code
import ctypes
import io
import json
import keyword
import os
import runpy
import socket
import sys
import threading
import traceback

_callback_sink = None
_active_thread_id: int | None = None
_user_site_dir: str | None = None
_repl_console: "PyForgeReplConsole | None" = None
_patched_hooks = False
_orig_input = builtins.input
_orig_socket_bind = socket.socket.bind
_server_threads: list[socket.socket] = []


class _CallbackStream(io.TextIOBase):
    def __init__(self, stream_name: str):
        super().__init__()
        self._stream_name = stream_name

    @property
    def encoding(self) -> str:
        return "utf-8"

    def writable(self) -> bool:
        return True

    def isatty(self) -> bool:
        return True

    def write(self, s: str) -> int:
        if not s:
            return 0
        text = s if isinstance(s, str) else str(s)
        sink = _callback_sink
        if sink is not None:
            if self._stream_name == "stdout":
                sink.onStdout(text)
            else:
                sink.onStderr(text)
        return len(text)

    def flush(self) -> None:
        return None


class _CallbackStdin(io.TextIOBase):
    @property
    def encoding(self) -> str:
        return "utf-8"

    def readable(self) -> bool:
        return True

    def readline(self, size: int = -1) -> str:
        val = _request_input("", masked=False)
        return val + "\n"


def _request_input(prompt: str = "", masked: bool = False) -> str:
    sink = _callback_sink
    if sink is None:
        raise EOFError("Interactive input unavailable")
    result = sink.requestInput(str(prompt or ""), bool(masked))
    if result is None:
        raise EOFError("EOF when reading a line")
    return str(result)


def _pyforge_input(prompt: str = "") -> str:
    return _request_input(prompt, masked=False)


def _pyforge_getpass(prompt: str = "Password: ", stream=None) -> str:
    return _request_input(prompt, masked=True)


def emit_event(kind: str, payload: dict) -> None:
    sink = _callback_sink
    if sink is not None:
        sink.onRuntimeEvent(kind, json.dumps(payload))


def emit_binary_image(kind: str, title: str, png_bytes: bytes, width: int, height: int) -> None:
    sink = _callback_sink
    if sink is not None:
        sink.onImageOutput(kind, title, png_bytes, int(width), int(height))


def _tracked_socket_bind(self, address):
    res = _orig_socket_bind(self, address)
    try:
        if isinstance(address, tuple) and len(address) >= 2:
            host, port = str(address[0]), int(address[1])
            if port > 0 and host in ("127.0.0.1", "0.0.0.0", "localhost", "::1", "::", ""):
                display_host = "127.0.0.1" if host in ("0.0.0.0", "::", "", "localhost") else host
                emit_event(
                    "local_port",
                    {
                        "host": display_host,
                        "port": port,
                        "url": f"http://{display_host}:{port}",
                    },
                )
    except Exception:
        pass
    return res


def _install_matplotlib_hook() -> None:
    try:
        import matplotlib

        matplotlib.use("Agg", force=True)
        import matplotlib.pyplot as plt

        if getattr(plt, "_pyforge_hooked", False):
            return

        def _pyforge_show(*args, **kwargs):
            fig_nums = plt.get_fignums()
            for idx, num in enumerate(fig_nums):
                fig = plt.figure(num)
                buf = io.BytesIO()
                dpi = int(max(fig.dpi, 150))
                fig.savefig(buf, format="png", dpi=dpi, bbox_inches="tight", facecolor=fig.get_facecolor())
                data = buf.getvalue()
                w_px = int(fig.get_figwidth() * dpi)
                h_px = int(fig.get_figheight() * dpi)
                title = f"Figure {num}"
                try:
                    if fig._suptitle is not None and fig._suptitle.get_text():
                        title = fig._suptitle.get_text()
                    elif fig.axes and fig.axes[0].get_title():
                        title = fig.axes[0].get_title()
                except Exception:
                    pass
                emit_binary_image("plot", title, data, w_px, h_px)
            plt.close("all")

        plt.show = _pyforge_show
        plt._pyforge_hooked = True
    except ImportError:
        pass
    except Exception as exc:
        sys.stderr.write(f"[pyforge] matplotlib hook warning: {exc}\n")


def _install_pillow_hook() -> None:
    try:
        from PIL import Image

        if getattr(Image.Image, "_pyforge_hooked", False):
            return

        def _pyforge_pil_show(self, title=None, command=None):
            buf = io.BytesIO()
            self.save(buf, format="PNG")
            emit_binary_image(
                "image",
                str(title or "Pillow Image"),
                buf.getvalue(),
                self.width,
                self.height,
            )

        Image.Image.show = _pyforge_pil_show
        Image.Image._pyforge_hooked = True
    except ImportError:
        pass
    except Exception as exc:
        sys.stderr.write(f"[pyforge] pillow hook warning: {exc}\n")


def _install_getpass_hook() -> None:
    try:
        import getpass

        getpass.getpass = _pyforge_getpass
    except Exception:
        pass


def configure(sink, user_site_dir: str, home_dir: str, mpl_cache_dir: str) -> dict:
    """Initialize global runtime hooks and writable user directories."""
    global _callback_sink, _user_site_dir, _patched_hooks
    _callback_sink = sink
    _user_site_dir = user_site_dir

    os.makedirs(user_site_dir, exist_ok=True)
    os.makedirs(home_dir, exist_ok=True)
    os.makedirs(mpl_cache_dir, exist_ok=True)

    os.environ["HOME"] = home_dir
    os.environ["MPLBACKEND"] = "Agg"
    os.environ["MPLCONFIGDIR"] = mpl_cache_dir
    os.environ["PYTHONUNBUFFERED"] = "1"
    os.environ["TERM"] = "xterm-256color"

    if user_site_dir not in sys.path:
        sys.path.insert(0, user_site_dir)

    sys.stdout = _CallbackStream("stdout")
    sys.stderr = _CallbackStream("stderr")
    sys.stdin = _CallbackStdin()
    builtins.input = _pyforge_input

    if not _patched_hooks:
        socket.socket.bind = _tracked_socket_bind
        _install_getpass_hook()
        _patched_hooks = True

    return {
        "python_version": sys.version.split()[0],
        "platform": sys.platform,
        "executable": sys.executable or "python3.13",
        "user_site": user_site_dir,
        "home": home_dir,
    }


def _lazy_install_visual_hooks(source: str) -> None:
    if "matplotlib" in source or "plt" in source or "pyplot" in source:
        _install_matplotlib_hook()
    if "PIL" in source or "Image" in source or "pillow" in source:
        _install_pillow_hook()


def run_script(script_path: str, args: list[str] | None = None, cwd: str | None = None) -> int:
    """Execute a Python script file as __main__ with clean argv/path handling."""
    global _active_thread_id
    abs_path = os.path.abspath(script_path)
    if not os.path.isfile(abs_path):
        sys.stderr.write(f"python: can't open file '{script_path}': No such file or directory\n")
        return 2

    target_cwd = os.path.abspath(cwd or os.path.dirname(abs_path))
    script_dir = os.path.dirname(abs_path)
    old_cwd = os.getcwd()
    old_argv = sys.argv[:]
    old_path = sys.path[:]
    exit_code = 0

    try:
        with open(abs_path, "r", encoding="utf-8", errors="replace") as fh:
            preview_src = fh.read()
        _lazy_install_visual_hooks(preview_src)

        os.chdir(target_cwd)
        if script_dir not in sys.path:
            sys.path.insert(0, script_dir)
        sys.argv = [abs_path] + [str(a) for a in (args or [])]
        _active_thread_id = threading.get_ident()

        runpy.run_path(abs_path, run_name="__main__")
    except SystemExit as exc:
        if exc.code is None:
            exit_code = 0
        elif isinstance(exc.code, int):
            exit_code = exc.code
        else:
            sys.stderr.write(str(exc.code) + "\n")
            exit_code = 1
    except KeyboardInterrupt:
        sys.stderr.write("\nKeyboardInterrupt\n")
        exit_code = 130
    except BaseException:
        traceback.print_exc(file=sys.stderr)
        exit_code = 1
    finally:
        _active_thread_id = None
        sys.argv = old_argv
        sys.path[:] = old_path
        try:
            os.chdir(old_cwd)
        except Exception:
            pass

    return exit_code


def run_code_string(code_str: str, filename: str = "<string>", cwd: str | None = None) -> int:
    global _active_thread_id
    old_cwd = os.getcwd()
    old_argv = sys.argv[:]
    exit_code = 0
    try:
        _lazy_install_visual_hooks(code_str)
        if cwd and os.path.isdir(cwd):
            os.chdir(cwd)
        sys.argv = ["-c"]
        _active_thread_id = threading.get_ident()
        compiled = compile(code_str, filename, "exec")
        ns = {"__name__": "__main__", "__file__": filename}
        exec(compiled, ns)
    except SystemExit as exc:
        exit_code = exc.code if isinstance(exc.code, int) else (0 if exc.code is None else 1)
    except KeyboardInterrupt:
        sys.stderr.write("\nKeyboardInterrupt\n")
        exit_code = 130
    except BaseException:
        traceback.print_exc(file=sys.stderr)
        exit_code = 1
    finally:
        _active_thread_id = None
        sys.argv = old_argv
        try:
            os.chdir(old_cwd)
        except Exception:
            pass
    return exit_code


class PyForgeReplConsole(code.InteractiveConsole):
    def __init__(self):
        super().__init__(locals={"__name__": "__main__", "__doc__": None})

    def write(self, data: str) -> None:
        sys.stderr.write(data)


def repl_reset() -> None:
    global _repl_console
    _repl_console = PyForgeReplConsole()


def repl_push(line: str) -> bool:
    """Returns True if more input is required ('...'), False if complete ('>>>')."""
    global _repl_console, _active_thread_id
    if _repl_console is None:
        _repl_console = PyForgeReplConsole()
    _lazy_install_visual_hooks(line)
    _active_thread_id = threading.get_ident()
    try:
        return bool(_repl_console.push(line))
    except KeyboardInterrupt:
        sys.stderr.write("\nKeyboardInterrupt\n")
        _repl_console.resetbuffer()
        return False
    except SystemExit:
        emit_event("repl_exit", {})
        return False
    finally:
        _active_thread_id = None


def interrupt_active_thread() -> bool:
    """Raise KeyboardInterrupt asynchronously in the active Python execution thread."""
    tid = _active_thread_id
    if tid is None:
        return False
    try:
        res = ctypes.pythonapi.PyThreadState_SetAsyncExc(
            ctypes.c_ulong(tid), ctypes.py_object(KeyboardInterrupt)
        )
        if res > 1:
            ctypes.pythonapi.PyThreadState_SetAsyncExc(ctypes.c_ulong(tid), None)
            return False
        return res == 1
    except Exception:
        return False


def check_syntax(source: str, filename: str = "<editor>") -> str:
    """Return JSON array of AST syntax diagnostics for sora-editor."""
    diagnostics = []
    if not source.strip():
        return json.dumps(diagnostics)
    try:
        ast.parse(source, filename=filename)
    except SyntaxError as exc:
        diagnostics.append(
            {
                "line": int(exc.lineno or 1),
                "column": int(exc.offset or 1),
                "endColumn": int((exc.end_offset or 0) if getattr(exc, "end_offset", None) else 0),
                "message": f"{exc.__class__.__name__}: {exc.msg}",
                "severity": "error",
            }
        )
    except Exception as exc:
        diagnostics.append(
            {
                "line": 1,
                "column": 1,
                "endColumn": 0,
                "message": str(exc),
                "severity": "error",
            }
        )
    return json.dumps(diagnostics)


def complete_code(source: str, line: int, column: int) -> str:
    """Lightweight offline Jedi-style completion using AST symbols + builtins + keywords."""
    lines = source.splitlines()
    if line < 1 or line > len(lines):
        prefix = ""
    else:
        row = lines[line - 1][:column]
        i = len(row) - 1
        while i >= 0 and (row[i].isalnum() or row[i] in "_."):
            i -= 1
        prefix = row[i + 1 :]

    candidates: list[dict] = []
    seen = set()

    def add(label: str, kind: str, detail: str = ""):
        if label in seen:
            return
        if prefix and not label.startswith(prefix.split(".")[-1]):
            return
        seen.add(label)
        candidates.append({"label": label, "kind": kind, "detail": detail})

    for kw in keyword.kwlist:
        add(kw, "keyword", "keyword")
    for b in dir(builtins):
        if not b.startswith("_"):
            add(b, "builtin", "builtin")

    try:
        tree = ast.parse(source)
        for node in ast.walk(tree):
            if isinstance(node, ast.FunctionDef):
                add(node.name, "function", f"def {node.name}(...)")
            elif isinstance(node, ast.ClassDef):
                add(node.name, "class", f"class {node.name}")
            elif isinstance(node, ast.Name) and isinstance(node.ctx, ast.Store):
                add(node.id, "variable", "local")
            elif isinstance(node, ast.Import):
                for alias in node.names:
                    add(alias.asname or alias.name.split(".")[0], "module", alias.name)
            elif isinstance(node, ast.ImportFrom):
                for alias in node.names:
                    add(alias.asname or alias.name, "symbol", f"from {node.module}")
    except SyntaxError:
        pass

    return json.dumps(candidates[:40])


def runtime_info() -> str:
    return json.dumps(
        {
            "pythonVersion": sys.version.split()[0],
            "fullVersion": sys.version,
            "implementation": sys.implementation.name,
            "platform": sys.platform,
            "sqliteVersion": __import__("sqlite3").sqlite_version,
            "userSite": _user_site_dir or "",
        }
    )
