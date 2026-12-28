# Crimson Studio Code (`CS Code`)

**Crimson Studio Code — Lightweight FOSS Android Code Editor & Modular IDE**

Fast, lightweight, 100% open-source Android code editor replicating the base VS Code workbench (no bundled Python/C++/Rust compilers inside the APK), built with:

- **Core engine (`cscode-core`):** Blood `0.0.25` (strict classifier, JSON line/col diagnostics, atomic writes, `LF`/`CRLF` conversion, bracket matching, bounded Thompson-NFA regex & literal search, `.csext` ZIP/manifest validator with zip-slip/symlink/bomb rejection).
- **Android shell (`android-app`):** Kotlin `2.2.21` + Jetpack Compose (`compose-bom:2026.01.00`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, `arm64-v8a`), `sora-editor:0.24.4` + `language-textmate:0.24.4`, and **Crimson Liquid Glass** chrome via `haze-android:1.7.2` (with API 26–30 frosted fallback and opaque code canvas).
- **Extension system (`.csext`):** Sandboxed Blood → `wasm32` (`BLOOD_CPU=-mno-simd128`) plugins targeting **WAMR `2.4.6`** in Milestone 4. See [examples/json-tools-ext/](examples/json-tools-ext/).

## Project Status

Currently at **Milestone 3 — Base VS Code Parity & Linked Blood `android-arm64` Core** (no releases published yet).

- **Milestone 0:** Feasibility PoC, Blood `0.0.25` → `wasm32` check, dependency audit, adaptive icon XMLs (`dev.cscode`).
- **Milestone 1:** `cscode-core` engine, `examples/json-tools-ext/` (`68 KiB` `.csext`), Crimson Liquid Glass tokens/spec/preview.
- **Milestone 2:** `android-app` shell, `sora-editor`, 11-theme registry, Explorer, separate `SettingsScreen`, 4-step Onboarding, initial cloud CI verification.
- **Milestone 3:** Cross-compiled Blood `cscode-core` (`--target android-arm64`, linked JNI mode), 17 MIT TextMate grammars synced to all 11 themes, bundled `JetBrains Mono v2.304` (`OFL-1.1`), sandboxed offline WebView + Markdown preview + JS Console, floating glass Command Palette (`Ctrl+Shift+P`), live workspace search pane, `formatOnSave` / `insertSpaces` / `bracketHighlight` wiring, and recursive folder Copy/Paste with self-into-descendant guard + conflict dialog.
- **Milestone 4 (Upcoming):** `WAMR-2.4.6` JNI runtime & end-to-end execution of `json-tools-ext.csext`.
- **Milestone 5 (Upcoming):** Permanent PKCS12 release signing, R8-minified `v0.1.0` GitHub Release, full 16 KiB & license gates.

## Privacy & Licensing

Zero Google Play Services, Firebase, AdMob, analytics, or proprietary SDKs. 100% local-only execution.

See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) for full attribution (`MIT` app source, `LGPL-2.1` `sora-editor`, `Apache-2.0` `Haze`, `Apache-2.0 WITH LLVM-exception` planned `WAMR`, `OFL-1.1` `JetBrains Mono`).
