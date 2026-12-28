# Crimson Studio Code (`CS Code`)

**Crimson Studio Code — Lightweight FOSS Android Code Editor & Modular IDE**

Fast, lightweight, 100% open-source Android code editor replicating the base VS Code workbench (no bundled Python/C++/Rust compilers inside the APK). Pairs visually with CrimsonFS using slate-obsidian surfaces, sharp crimson accents, and **Crimson Liquid Glass** frosted chrome while keeping the code canvas razor-sharp and near-opaque.

- **Package ID:** `dev.cscode` (launcher short name: **CS Code**)
- **Extension Format:** `.csext` (sandboxed Blood → WebAssembly)
- **Target Architecture:** Android `arm64-v8a` (`minSdk 26`, `targetSdk 36`, `compileSdk 36`, `16 KiB` page-aligned)

## Stack
- **Core engine (`cscode-core`):** Blood `0.0.25` linked via `libcscode_core.so` (`android-arm64`) — strict file classifier, JSON line/column diagnostics & formatter, atomic writes, `LF`/`CRLF` conversion, bracket matching, bounded regex/literal search, and `.csext` ZIP/manifest validator (rejects zip-slip, symlinks, encrypted entries, and zip bombs).
- **Android shell (`android-app`):** Kotlin `2.2.21`, Jetpack Compose (`compose-bom:2026.01.00`), `sora-editor:0.24.4` + `language-textmate:0.24.4`, `haze-android:1.7.2` (with API 26–30 tinted fallback), `JetBrains Mono v2.304` (`OFL-1.1`).
- **Sandboxed extension runtime:** **`WAMR-2.4.6`** classic interpreter (`Apache-2.0 WITH LLVM-exception`, fetched & SHA-256 verified in Cloud CI) — zero AOT/JIT/WASI/libc-builtin/SIMD, `WAMR_BUILD_INSTRUCTION_METERING=1`, `max_memory_pages` cap (`64`/`128`/`256` = `4`/`8`/`16 MiB`), `2.5s` watchdog termination, 2-slot LRU cache. See [docs/CSEXT_ABI.md](docs/CSEXT_ABI.md) and [examples/json-tools-ext/](examples/json-tools-ext/).

## Features (`v0.1.0` Pre-release)
- **Explorer & Day-1 File Ops:** SAF folder picker (`ACTION_OPEN_DOCUMENT_TREE` with persisted permissions), "Open With" handoff, multi-select, Cut/Copy/Paste (recursive folders + self-into-descendant guard + conflict dialog), Rename (stem pre-selected), Delete confirm, New File/Folder, Collapse All, Hidden files toggle.
- **Multi-Tab Editor & Accessory Bar:** Floating glass tab strip with modified dots, close/others/saved, persistent session restore, Jump-to-Line, Find & Replace, pinned mobile coding accessory bar, `JetBrains Mono` / System Mono toggle, `insertSpaces`, `autoSave`, `bracketHighlight`, `formatOnSave`.
- **17 Built-In MIT TextMate Grammars:** HTML, CSS, JavaScript, JSON, Markdown, Blood, `.mcfunction`, `.ini`/`.cfg`, TOML, XML, YAML, GDScript, Python, C/C++, Rust, GLSL, and Shell synced dynamically across all **11 themes** (dark & light frosted glass).
- **Offline Sandboxed Preview & JS Console:** `https://cscode.local/` sandboxed `WebView` (`blockNetworkLoads = true`, nested relative path resolution clamped inside workspace root), XSS-escaped Markdown preview, and `Console` tab with level filters and Clear.
- **Command Palette & Workspace Search:** Floating Glass Elevated Command Palette (`Ctrl+Shift+P` / `Cmd` pill) with dynamic `.csext` extension commands; paginated workspace search powered by Blood `cscode_search_page` (`file://`) and a bounded streaming Kotlin fallback (`SAF content://`).
- **Extensions Manager:** Install `.csext`/`.zip` (or the bundled **JSON Tools** demo extension), explicit Permission Consent Dialog, Enable/Disable, Reload, Inspect `manifest.json`, `Probe API`, Uninstall.
- **Settings & 4-Step Onboarding:** Appearance & Crimson Liquid Glass (`Off / Balanced / High`), Editor, Workspace & Files, Extensions & Security limits, About & Open-Source Licenses.

## Pending On-Device Smoke Tests (`v0.1.0` Pre-release)
- Physical Android device install & runtime verification (Exynos/Snapdragon 60/120 Hz glass scrolling, soft-keyboard IME + accessory bar, `sora-editor` touch selection, SAF folder operations, nested HTML WebView preview, live `json-tools-ext.csext` execution).
- Explicit WAMR `max_memory_pages` OOM-exhaustion test fixture in CI (instruction-limit trap is already verified in CI; memory cap is wired in `cscode_wamr.c`).

## Privacy & Licensing
100% FOSS and local-only — zero Google Play Services, Firebase, AdMob, analytics, or proprietary SDKs.

See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) for full attribution (`MIT`, `LGPL-2.1`, `Apache-2.0`, `Apache-2.0 WITH LLVM-exception`, `OFL-1.1`).
