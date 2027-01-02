# Changelog

All notable releases of **Vyu Launcher** (`dev.vyu.launcher`).

## [1.11.1-beta] — 2027-01-02

Real-device GPU, memory, lifecycle, and high-fontScale polish release verified on Samsung Galaxy M32 (Android 13, 90 Hz, `fontScale 1.3`). Installs cleanly in place over `1.11.0-beta`.

### Fixed
- **Android 13+ Broadcast & Lifecycle Bugs:** Fixed `ACTION_BATTERY_CHANGED` receiver registration (`RECEIVER_EXPORTED`) eliminating `Exported Denial` logcat spam; scoped Wi-Fi/power observation to lifecycle start/stop with serialized Binder calls and instant initial status; enabled `android:enableOnBackInvokedCallback="true"` for predictive back; removed per-touch `preferredRefreshRate` window relayouts; removed forced 30 s full app rescans on resume and avoided evicting icon cache on `TRIM_MEMORY_UI_HIDDEN`.
- **High-`fontScale` & Layout Polish:** Fixed Edit Mode bar pill crowding when Undo is visible (`FastStepAutoSize` + balanced weights), trimmed leading whitespace/invisible chars in app labels (fixing misaligned Search rows), compacted single-page folders to match their row count, refined hairline dividers and concentric rounded scroll clips in Settings/Customize/Search, added a bottom scrim behind the floating App Library bar, and prevented taps inside modal sheets from passing through to dismiss scrims.

### Improved
- **GPU & Memory Efficiency:** Replaced Bézier folder/icon clip masks with hardware analytic rounded rects and cached `BitmapShader` folder miniatures; added an interior fast-path and pre-blended shade/tint pass in Liquid Glass; downscaled AGSL lens detail textures to half-res; properly released offscreen layers on `ON_STOP` and warmup `RenderNode`s after shader precompile.
- **Galaxy M32 (90 Hz) Measured Gains:** Total RAM (PSS) `323.4 MB → 211.1 MB` (`-35%`), GPU `GL mtrack` `201.5 MB → 91.0 MB` (`-55%`), Skia Stencil buffers `12.01 MB → 348 KB` (`-97%`), App Library scroll p50 `53 ms → 29 ms`, Settings scroll p50 `46 ms → 27 ms`, Folder open/close p50 `42 ms → 32 ms`, Search open/close p50 `28 ms → 20 ms`, Customize open p50/p90 `36/97 ms → 28/61 ms`.

---

## [1.11.0-beta] — 2026-12-27

First public beta signed with Vyu's permanent RSA-4096 release certificate.

### Added
- **Offline Local Layout Backup & Restore:** Export and import Home pages, dock, folders, and appearance via `.vyu` files using Android's system file picker (**Vyu Settings → Layout backup**). Verified with SHA-256, requires zero extra permissions, strips private local wallpaper tokens, skips missing apps cleanly across devices, previews before applying, and supports Undo.
- **Permanent Release Signing Key (`RSA-4096`):** Future beta and stable releases install cleanly in place (`SHA-256: ff64e314e118e58e3418b7a4b4b090528609afb21f2255d11861219b5f45feb1`).

### Improved
- **Customize & Studio Responsiveness:** Introduced single-pass `FastStepAutoSize` text measurement (0-delta pixel-identical vs `1.10.8`), removed a redundant full-screen Customize render layer, upgraded post-install shader/Inter-font warmup (`vyu-shaders-v3`), and rebuilt Android 15 ART Baseline Profiles (1,338 baseline / 925 startup methods).
- **Galaxy M32 (90 Hz) Measured Gains:** Cold launch `744 ms → 610 ms`, Customize pre-measure Edit UI spikes `78–82 ms → 43–49 ms`, Studio tab switch `55.4 ms → 11.3 ms (~90 FPS)`, Studio preview Cancel `77.6 ms → 33.2 ms`.

---

## [1.10.8] — 2026-12-27

Deep bug hunt, concurrency hardening, and 90 Hz polish.

### Fixed
- Hardened Home persistence, drag/edit gesture recovery, and theme-switching cancel paths.
- Eliminated unnecessary recompositions across Home swipes, Edit entry (`61.7 → 74.0 FPS`), and Customize reopening (`76.5 → 84.4 FPS`).

---

## [1.10.1 – 1.10.7] — 2026-12-27

Iterative 90 Hz rendering, pre-measurement, and memory optimization passes on Galaxy M32 and Android 8/15 emulators.

### Improved
- Earlier Customize sheet preparation and capped wallpaper/thumbnail decode memory.
- Smooth `Cancel` restoration across rapid theme switches and fast Edit swipes.

---

## [1.10.0] — 2026-12-27

### Added
- **Vyu Studio Collection:** Four original procedural vector prints (**Himal**, **Koi**, **Apex**, **Echo**) paired with coordinated matte icon plates, corner radii, and contrast-aware system bars (Layout format v6).
- **Wallpaper-Only Mode:** Pair any built-in wallpaper or encrypted private photo with an existing Studio icon treatment.

---

## [1.9.1] — 2026-12-26

Initial Phase 1 Android launcher preview: Liquid Glass controls, 10 built-in themes, encrypted private photo vault (`AES-256-GCM` + `FLAG_SECURE`), Home folders, Organize Home planner, pull-down local Search, categorized App Library, and adaptive 90/120 Hz motion.
