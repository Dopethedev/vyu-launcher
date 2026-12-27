# Vyu Launcher Architecture

Vyu Launcher is a single-module Android app written in **Kotlin** and **Jetpack Compose** (`dev.vyu.launcher`, minSdk 26 / targetSdk 37) with zero network dependencies, zero third-party analytics, and a flat, readable package layout under [`app/src/main/java/dev/vyu/launcher/`](../app/src/main/java/dev/vyu/launcher).

## High-Level Overview

```mermaid
flowchart TD
    MA["MainActivity (Home & Preview Entry)"] --> HM["Home.kt (Grid, Dock, Paging, Edit Mode)"]
    HM --> INT["Interaction.kt (Gesture, Drag & Panel State)"]
    HM --> PAN["Panels.kt (Customize & Studio Live Sheet)"]
    HM --> DISC["Discovery.kt (Quick Search & App Library)"]
    HM --> FLD["Folder.kt (Liquid Glass Folder Panel)"]
    HM --> ORG["OrganizePanel.kt / Organizer.kt"]
    HM --> SET["SettingsPanel.kt (Privacy, Home Role, Backup)"]

    INT --> MOD["Model.kt (App Catalog, Layout & Undo State)"]
    MOD --> LAY["Layout.kt (Slots, Folders, Serialization v1-v6)"]
    MOD --> BKP["LayoutBackup.kt (.vyu Export/Import + SHA-256)"]
    MOD --> HST["HomeStore.kt (Atomic Single-Writer Persistence)"]
    MOD --> APP["Apps.kt (LauncherApps Catalog & Icons)"]

    HM --> GLS["Glass.kt (Liquid Glass, AGSL Refraction & Fallbacks)"]
    HM --> WAL["Wallpaper.kt / WallpaperSession.kt (Single Backdrop & Blur)"]
    HM --> ICN["Icons.kt / Theme.kt (Studio Plates & Icon Finishes)"]
    MA --> WRM["ShaderWarmup.kt (One-Time Cold GPU/Font Warmup)"]
    MA --> MR["MotionRate.kt (90/120 Hz Adaptive Refresh Vote)"]

    SET --> PIM["PhotoImport.kt (Bounded Picker Decode & EXIF Strip)"]
    PIM --> PVT["PhotoVault.kt (Android Keystore AES-256-GCM)"]
    MA --> SG["ScreenGuard.kt (FLAG_SECURE Private Photo Shield)"]
```

## Module Map

### Entry, Shell & Home Screen
| File | Responsibility |
| --- | --- |
| [`MainActivity.kt`](../app/src/main/java/dev/vyu/launcher/MainActivity.kt) | Single `ComponentActivity` handling both Home role and safe preview mode, window insets, refresh rate voting, and cold warmup handoff. |
| [`Home.kt`](../app/src/main/java/dev/vyu/launcher/Home.kt) | Main pager, Home grid, floating 4-slot dock, edit mode toolbar, undo pill, and coordinated panel transitions. |
| [`Interaction.kt`](../app/src/main/java/dev/vyu/launcher/Interaction.kt) | Active panel state machine, drag-and-drop hit testing, edit mode guards, and gesture arbitration. |
| [`EditMotion.kt`](../app/src/main/java/dev/vyu/launcher/EditMotion.kt) | Row-staggered edit wiggle curve that settles cleanly even when animator scale is zero. |
| [`HomeRole.kt`](../app/src/main/java/dev/vyu/launcher/HomeRole.kt) | Android 8–16+ `RoleManager` / default Home detection and safe preview-to-Home handoff validation. |
| [`MotionRate.kt`](../app/src/main/java/dev/vyu/launcher/MotionRate.kt) | Selects the highest native display refresh rate (90/120 Hz) without changing resolution or forcing touch-down relayouts. |

### Panels, Search, Folders & Settings
| File | Responsibility |
| --- | --- |
| [`Panels.kt`](../app/src/main/java/dev/vyu/launcher/Panels.kt) | Customize live preview sheet, Vyu Studio switcher, icon finish & tint controls, `FastStepAutoSize` label fitting, and idle pre-measurement. |
| [`Discovery.kt`](../app/src/main/java/dev/vyu/launcher/Discovery.kt) | Pull-down instant local app search (in-memory only, zero history) and categorized App Library. |
| [`Folder.kt`](../app/src/main/java/dev/vyu/launcher/Folder.kt) | Liquid Glass folder panel with inline renaming, multi-page overflow, and drag-out support. |
| [`OrganizePanel.kt`](../app/src/main/java/dev/vyu/launcher/OrganizePanel.kt) | Interactive Home Organizer preview and favorites picker. |
| [`Organizer.kt`](../app/src/main/java/dev/vyu/launcher/Organizer.kt) | Pure offline app classifier that suggests clean Home folders without usage stats or network calls. |
| [`SettingsPanel.kt`](../app/src/main/java/dev/vyu/launcher/SettingsPanel.kt) | Vyu Settings UI: default Home controls, privacy & screenshot protection, Reduce Glass, device shortcuts, and `.vyu` Layout Backup/Restore UI. |
| [`DeviceStatus.kt`](../app/src/main/java/dev/vyu/launcher/DeviceStatus.kt) | Lifecycle-aware battery, charging, and Wi-Fi connection observer (active only while resumed). |
| [`Indicators.kt`](../app/src/main/java/dev/vyu/launcher/Indicators.kt) | Compact status indicators and one-shot charging pulse animation. |

