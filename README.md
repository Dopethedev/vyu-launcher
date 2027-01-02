<p align="center">
  <img src="brand/Vyu-icon.png" width="84" alt="Vyu Launcher icon">
</p>

<h1 align="center">Vyu Launcher</h1>

<p align="center">
  <strong>Offline, ad-free Android home screen with physical Liquid Glass, Vyu Studio themes, and 90/120 Hz motion.</strong>
</p>

<p align="center">
  <a href="https://github.com/Dopethedev/vyu-launcher/releases/download/v1.11.1-beta/Vyu-1.11.1-beta.apk"><img src="https://img.shields.io/badge/Download-v1.11.1--beta%20APK-D0FF42?style=for-the-badge&logo=android&logoColor=050707" alt="Download v1.11.1-beta APK"></a>
  <a href="https://dopethedev.github.io/vyu-launcher/"><img src="https://img.shields.io/badge/Website-Live%20Preview-141A18?style=for-the-badge" alt="Live Website"></a>
  <a href="https://github.com/Dopethedev/vyu-launcher/releases/tag/v1.11.1-beta"><img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026--37)-141A18?style=for-the-badge" alt="Android 8.0+"></a>
  <a href="SECURITY.md"><img src="https://img.shields.io/badge/Network-Zero%20Internet%20Permission-141A18?style=for-the-badge" alt="Zero Internet Permission"></a>
</p>

---

## Demos

Unedited recordings of **Vyu 1.11.0-beta** on Android 15 (`1080 × 2400`, zero personal data).

| Vyu Studio & Liquid Glass | Quick Search & App Library | Organize Home & Folders | Privacy & Offline Backup |
| :---: | :---: | :---: | :---: |
| <img src="demos/themes-studio.gif" width="195" alt="Switching Himal, Koi, Apex, and Echo Vyu Studio themes with full-screen preview"> | <img src="demos/search-library.gif" width="195" alt="Pull-down local search and categorized App Library"> | <img src="demos/folders-organize.gif" width="195" alt="Organize Home suggested folders with Undo and Liquid Glass folder expansion"> | <img src="demos/settings-backup.gif" width="195" alt="Vyu Settings with appearance toggles, Layout Backup, and default Home controls"> |
| Live-switch **Himal**, **Koi**, **Apex**, and **Echo** with full-screen Preview. | Pull down to filter apps offline; swipe past Home for categorized Library. | Auto-group Home into folders with instant **Undo** and Liquid Glass drawers. | Toggle **Reduce Glass**, export/import `.vyu` backups, or switch Home anytime. |

<details>
<summary><strong>View high-resolution screenshots (8 captures)</strong></summary>
<br>
<p align="center">
  <img src="demos/screenshots/home-tide.webp" width="195" alt="Vyu Home screen with Tide Liquid Glass dock">
  <img src="demos/screenshots/customize-apex.webp" width="195" alt="Customize Liquid Glass sheet with Studio Apex theme">
  <img src="demos/screenshots/studio-himal.webp" width="195" alt="Vyu Studio Himal theme">
  <img src="demos/screenshots/studio-koi.webp" width="195" alt="Vyu Studio Koi theme">
</p>
<p align="center">
  <img src="demos/screenshots/folder.webp" width="195" alt="Liquid Glass folder panel">
  <img src="demos/screenshots/search.webp" width="195" alt="Instant local app search">
  <img src="demos/screenshots/library.webp" width="195" alt="Categorized App Library">
  <img src="demos/screenshots/settings.webp" width="195" alt="Vyu Settings with Layout Backup">
</p>
</details>

---

## Why Vyu?

- **Physical Liquid Glass** — One continuous wallpaper alignment across the dock, Search pill, folders, App Library, and sheets, with AGSL edge refraction on Android 13+, clean fallbacks down to Android 8.0, and a **Reduce Glass** toggle.
- **14 Built-in Themes & Vyu Studio** — Original vector prints (**Himal**, **Koi**, **Apex**, **Echo**) paired with coordinated matte icon plates and contrast-aware system bars, plus **Wallpaper only** mode and private local photos.
- **Offline `.vyu` Layout Backup** — Export and restore Home pages, dock, folders, and appearance through Android's system file picker. Verified with SHA-256, requires zero storage permissions, keeps personal photos private, skips missing apps cleanly, and supports **Undo**.
- **Strictly Offline & Private** — Zero `INTERNET` permission, zero ads, zero tracking. Imported photos are encrypted on-device with Android Keystore (`AES-256-GCM`), protected by `FLAG_SECURE`, and excluded from Android cloud backup across all five domains. See [SECURITY.md](SECURITY.md).
- **90 / 120 Hz Performance** — Interruptible springs, draw-phase theme updates, pre-measured Customize sheets, one-time GPU/font warmup, and embedded Android 15 ART Baseline Profiles.

