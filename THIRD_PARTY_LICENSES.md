# Third-Party Open-Source Licenses — Crimson Studio Code (`dev.cscode`)

Crimson Studio Code is 100% free and open-source software (zero Google Play Services, Firebase, AdMob, analytics, or proprietary SDKs).

## Application License
- **Crimson Studio Code (`CS Code`)** — **MIT License** (Copyright (c) 2026 Thunder2700c)
  - Full text: [LICENSE](LICENSE) (also viewable in-app under **Settings → Open-Source Licenses**).

## Core Engine & Tooling
- **Blood (`0.0.25`)** — Standard library & compiler toolchain (`anomalyco/blood`), see upstream `LICENSE` and `THIRD-PARTY-NOTICES.md`.

## Android Shell Dependencies (Pinned Stack)
- **sora-editor (`0.24.4`)** (`io.github.rosemoe:editor`) — **GNU Lesser General Public License v2.1 (LGPL-2.1)**
  - Source: https://github.com/Rosemoe/sora-editor/tree/0.24.4
  - Full LGPL-2.1 text: [android-app/app/src/main/assets/licenses/LGPL-2.1.txt](android-app/app/src/main/assets/licenses/LGPL-2.1.txt) (viewable in-app under **Settings → Open-Source Licenses**).
  - Relinking & Source Availability: Complete build scripts and source for Crimson Studio Code are published at https://github.com/Thunder2700c/CS-Code so users may substitute a modified `io.github.rosemoe:editor` / `language-textmate` artifact in `android-app/gradle/libs.versions.toml` and rebuild the APK via Gradle or the included GitHub Actions workflow.
- **sora-editor `language-textmate` (`0.24.4`)** (`io.github.rosemoe:language-textmate`) — **GNU Lesser General Public License v2.1 (LGPL-2.1)**
  - Source: https://github.com/Rosemoe/sora-editor/tree/0.24.4/language-textmate
  - Transitive runtime deps: `com.google.code.gson:gson` (`Apache-2.0`), `org.jruby.jcodings:jcodings` (`MIT`), `org.jruby.joni:joni` (`MIT`), `org.snakeyaml:snakeyaml-engine` (`Apache-2.0`), `org.eclipse.jdt:org.eclipse.jdt.annotation` (`EPL-2.0`).
- **Haze (`1.7.2`)** (`dev.chrisbanes.haze:haze-android`) — **Apache License 2.0**
  - Source: https://github.com/chrisbanes/haze
- **AndroidX & Jetpack Compose (`compose-bom:2026.01.00`, `core-ktx:1.17.0`, `activity-compose:1.12.2`, `lifecycle-*:2.9.4`, `datastore-preferences:1.1.7`, `documentfile:1.1.0`)** — **Apache License 2.0**
- **Kotlin Standard Library & Coroutines (`kotlin:2.2.21`, `kotlinx-coroutines-android:1.10.2`)** — **Apache License 2.0**

## Sandboxed Extension Runtime (Milestone 4)
- **WebAssembly Micro Runtime / WAMR (`WAMR-2.4.6`)** (`wasm-micro-runtime/wasm-micro-runtime`) — **Apache License 2.0 WITH LLVM-exception**
  - Source: https://github.com/wasm-micro-runtime/wasm-micro-runtime/releases/tag/WAMR-2.4.6 (published `2026-11-17T06:20:53Z`)
  - Pinned tarball SHA-256: `6a8de3f74671a72698b4bd61a96c1ce8966db077b2adad7b720757cfd9caff62`
  - Built in Cloud CI only (not vendored in git) as a minimal classic interpreter (`WAMR_BUILD_INTERP=1`, `WAMR_BUILD_FAST_INTERP=0`, `WAMR_BUILD_AOT=0`, `WAMR_BUILD_JIT=0`, `WAMR_BUILD_LIBC_BUILTIN=0`, `WAMR_BUILD_LIBC_WASI=0`, `WAMR_BUILD_INSTRUCTION_METERING=1`).

## Typography & Bundled Grammars
- **JetBrains Mono (`v2.304`)** — **SIL Open Font License 1.1 (OFL-1.1)**
  - Bundled assets: `android-app/app/src/main/assets/fonts/JetBrainsMono-Regular.ttf`, `JetBrainsMono-Bold.ttf`, `OFL.txt`.
  - Source: https://github.com/JetBrains/JetBrainsMono
- **CS Code TextMate Grammars (17 files)** — **MIT License**
  - Original minimal `.tmLanguage.json` grammars authored for Crimson Studio Code under `android-app/app/src/main/assets/textmate/` covering HTML, CSS, JavaScript, JSON, Markdown, Blood, `.mcfunction`, INI/CFG, TOML, XML, YAML, GDScript, Python, C/C++, Rust, GLSL, and Shell.
- **CS Code Offline Completion & Snippet Dictionaries (4 files)** — **MIT License**
  - Original offline JSON dictionaries authored for Crimson Studio Code under `android-app/app/src/main/assets/completions/` (`html.json`, `css.json`, `javascript.json`, `keywords.json`).
