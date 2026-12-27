<img src="../brand/Vyu-icon.png" width="84" alt="Vyu app icon">

# Vyu Launcher

Vyu is an offline Android home screen with a floating glass dock, folders, app search and fourteen built-in themes. Open Vyu to try it before choosing it as the default Home app. Long-press empty space and select **Customize** to preview a theme. **Cancel** restores the saved look.

**Private preview 1.10.8** · Android 8.0 and up · `dev.vyu.launcher`

This release fixes verified architecture, persistence, gesture, accessibility/RTL, security/privacy, and GPU/Compose performance bugs across the launcher. Customize stays retained off-screen across Cancel while in Edit mode (and is disposed when exiting Edit), palette/wallpaper updates read state at draw phase, cold post-install shader warmup trims first-opening frame cost, and Lint passes with zero warnings.

## Studio

Open **Customize → Studio** for Himal, Koi, Apex and Echo. Each preset pairs an original print with a coordinated icon shape and palette. Choose **Wallpaper only** to keep the current icons. [Studio design and artwork sources](../STUDIO.md) cover the four prints, accessibility, regenerating assets and the new layout version. Older releases cannot read a saved Studio icon set.

## Build locally

Use JDK 21, Android SDK Platform 37 and Build Tools 37.0.0. Set `ANDROID_HOME` to the SDK directory or specify `sdk.dir` in an untracked `local.properties` file. Run the Gradle wrapper at the repository root.

```sh
./gradlew testDebugUnitTest lintDebug assemblePreview
```

The optimized preview is written to `app/build/outputs/apk/preview/app-preview.apk`. It uses the local debug certificate. An in-place update requires the same signing certificate as the installed app. Uninstalling erases the saved layout and imported wallpaper.

For development, run `./gradlew assembleDebug assembleDebugAndroidTest`. The [UI tests](../app/src/androidTest/java/dev/vyu/launcher) change launcher state. Use a dedicated English-language emulator with a 1080 × 2400 display at 440 dpi.

## Privacy

Vyu has no Internet permission, analytics or ads. The system picker grants access to a selected image. Vyu encrypts its saved copy locally. Screen capture protection in Vyu does not extend to the original image in other apps.

Keep signing credentials, APKs, raw device logs and screen captures out of Git. The [build configuration](../app/build.gradle) reads production signing values from the environment. Without a production key, the release build is unsigned.

## Test status

Vyu 1.10.8 passed 52 JVM tests, 55 Android 8 checks and 56 Android 15 checks (including the Library overflow category check with a temporary catalog). The monochrome icon comparison requires Android 13 or later. Lint found zero errors and zero warnings.

### Galaxy M32 at 90 Hz

Vyu 1.10.8 ran as an in-place private update on the Galaxy M32 with Android 13. All 24 visible Home and dock positions matched, the window protection flag was unchanged, Vyu stayed the default Home app, and zero Vyu crash or ANR events were logged.

| Measurement | 1.10.4 after update | 1.10.4 retest | 1.10.7 after update | 1.10.8 after update |
| --- | ---: | ---: | ---: | ---: |
| Ordinary swipes, first 500 ms of eight gestures | 88.0 FPS | 87.7 FPS | 87.9 FPS | 88.8 FPS |
| Edit swipes | 87.1 FPS | 86.9 FPS | 88.3 FPS | 89.8 FPS |
| Customize scrolling | 84.2 FPS | 86.7 FPS | 85.4 FPS | 86.9 FPS |
| Late renderer frames during Customize scrolling | 56.8% | 60.7% | 45.6% | 16.2% |
| Slowest renderer frame during three Customize reopens | 238 ms | 214 ms | 78 ms | 46 ms |
| Slowest display gap across three repeated Cancels | 56 ms | 67 ms | 122 ms | 22 ms |
| Slowest renderer frame in the first Customize trial | 477 ms | 85 ms | 533 ms | 323 ms |
| Longest display gap opening Customize after an immediate Edit swipe | 22 ms | 22 ms | 133 ms | 33 ms |
| Memory 10 seconds after previews, PSS | 188.6 MiB | 187.4 MiB | 182.9 MiB | 189.4 MiB |

Frame rates pool consecutive presentation intervals during each action. They omit the wait before the first presentation. The retest used an already installed copy of 1.10.4. The other columns include the first opening after an update. These are short runs on one phone.

Keep the preview private. Reopening, repeated cancellation, immediate Edit swipes, scrolling, paging, and Studio theme switches all improved, and all five idle windows recorded zero frames. A single 277 ms cold post-install opening pause remains, quick 0 s openings and `earlyReturn` still pay `premeasureIfIdle` latency, and post-preview memory is slightly higher (+6.5 MiB after 10 s idle; +27.9 MiB after paging in a separate process). Unplugged battery drain, sustained thermal tests and physical 120 Hz hardware remain unverified.

## Performance checks

The [Customize benchmark](../tools/customize-benchmark.py) and [stability test](../tools/preview-stability.py) use a disposable English API 35 emulator with Apex saved, a 1080 × 2400 display, 337 dpi and 1.3× text. Place a folder called Daily in the second Home slot and keep the grid empty at (520, 1700). Customize should be centered near (275, 2079) in Edit. Use sample apps only. Start the optimized preview unlocked on Home. The benchmark restarts Vyu and captures the Customize view. The stability test runs for about 15 minutes. Use a fresh prefix and CSV path for each run.

```sh
python3 tools/customize-benchmark.py emulator-5584 evidence/v1107-timing
python3 tools/preview-stability.py emulator-5584 evidence/Stability.csv
```

[Launcher source](../app/src/main/java/dev/vyu/launcher) · [Unit tests](../app/src/test/java/dev/vyu/launcher) · [Theme artwork](../THEME-ART.md) · [Design research](../RESEARCH-1.8.md)
