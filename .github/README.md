<p align="center">
  <img src="../brand/Vyu-icon.png" width="84" alt="Vyu Launcher app icon">
</p>

<h1 align="center">Vyu Launcher</h1>

<p align="center">
  <strong>Offline, ad-free Android home screen with physical Liquid Glass, Vyu Studio themes, and 90/120 Hz motion.</strong><br>
  <code>v1.11.0-beta</code> · Android 8.0+ (API 26–37) · <code>dev.vyu.launcher</code> · Zero Internet permission
</p>

<p align="center">
  <img src="media/home-tide.webp" width="195" alt="Vyu Home screen with Tide Liquid Glass dock">
  <img src="media/customize-apex.webp" width="195" alt="Customize Liquid Glass sheet with Studio Apex theme">
  <img src="media/studio-koi.webp" width="195" alt="Vyu Studio Koi theme with matte circular icons">
  <img src="media/vyu-demo.gif" width="195" alt="Live screen recording of Vyu Launcher on Android 15">
</p>

<p align="center">
  <img src="media/folder.webp" width="195" alt="Liquid Glass folder panel">
  <img src="media/search.webp" width="195" alt="Instant local app search">
  <img src="media/library.webp" width="195" alt="Categorized App Library">
  <img src="media/settings.webp" width="195" alt="Vyu Settings with Layout Backup and Privacy Controls">
</p>

<p align="center">
  <sub>Unedited captures and recording from a clean Android 15 emulator running Vyu 1.11.0-beta.</sub>
</p>

---

## Highlights

- **Physical Liquid Glass** — One continuous wallpaper alignment behind the dock, Search pill, folders, App Library, and sheets, with AGSL edge refraction and touch highlights on Android 13+ and clean fallbacks down to Android 8.0 (plus a **Reduce Glass** accessibility toggle).
- **14 Built-in Themes & Vyu Studio** — **Himal**, **Koi**, **Apex**, and **Echo** pair original prints with coordinated icon shapes, palettes, and contrast-aware system bars (plus **Wallpaper only** mode and private local photo wallpapers). See [Studio design & artwork sources](../STUDIO.md).
- **Local Layout Backup & Restore** — Export and import your Home pages, dock, folders, and appearance to a tamper-evident `.vyu` file via Android's system file picker. Requires zero storage permissions, reconciles missing apps cleanly across devices, previews before restoring, supports Undo, and keeps personal wallpaper photos private on each device.
- **Strictly Offline & Private** — No Internet permission, no ads, no analytics, no accounts, no cloud sync. Imported photos are encrypted locally on-device with optional screenshot/recording protection (`FLAG_SECURE`), and Android cloud backup & device-transfer are excluded across all five storage domains.
- **Responsive 90 / 120 Hz Motion** — Interruptible springs, velocity-tracked page swipes, draw-phase theme updates, precomposed Customize sheets, one-time post-install GPU warmup, and embedded ART Baseline Profiles.

---

## Try it safely

1. **Preview before committing:** Open Vyu from your app drawer to try the full Home screen, folders, Search, App Library, and Customize without changing your default launcher. Press Back to exit preview anytime.
2. **Choose Vyu as Home:** Open **Vyu Settings → Set as Home** to use Android's Home role picker.
3. **Switch back anytime:** Open **Vyu Settings → Change default Home app** (or Android System Settings → Default apps → Home app) and pick your previous launcher (such as One UI Home).
4. **Keep your setup across devices:** Use **Vyu Settings → Export layout** to save a `.vyu` backup file before switching phones or reinstalling.

> **Release signing key (`v1.11.0-beta`+):** Official beta and release APKs are signed with Vyu's permanent RSA-4096 release certificate (`SHA-256: ff64e314e118e58e3418b7a4b4b090528609afb21f2255d11861219b5f45feb1`) so future updates install cleanly in place. If you are moving from an older private `-test` build, export your layout first before switching certificates.

---

## What's included & what's next

### Ready in `v1.11.0-beta`
- Home grid, floating 4-slot dock, drag-and-drop reordering, folder creation/renaming/overflow pages, Home Organize planner, and Undo.
- Pull-down local app Search, categorized App Library, optional built-in Clock & date tile, and RTL / TalkBack / large-font accessibility.
- Customize live preview (14 themes, Studio icon plates, Default / Dark / Clear / Tinted styles, tint hue, glass opacity, Large icons, Reduce Glass, encrypted private photo wallpapers).
- Offline `.vyu` **Layout backup & restore** with SHA-256 verification and cross-device app reconciliation.
- Permanent RSA-4096 production release signing, `FastStepAutoSize` first-measure optimization, simplified Customize layer hierarchy, upgraded Inter-font cold shader warmup, and refreshed ART Baseline Profiles.