---

## Install & Try Safely

1. **Download:** Grab [`Vyu-1.11.1-beta.apk`](https://github.com/Dopethedev/vyu-launcher/releases/download/v1.11.1-beta/Vyu-1.11.1-beta.apk) (`3.6 MB`) and optionally verify [`SHA256SUMS.txt`](https://github.com/Dopethedev/vyu-launcher/releases/download/v1.11.1-beta/SHA256SUMS.txt).
2. **Preview without switching:** Open Vyu from your app drawer to test themes, folders, Search, and App Library safely. Press Back to exit anytime.
3. **Set or switch back anytime:** Open **Vyu Settings → Set as Home** to make Vyu your default launcher, or **Change default Home app** to switch back immediately.

> **Permanent release key (`v1.11.0-beta`+):** Signed with Vyu's RSA-4096 release certificate (`SHA-256: ff64e314e118e58e3418b7a4b4b090528609afb21f2255d11861219b5f45feb1`) so future updates install cleanly in place.

---

## Repository Layout

```text
vyu-launcher/
├── app/                # Kotlin + Jetpack Compose launcher source, unit tests & UI tests
├── demos/              # Animated feature demos (GIFs) and high-res screenshots
├── docs/               # Architecture map, Vyu Studio notes, artwork prompts & design specs
├── tools/              # APK security verifier, benchmarks, ART profile & Studio art scripts
├── brand/              # App icons and vector marks
├── CHANGELOG.md        # Release history
├── CONTRIBUTING.md     # Local build, test & contribution guide
└── SECURITY.md         # Offline privacy architecture & APK signature verification
```

- Start with **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)** for a complete map of the Kotlin codebase.
- See **[tools/README.md](tools/README.md)** for verification, benchmark, and Studio artwork scripts.
- Browse **[docs/STUDIO.md](docs/STUDIO.md)**, **[docs/THEME-ART.md](docs/THEME-ART.md)**, **[docs/RESEARCH-1.8.md](docs/RESEARCH-1.8.md)**, and **[docs/PHASE_1.md](docs/PHASE_1.md)** for design background.

---

## Verified Performance (Galaxy M32 · 90 Hz)

Measured in place on **Samsung Galaxy M32** (Android 13, 90 Hz, `1080 × 2400`, `fontScale 1.3`) with zero crashes or ANRs, alongside **64/64 JVM unit tests**:

| Metric | `1.11.0-beta` | `1.11.1-beta` |
| --- | ---: | ---: |
| Total RAM (PSS, full walkthrough) | 323.4 MB | **211.1 MB** (`-35%`) |
| GPU memory (`GL mtrack`) | 201.5 MB | **91.0 MB** (`-55%`) |
| Skia Stencil buffers | 12.01 MB | **348 KB** (`-97%`) |
| App Library scroll (p50 / p90) | 53 ms / 69 ms | **29 ms / 46 ms** |
| Folder open & close (p50 / p99) | 42 ms / 73 ms | **32 ms / 53 ms** |
| Search open & close (p50) | 28 ms | **20 ms** |
| Settings scroll (p50) | 46 ms | **27 ms** (`-41%`) |
| Customize open (p50 / p90 / p99) | 36 / 97 / 129 ms | **28 / 61 / 89 ms** |

*Beta caveats: on mid-range GPUs (like Mali-G52), full-screen AGSL Liquid Glass sheets spend ~12–16 ms in GPU draw unless **Reduce Glass** is enabled; unplugged battery drain, sustained thermal throttling, and physical 120 Hz hardware remain to be tested. Long-press app shortcuts, third-party widgets, and configurable grid density are planned for Phase 2.*

---

## Build Locally

Requires **JDK 21**, **Android SDK Platform 37**, and **Build Tools 37.0.0**:

```sh
./gradlew testDebugUnitTest lintDebug assemblePreview
tools/verify-apk.sh app/build/outputs/apk/preview/app-preview.apk preview
```

See **[CONTRIBUTING.md](CONTRIBUTING.md)** for low-RAM build flags, production signing setup, and emulator UI test rules.