### State, Persistence & Backup
| File | Responsibility |
| --- | --- |
| [`Model.kt`](../app/src/main/java/dev/vyu/launcher/Model.kt) | Central launcher state, app catalog updates, layout mutations, undo snapshots, and draft preview handling. |
| [`Apps.kt`](../app/src/main/java/dev/vyu/launcher/Apps.kt) | Queries launchable personal-profile apps via `LauncherApps` and manages bounded icon caching. |
| [`Layout.kt`](../app/src/main/java/dev/vyu/launcher/Layout.kt) | Immutable Home grid/dock/folder/appearance schema, responsive column logic, and backwards-compatible binary codec (versions 1–6). |
| [`HomeStore.kt`](../app/src/main/java/dev/vyu/launcher/HomeStore.kt) | Atomic file persistence serialized on a single-threaded `storageDispatcher` so preview and Home instances never race. |
| [`LayoutBackup.kt`](../app/src/main/java/dev/vyu/launcher/LayoutBackup.kt) | Offline `.vyu` backup envelope (`VYUB` header + SHA-256 verification), privacy sanitization (strips private photo tokens), bounded SAF I/O, and cross-device app reconciliation. |

### Liquid Glass, Themes & Rendering
| File | Responsibility |
| --- | --- |
| [`Glass.kt`](../app/src/main/java/dev/vyu/launcher/Glass.kt) | Shared Liquid Glass surface drawing with AGSL edge refraction & highlights on Android 13+, clean translucent fallbacks on API 26–32, and Reduce Glass mode. |
| [`Wallpaper.kt`](../app/src/main/java/dev/vyu/launcher/Wallpaper.kt) | Built-in procedural & illustration wallpaper rendering, downsampled blur buffers, and thumbnail caching. |
| [`WallpaperSession.kt`](../app/src/main/java/dev/vyu/launcher/WallpaperSession.kt) | Viewport-scoped live preview backdrop cache keeping Home and App Library aligned during crossfades. |
| [`Theme.kt`](../app/src/main/java/dev/vyu/launcher/Theme.kt) | Theme definitions, Vyu Studio icon plates (`Himal`, `Koi`, `Apex`, `Echo`), contrast rules, and Wallpaper-only preservation. |
| [`Icons.kt`](../app/src/main/java/dev/vyu/launcher/Icons.kt) | Adaptive icon rendering across Default, Dark, Clear, Tinted, and Studio matte spot-color finishes. |
| [`Orbit.kt`](../app/src/main/java/dev/vyu/launcher/Orbit.kt) & [`Volt.kt`](../app/src/main/java/dev/vyu/launcher/Volt.kt) | Procedural Canvas wallpaper artworks baked at display resolution. |
| [`ShaderWarmup.kt`](../app/src/main/java/dev/vyu/launcher/ShaderWarmup.kt) | One-time per-version offscreen warmup for AGSL glass shaders, shadows, and bundled Inter font glyph atlases. |

### Private Photo Security
| File | Responsibility |
| --- | --- |
| [`PhotoImport.kt`](../app/src/main/java/dev/vyu/launcher/PhotoImport.kt) | Bounded Android Photo Picker import (max 32 MiB / 128 MP, resized to 2,560 px long edge, EXIF stripped, no persistent URI grants). |
| [`PhotoVault.kt`](../app/src/main/java/dev/vyu/launcher/PhotoVault.kt) | Encrypts imported wallpapers at rest with a per-install Android Keystore AES-256-GCM key and handles verified cleanup. |
| [`ScreenGuard.kt`](../app/src/main/java/dev/vyu/launcher/ScreenGuard.kt) | Reference-counted `FLAG_SECURE` and Recents screenshot protection whenever a private photo layer is visible. |

## Core Engineering Invariants

1. **One continuous backdrop:** Every glass surface samples from the same window-aligned wallpaper coordinate space so the dock, search pill, folders, and sheets look cut from a single physical pane.
2. **Draw-phase updates first:** Theme tint, glass opacity, and swipe motion drive `graphicsLayer` and draw scopes to avoid unnecessary Compose recompositions at 90/120 Hz.
3. **Offline by construction:** No `INTERNET` permission, no network libraries, no cloud sync, and all five Android backup/device-transfer domains are excluded in [`extraction.xml`](../app/src/main/res/xml/extraction.xml).
4. **Safe preview before switching Home:** Opening Vyu from the app drawer never hijacks the default launcher; changes are previewed safely and undoable.

## Further Reading

- [Vyu Studio Prints & Icon System](STUDIO.md)
- [Theme Artwork & Generation Notes](THEME-ART.md)
- [Launcher Privacy & UX Research](RESEARCH-1.8.md)
- [Phase 1 Product Specification](PHASE_1.md)
