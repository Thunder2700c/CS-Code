# Third-Party Open-Source Licenses — Crimson Studio Code (`dev.cscode`)

Crimson Studio Code is 100% free and open-source software (zero Google Play Services, Firebase, AdMob, analytics, or proprietary SDKs).

## Application License
- **Crimson Studio Code (`CS Code`)** — MIT License (Copyright (c) 2026 Thunder2700c)

## Core Engine & Tooling
- **Blood (`0.0.25`)** — Standard library & compiler toolchain (`anomalyco/blood`), see upstream `LICENSE` and `THIRD-PARTY-NOTICES.md`.

## Android Shell Dependencies (Milestone 2 Pinned Stack)
- **sora-editor (`0.24.4`)** (`io.github.rosemoe:editor`) — **GNU Lesser General Public License v2.1 (LGPL-2.1)**
  - Source: https://github.com/Rosemoe/sora-editor
  - Notice: Full license text and relinkable source availability are honored under LGPL-2.1.
- **sora-editor `language-textmate` (`0.24.4`)** (`io.github.rosemoe:language-textmate`) — **GNU Lesser General Public License v2.1 (LGPL-2.1)**
  - Transitive runtime deps: `com.google.code.gson:gson` (`Apache-2.0`), `org.jruby.jcodings:jcodings` (`MIT`), `org.jruby.joni:joni` (`MIT`), `org.snakeyaml:snakeyaml-engine` (`Apache-2.0`), `org.eclipse.jdt:org.eclipse.jdt.annotation` (`EPL-2.0`).
- **Haze (`1.7.2`)** (`dev.chrisbanes.haze:haze-android`) — **Apache License 2.0**
  - Source: https://github.com/chrisbanes/haze
- **AndroidX & Jetpack Compose (`compose-bom:2026.01.00`, `core-ktx:1.17.0`, `activity-compose:1.12.2`, `lifecycle-*:2.9.4`, `datastore-preferences:1.1.7`, `documentfile:1.1.0`)** — **Apache License 2.0**
- **Kotlin Standard Library & Coroutines (`kotlin:2.2.21`, `kotlinx-coroutines-android:1.10.2`)** — **Apache License 2.0**

## Planned Sandboxed Extension Runtime (Milestone 4)
- **WebAssembly Micro Runtime / WAMR (`WAMR-2.4.6`)** (`wasm-micro-runtime/wasm-micro-runtime`) — **Apache License 2.0 WITH LLVM-exception**
  - Source: https://github.com/wasm-micro-runtime/wasm-micro-runtime

## Typography & Bundled Grammars
- **JetBrains Mono (`v2.304`)** — **SIL Open Font License 1.1 (OFL-1.1)**
  - Bundled assets: `android-app/app/src/main/assets/fonts/JetBrainsMono-Regular.ttf`, `JetBrainsMono-Bold.ttf`, `OFL.txt`.
  - Source: https://github.com/JetBrains/JetBrainsMono
- **CS Code TextMate Grammars (17 files)** — **MIT License**
  - Original minimal `.tmLanguage.json` grammars authored for Crimson Studio Code under `android-app/app/src/main/assets/textmate/` covering HTML, CSS, JavaScript, JSON, Markdown, Blood, `.mcfunction`, INI/CFG, TOML, XML, YAML, GDScript, Python, C/C++, Rust, GLSL, and Shell.
