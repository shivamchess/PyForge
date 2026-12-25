# PyForge IDE

Native, offline-first Android Python IDE & runtime inspired by Pydroid 3 — built with **Kotlin**, **Jetpack Compose (BOM `2026.11.01`, Material 3 `1.5.0`)**, **AGP `9.5.3`**, **Chaquopy `17.2.0` (Python `3.13`)**, and **Rosemoe `sora-editor 0.24.7`**.

## Architecture

- `:app` — Application shell, Bento navigation, `MainActivity` (edge-to-edge, SAF & JIT permissions), `PyForgeForegroundService`, and `ShellCommandExecutor`.
- `:core:ui` — Obsidian (`#0B0D10`) / Slate (`#13171D`) / Cyan (`#22D3EE`) design tokens, bundled `JetBrains Mono`, hairline Bento cards, and custom vector icons.
- `:core:editor` — `sora-editor 0.24.7` with offline MIT TextMate grammars (`python`, `json`, `markdown`, `html`), sticky scroll lines, folding guides, bracket matching, `registerDiagnosticProvider()`, Find & Replace, multi-tab state, and pinned `ExtraKeyBar`.
- `:core:python` — Chaquopy `17.2.0` / Python `3.13`, prebuilt 16 KB-aligned scientific wheels (`numpy`, `pandas`, `pillow`, `matplotlib`) + `requests`/`beautifulsoup4`/`flask`, async `KeyboardInterrupt`, interactive `input()`/`getpass()`, Matplotlib `Agg` & Pillow hooks, pure-Python `turtle` bridge, AST syntax checker & completion hook, localhost port monitor, and `pyforge_pip.py`.
- `:core:terminal` — Pure-Kotlin 16 KB-safe ANSI/VT100 terminal emulator supporting 16/256/truecolor SGR, `\r` progress bars, interactive `input()`, `Ctrl+C`, history, text selection/copy, clickable tracebacks, and pinch-to-zoom.
- `:core:bridge` — Kotlin backend for `import android_bridge` (CameraX, Fused Location, Sensors, SAF, Clipboard, Haptics, Notifications, Battery/Network, TTS, Audio) with just-in-time runtime permissions.
- `:feature:workspace` — Bento dashboard, multi-file project explorer, zip-slip-safe SAF `.py`/`.zip` import & export, zoomable Matplotlib/Pillow `PlotViewerSheet`, native Compose Canvas `TurtleCanvasSheet`, and localhost `WebPreviewSheet`.
- `:feature:packages` — Honest two-tier package manager (live PyPI pure-Python installer with version pinning, cache stats, and live logs + transparent native wheel catalog).
- `:feature:snippets` — Offline searchable library covering Python Basics, Algorithms, File I/O, Matplotlib, Pillow, REST API, Flask, Turtle/2D Canvas, and `android_bridge`.

## Build

Requires JDK 21, Python 3.13, Android SDK `platforms;android-37.1`, and `build-tools;36.0.0`.

```bash
# Primary arm64-v8a debug APK
./gradlew :app:assembleDebug

# Include x86_64 for emulators
./gradlew :app:assembleDebug -Ppyforge.includeX86_64=true
```

## 16 KB Alignment & Licensing

- Verified `zipalign -c -P 16 -v 4` passes and **156/157** native `.so` libraries (all `lib/arm64-v8a/*.so`, Python 3.13 runtime, NumPy, Pandas, etc.) are `0x4000` (16 KB) aligned.
- Known upstream exception: `chaquopy/lib/libfreetype.so` (`chaquopy-freetype==2.9.1-2`, pulled by Pillow & Matplotlib) is `0x1000` (4 KB) aligned — tracked in `chaquo/chaquopy#1171`.

See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and `.github/workflows/build-apk.yml`.
