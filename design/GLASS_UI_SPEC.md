# Crimson Liquid Glass — Compose Architecture Spec

Target: **Crimson Studio Code (`dev.cscode`)** · Launcher: **CS Code** · Milestone 2 Blueprint  
Design tokens: [tokens.json](tokens.json) · Interactive preview: [preview.html](preview.html)

---

## 1. Core Philosophy & The Sacred Code-Readability Rule

**Crimson Liquid Glass** pairs obsidian-slate depth, restrained crimson optics, directional top-left specular rims, and frosted floating chrome — inspired by optical refraction, frosted sheets, and floating command palettes — **without** sacrificing coding clarity:

- **Sacred Code Canvas:** The `sora-editor` code viewport stays crisp, high-contrast, and near-opaque (`0.97` dark / `0.99` light). **Zero blur is ever rendered behind or over scrolling code text.**
- **Where Liquid Glass Lives:** Floating detached pill top bar, scrollable tab strip & active pill, floating mobile coding accessory bar, Explorer drawer/panel, collapsible `Problems` / `Search` / `Console` bottom panel, `Extensions` & `Settings` cards, Command Palette overlay, confirmation modals, and the Onboarding hero sheet.
- **Zero Slop Rule:** No rainbow neon borders, no emojis, no sparkle icons, no copyrighted wallpapers bundled in git.

---

## 2. Verified FOSS Backdrop-Blur Stack (No Guessing)

Verified live against Maven Central & GitHub on 2026-12-28:

| Library / API | Version (Date) | License | Size | SDK / AGP / Kotlin | Decision |
|---|---|---|---|---|---|
| **`dev.chrisbanes.haze:haze-android`** | **`1.7.2` (2026-02-10)** | `Apache-2.0` | **211,954 B AAR** | `minCompileSdk=1`, built w/ AGP `8.13.2`, Kotlin `2.2.21`, Jetpack Compose `1.10.2` | **SELECTED** — exact toolchain match with `sora-editor:0.24.4` |
| `dev.chrisbanes.haze:haze-android` | `1.7.3` (2026-08-27) | `Apache-2.0` | 211,124 B AAR | `minCompileSdk=37`, AGP `9.1.0`, Kotlin `2.3.20` | Rejected (requires `compileSdk 37` / AGP 9) |
| `dev.chrisbanes.haze:haze-android` | `2.2.0` (2026-12-02) | `Apache-2.0` | 408,833 B AAR | `minCompileSdk=37`, AGP `9.5.3`, Kotlin `2.4.21` | Rejected (requires `compileSdk 37` / AGP 9) |
| Native `RenderEffect.createBlurEffect` | Android 12+ (`API 31+`) | Platform | 0 B | Used internally by Haze | Not sufficient alone for Compose backdrop blur (blurs the node itself rather than content behind it) |

Include `Apache-2.0` attribution for `chrisbanes/haze` in `THIRD_PARTY_LICENSES.md` and the in-app **Open-Source Licenses** screen alongside `sora-editor` (`LGPL-2.1`) and `WAMR` (`Apache-2.0 WITH LLVM-exception`).

---

## 3. 3-Tier Glass Hierarchy & API-Level Fallback

All three tiers consume tokens from `tokens.json` via a single `@Immutable data class GlassTokens`:

| Tier | Surfaces | Balanced Blur / Alpha | High Blur / Alpha | Rim Border (Top-Left → Bottom-Right) |
|---|---|---|---|---|
| **Glass Thin** | Tab pills, floating accessory bar, status chip, mini FABs | `14dp` · dark `0.56` / light `0.68` | `22dp` · dark `0.42` / light `0.54` | `0.75dp` specular (`0.22` dark / `0.72` light) → `0.06` |
| **Glass Regular** | Detached top pill bar, Explorer panel, bottom panel, Settings/Extensions cards | `18dp` · dark `0.66` / light `0.76` | `28dp` · dark `0.52` / light `0.62` | `1dp` specular (`0.26` dark / `0.80` light) → `0.08` |
| **Glass Elevated** | Command Palette, dialogs, context menus, Onboarding hero card | `24dp` · dark `0.78` / light `0.84` | `36dp` · dark `0.66` / light `0.72` | `1dp` specular (`0.34` dark / `0.90` light) → `0.12` |

### Graceful Fallback Matrix
- **Android 12+ (`API 31+`):** `Haze` `1.7.2` backed by hardware `RenderEffect` blur (`hazeSource` on the ambient backdrop layer only; `hazeEffect` on floating chrome/overlays) + directional top-left `Brush.linearGradient` rim + subtle inner top sheen.
- **Android 8–11 (`API 26–30`):** Automatic non-blur frosted fallback — semi-opaque tinted `Surface` (`+0.14` alpha bump) + identical directional `Brush.linearGradient` specular rim + faint inner highlight + soft `shadow()` elevation. Zero runtime crashes, zero expensive CPU RenderScript hacks.
- **Glass Intensity = `Off` (Performance / Reduced Transparency):** Solid/near-opaque tinted surfaces (`0.98` alpha), ambient drift animation paused, zero `hazeEffect` passes.

---

## 4. 60/120 Hz GPU Performance Guardrails (Exynos 2200 & Mid-Range GPUs)

1. **Single Shared `HazeState`:** Attach `Modifier.hazeSource(hazeState)` **once** to the ambient backdrop canvas (and optional user-picked local wallpaper). Never register `hazeSource` inside `LazyColumn` item rows.
2. **Never Blur Per-Row Inside Scrolling Lists:** Cards inside `SettingsScreen`, `ExtensionsScreen`, and `Explorer` use lightweight translucent fills + cached `drawWithCache` specular borders when inside a `LazyColumn`; real backdrop blur is reserved for the **static/floating chrome layers** (top bar, tab strip, bottom panel, accessory bar, Command Palette, modals).
3. **Cache Brushed Rim & Sheen Geometry:** Build `Brush.linearGradient` inside `Modifier.drawWithCache { ... }` so zero brush allocations happen during scroll frames.
4. **Pause Ambient Pool Drift When Idle / Off-Screen:** Only animate the subtle 22s radial ambient drift when `glassIntensity != OFF`, app is `RESUMED`, and Power Saver mode is inactive.
5. **User Toggle in `SettingsScreen`:** Expose `Glass Intensity: Off / Balanced / High` (DataStore-persisted) + optional `Respect Battery Saver` toggle so users on older phones keep rock-solid 60/120 Hz frame pacing.
6. **Optional User-Picked Wallpaper:** Let users pick a local photo via Android Photo Picker / SAF URI (`Intent.FLAG_GRANT_READ_URI_PERMISSION`) rendered behind the ambient scrim slider — zero copyrighted assets ever committed to git.

---

## 5. Compose Shape & Motion System

- **Radii:** Pill (`999dp`), Floating Chrome Bar (`20dp`), Bottom/Explorer Sheet (`22dp`), Card (`16dp`), Modal / Command Palette (`26dp`).
- **Motion:**
  - Command Palette scale-in: `spring(stiffness = 420f, dampingRatio = 0.82f)`, `0.94f -> 1f` + alpha fade.
  - Active Tab Pill indicator: `spring(stiffness = 500f, dampingRatio = 0.86f)`.
  - Tactile press feedback on glass controls: `0.96f` scale press.
  - Bottom panel expand/collapse: `210ms` fast-out-slow-in tween.
- **No Orphaned Controls:** Every glass intensity preset, theme swatch (11 palettes across dark & light frosted glass), and scrim slider maps directly to `UiPreferences` in DataStore.
