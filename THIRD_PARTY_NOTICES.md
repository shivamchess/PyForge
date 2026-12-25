# Third-Party Notices & Licensing

PyForge integrates the following open-source libraries and assets:

| Component | License | Notes |
| --- | --- | --- |
| `io.github.rosemoe:editor` & `language-textmate` (`0.24.7`) | **LGPL-2.1** | Dynamic AAR library dependency for code editor core & TextMate highlighting. Source: https://github.com/Rosemoe/sora-editor |
| `com.chaquo.python` (`17.2.0`) | **MIT** | Embedded Python 3.13 build plugin and runtime bridge. Source: https://github.com/chaquo/chaquopy |
| CPython `3.13` & stdlib | **PSF-2.0** | Embedded Python interpreter with SQLite FTS5. Source: https://www.python.org |
| NumPy `1.26.2`, Pandas `2.1.3`, Pillow `11.0.0`, Matplotlib `3.8.4` | **BSD-3 / HPND / PSF-like** | Prebuilt `cp313` `android_24_arm64_v8a` wheels from Chaquopy index (`https://chaquo.com/pypi-13.1/`). |
| Requests, BeautifulSoup4, Flask | **Apache-2.0 / MIT / BSD-3** | Pre-bundled pure-Python libraries. |
| VS Code TextMate Grammars (`python`, `json`, `markdown`, `html`) | **MIT** | Bundled from `microsoft/vscode` (`MagicPython`). |
| JetBrains Mono (`Regular`, `Medium`, `Bold`, `Italic`) | **SIL Open Font License 1.1** | Bundled offline in `core/ui/src/main/res/font/`. |
| AndroidX / Jetpack Compose / CameraX / Material 3 | **Apache-2.0** | Official Google Jetpack libraries. |

## Terminal Emulator Design Decision (No GPL-3.0 / 16 KB Safe)

`com.termux.termux-app:terminal-emulator:0.118.0` (GPL-3.0) was evaluated and intentionally **not bundled** because its prebuilt `libtermux.so` uses `0x1000` (4 KB) ELF `LOAD` segment alignment, which violates Android 15+/16/17 16 KB memory page-size requirements and crashes under 16 KB kernels.

PyForge instead ships a clean-room, pure-Kotlin ANSI/VT100 terminal emulator & interactive session host in `:core:terminal` with zero native `.so` binaries and no GPL-3.0 obligations.

## 16 KB Page-Size Verification Note

Auditing the compiled `arm64-v8a` APK (`app-debug.apk`):
- `zipalign -c -P 16 -v 4` passes cleanly.
- **156 / 157** bundled `.so` files (including all `lib/arm64-v8a/*.so`, `bootstrap-native/arm64-v8a/*.so`, `numpy`, and `pandas`) have ELF `LOAD` segment alignment `>= 0x4000` (16 KB).
- **1 known upstream exception:** `assets/chaquopy/requirements-common.imy!/chaquopy/lib/libfreetype.so` (`chaquopy-freetype==2.9.1-2`, required transitively by both `pillow==11.0.0` and `matplotlib==3.8.4`) is `0x1000` (4 KB) aligned — tracked upstream in `chaquo/chaquopy#1171`. On strict 16 KB kernel devices, avoid `PIL._imagingft` / `matplotlib.ft2font` until Chaquopy publishes a 16 KB-rebuilt `chaquopy-freetype` wheel.