### Planned for Phase 2
- **Long-press App Shortcuts** (real Android dynamic/static shortcuts inside the icon menu).
- **Third-Party Widget Hosting** (`AppWidgetHost` alongside Vyu's built-in tiles).
- **Configurable Grid Density & Hidden Apps.**
- **Additional Vyu Studio Themes** and broader physical-device validation across 60 / 90 / 120 Hz OEM hardware.

---

## Verified quality & performance

Vyu `1.11.0-beta` passes **60 JVM unit tests**, **0 Android Lint errors and 0 warnings**, **57 Android 8 checks** (API 26, plus 1 expected API < 33 monochrome skip), **58 Android 15 checks** (API 35, including monochrome icons, Library overflow category, and Layout Backup checks), **0-delta pixel-identical** Customize sheet rendering vs `1.10.8`, and strict APK signature, permission, manifest, and 5-domain backup-exclusion checks on `release`, `preview`, and `debug` builds.

### Real hardware: Samsung Galaxy M32 at 90 Hz

Measured in place on Samsung Galaxy M32 (Android 13, 90 Hz, 1080 × 2400). All 24 Home and dock positions, default Home role, and window protection flag stayed intact with zero Vyu crash or ANR events.

| Measurement | 1.10.4 | 1.10.7 | 1.10.8 | 1.11.0-beta |
| --- | ---: | ---: | ---: | ---: |
| Cold launch `TotalTime` | — | 696 ms | 744 ms | **610 ms** |
| Ordinary swipes (first 500 ms, 8 gestures) | 88.0 FPS | 87.9 FPS | **88.8 FPS** | 88.3 FPS (6/8 at 90.0 FPS) |
| Edit swipes (4 gestures) | 87.1 FPS | 88.3 FPS | **89.8 FPS** | 89.2 FPS (22.2 ms max gap) |
| Enter Edit mode (long-press) | — | 61.7 FPS | 74.0 FPS | **76.2 FPS** (15.7% late) |
| Customize scrolling (4 gestures) | 84.2 FPS | 85.4 FPS | 86.9 FPS | **87.6 FPS** (22.3 ms max gap) |
| Switch to Studio tab | — | — | 55.4 ms | **11.3 ms** (90.0 FPS) |
| Reopening Customize (3 actions) | 75.4 FPS | 76.5 FPS | **84.4 FPS** | 83.1 FPS (22.3 ms max gap) |
| Cancel after all Studio theme previews | 144.9 ms | 88.8 ms | 77.6 ms | **33.2 ms** (75.7 FPS) |
| Open Customize after fast Edit swipe | 22.5 ms | 133.2 ms | 33.3 ms | **22.5 ms** |
| Return to Edit after fast swipe (`earlyReturn`) | — | 11.3 ms | 122.0 ms | **77.8 ms** (0 >100 ms) |
| Customize premeasure UI peak (Edit idle) | — | — | 78–82 ms | **43–49 ms** |
| Memory 10 s after cancelling previews, PSS | 188.6 MiB | **182.9 MiB** | 189.4 MiB | 187.9 MiB |

*Known caveats: the very first cold post-install Customize open at 0 s wait still has one Mali-G52 shader-compile pause (~267–334 ms); post-paging PSS stays ~30 MiB above `1.10.7` due to retained Skia GPU cache (~104 MiB Graphics); unplugged battery drain, sustained thermal throttling, and physical 120 Hz hardware remain unverified.*

---

## Build locally

Requires JDK 21, Android SDK Platform 37, and Build Tools 37.0.0. Set `ANDROID_HOME` (or `sdk.dir` in an untracked `local.properties`) and run from the repository root:

```sh
./gradlew testDebugUnitTest lintDebug assemblePreview
```

- **Preview APK:** `app/build/outputs/apk/preview/app-preview.apk` (R8-optimized, signed with the local debug certificate for development).
- **Production Release APK:** Set `VYU_RELEASE_STORE`, `VYU_STORE_PASSWORD`, `VYU_KEY_ALIAS`, and `VYU_KEY_PASSWORD` in your environment and run `./gradlew assembleRelease` (without them, `release` stays unsigned and never falls back to a debug key). Verify with `VYU_RELEASE_CERT_SHA256=<sha256> tools/verify-apk.sh app/build/outputs/apk/release/app-release.apk release`.
- **UI tests:** Run `./gradlew assembleDebug assembleDebugAndroidTest` on a dedicated English-language 1080 × 2400 emulator (tests modify launcher state; never run UI tests on a personal phone).

---

[Launcher source](../app/src/main/java/dev/vyu/launcher) · [Unit tests](../app/src/test/java/dev/vyu/launcher) · [Studio artwork](../STUDIO.md) · [Theme artwork](../THEME-ART.md) · [Design research](../RESEARCH-1.8.md)
