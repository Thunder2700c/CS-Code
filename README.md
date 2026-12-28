# Crimson Studio Code (`CS Code`)

**Crimson Studio Code — Lightweight FOSS Android Code Editor & Modular IDE**

Fast, lightweight, 100% open-source Android code editor replicating the base VS Code workbench (no bundled Python/C++/Rust compilers inside the APK). Pairs visually with CrimsonFS using slate-obsidian surfaces, sharp crimson accents, and **Crimson Liquid Glass** frosted chrome while keeping the code canvas razor-sharp and near-opaque.

- **Latest Stable Release:** [Download `v0.2.1` (`app-release.apk`)](https://github.com/Thunder2700c/CS-Code/releases/tag/v0.2.1)
- **Final Pre-release Candidate:** [Download `v0.3.0` (`app-release.apk`)](https://github.com/Thunder2700c/CS-Code/releases/tag/v0.3.0)
- **Status:** **`v0.3.0` enters maintenance mode** (future updates only for bug fixes or explicitly requested features).
- **Package ID:** `dev.cscode` (launcher short name: **CS Code**)
- **Extension Format:** `.csext` (sandboxed Blood → WebAssembly)
- **Target Architecture:** Android `arm64-v8a` (`minSdk 26`, `targetSdk 36`, `compileSdk 36`, `16 KiB` page-aligned)

## Stack
- **Core engine (`cscode-core`):** Blood `0.0.25` linked via `libcscode_core.so` (`android-arm64`) — strict file classifier, JSON line/column diagnostics & formatter, atomic writes, `LF`/`CRLF` conversion, bracket matching, bounded regex/literal search, and `.csext` ZIP/manifest validator (rejects zip-slip, symlinks, encrypted entries, and zip bombs).
- **Android shell (`android-app`):** Kotlin `2.2.21`, Jetpack Compose (`compose-bom:2026.01.00`), `sora-editor:0.24.4` + `language-textmate:0.24.4`, `haze-android:1.7.2` (with API 26–30 tinted fallback), `JetBrains Mono v2.304` (`OFL-1.1`).
- **Sandboxed extension runtime:** **`WAMR-2.4.6`** classic interpreter (`Apache-2.0 WITH LLVM-exception`, fetched & SHA-256 verified in Cloud CI) — zero AOT/JIT/WASI/libc-builtin/SIMD, `WAMR_BUILD_INSTRUCTION_METERING=1`, `max_memory_pages` cap (`64`/`128`/`256` = `4`/`8`/`16 MiB`), `2.5s` watchdog termination, 2-slot LRU cache. Both instruction-limit traps and `max_memory_pages` OOM caps are verified in CI. See [docs/CSEXT_ABI.md](docs/CSEXT_ABI.md) and [examples/json-tools-ext/](examples/json-tools-ext/).

## Features (`v0.3.0`)
- **Reliability, Safety & Licensing:** Root MIT [LICENSE](LICENSE), full offline `LGPL-2.1` & `MIT` texts viewable in **Settings → Open-Source Licenses**, transactional `.csext` install with `.bak` rollback, structured WAMR error codes + `jbyteArray` JNI decoding + dynamic buffer sizing, on-device **Run Sandbox Self-Test**, and `filesDir/drafts/` crash/process-death draft & `Untitled-*` recovery with external-change conflict prompt.
- **S23 FE / Exynos 2200 Performance:** Lazy buffer snapshots (zero per-keystroke/recompose `text.toString()`), static backdrop by default (optional **Backdrop Motion** toggle) + power-of-two wallpaper downsampling, `64 KiB` streaming file copies, no eager subfolder counts, and `512 KiB` large-file live-check/identifier guard.
- **Editor QoL:** `Aa` case-sensitive toggle + inline regex syntax error display in Find bar, customizable Accessory Bar (toggle/reorder/reset), persistent bottom panel height preset (`C`/`N`/`T`), Line Spacing preset (`Compact`/`Normal`/`Relaxed`), and deduplicated max-15 **Recent Files** list.
- **Built-In Offline Code Hints & Snippets (ON by default):**
  - Full VS Code-style snippets + rich hints for **HTML** (HTML5 tags, void tags, attributes, `!`/`html5`/`linkcss`/`scriptsrc`), **CSS** (70 properties, values, `@media`/`:root`/`@keyframes`/`flexcenter`), and **JavaScript** (keywords, DOM/Web APIs, `clg`/`fn`/`afn`/`ael`/`tryc`/`imp`/`exp`).
  - Lightweight HTML context boost (`<tag ...>` attributes, `<style>` CSS, `<script>` JS), keyword lists for all 15 remaining built-in languages (`JSON`, `MD`, `PY`, `C`, `CPP`, `RS`, `GD`, `BLOOD`, `GLSL`, `SH`, `MCFN`, `TOML`, `YAML`, `XML`, `CFG`), plus active-file identifier collection.
  - Theme-synced popup across all 11 palettes, accept via tap / hardware `Tab` / `Enter` / pinned `Tab` accessory key, toggleable under **Settings → Editor → Code Completion / Hints**.
- **Zero-Friction Workspaces:** Instant default POSIX Projects Root (`/storage/emulated/0/CSCodeProjects` with optional `All Files Access`, automatic app-private fallback when ungranted), **New Project** templates (*Blank Folder*, *Web Starter*, *JSON Config*), 3-option **Open** menu (*My Projects* / *Device Storage* / *System SAF*), pinned **Recent Projects**, and instant `Untitled-N` tabs with inline Save + pre-save syntax mode picker.
- **Explorer & Day-1 File Ops:** Single-tap folder entry + clickable breadcrumbs, nested relative path creation (`pages/sub.html`), folder item counts + `>` chevrons, checkboxes hidden until multi-select mode, right-edge anchored `⋮` / long-press action menu (*Live Preview*, Open, Rename with stem pre-selected, Duplicate, Copy, Cut, `FileProvider` Open With/Share, Select Multiple, Delete), and recursive folder Copy/Paste with self-into-descendant guard + conflict dialog.
- **17 Built-In MIT TextMate Grammars:** HTML (full tag/punctuation/attribute/string/entity coloring), CSS, JavaScript, JSON, Markdown, Blood, `.mcfunction`, `.ini`/`.cfg`, TOML, XML, YAML, GDScript, Python, C/C++, Rust, GLSL, and Shell synced dynamically across all **11 themes** (dark & light frosted glass).
- **Offline Sandboxed Preview & JS Console:** `https://cscode.local/` sandboxed `WebView` (`blockNetworkLoads = true`, nested relative path resolution clamped inside workspace root), native empty state + **Preview `index.html`**, **Expand/Shrink** fullscreen toggle, themed offline **404** page for broken local links, XSS-escaped Markdown preview, and `Console` tab with level filters and Clear.
- **Command Palette, Search & Extensions:** Floating Glass Elevated Command Palette (`Ctrl+Shift+P` / `Cmd` pill, `imePadding()`, instant keyboard hide) with dynamic `.csext` commands; paginated workspace search (`Blood core` for `file://`, streaming `SAF fallback` for `content://`); `.csext` Extensions manager with bundled **JSON Tools** demo extension and explicit Permission Consent Dialog.
- **Android 16 Ready Back Stack:** Proper `BackHandler` hierarchy (dialogs → Command Palette → Fullscreen Preview / bottom panel → Explorer multi-select / parent folder → Editor → double-tap Back to exit).

## Privacy & Licensing
100% FOSS and local-only — zero Google Play Services, Firebase, AdMob, analytics, or proprietary SDKs.

See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) for full attribution (`MIT`, `LGPL-2.1`, `Apache-2.0`, `Apache-2.0 WITH LLVM-exception`, `OFL-1.1`).
