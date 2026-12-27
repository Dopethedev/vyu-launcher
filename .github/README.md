<img src="../brand/Vyu-icon.png" width="84" alt="Vyu app icon">

# Vyu Launcher

Vyu is an offline Android home screen with a floating glass dock, folders, app search and fourteen built-in themes. Open Vyu to try it before choosing it as the default Home app. Long-press empty space and select **Customize** to preview a theme. **Cancel** restores the saved look.

**Private preview 1.10.4** · Android 8.0 and up · `dev.vyu.launcher`

Vyu now draws Koi's round icon and folder masks with the same rounded-rectangle technique used for the other Studio presets. On supported devices Customize can reuse one small graphics layer for the four icon samples during scrolling. The cache is disabled on devices Android classifies as low RAM and on oversized rows.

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

Vyu 1.10.4 passed 43 JVM tests, 53 Android 8 checks and 54 Android 15 checks. The monochrome icon comparison requires Android 13 or later. The Android 15 Library category check passed separately with an overflow tile visible. Lint found zero errors and 14 warnings.

### Galaxy M32 at 90 Hz

Both optimized previews ran on the same Galaxy M32 with Android 13. Vyu remained the default Home app. The 24 visible Home and dock positions matched after updating, previewing themes and cancelling. The phone completed all eight ordinary page swipes on the first attempt in both versions.

| Measurement | 1.10.3 | 1.10.4 |
| --- | ---: | ---: |
| Edit swipes | 88.7 FPS | 87.1 FPS |
| Customize scrolling | 79.0 FPS | 84.2 FPS |
| First Customize opening, longest presentation gap | 356 ms | 345 ms |
| Second opening, longest presentation gap | 56 ms | 189 ms |
| First Koi style applied to the loaded Koi wallpaper, longest renderer frame | 514 ms | 206 ms |
| Theme selection, highest sampled process memory | 216.2 MiB | 216.7 MiB |

These short trials show mixed results. Frame rates pool display intervals within four gestures. The Koi styling comparison uses one selection per build, after separately choosing the wallpaper. The rendering metric includes work that elapsed before the first new image was visible. Memory is proportional set size. Battery temperature rose from 22.3 to 24.3 °C across the two runs and the phone reported no thermal throttling at the sample times.

Keep the preview private. The first Customize opening can still stall, and the launcher did not sustain 90 FPS. Battery drain without USB charging, longer thermal tests and 120 Hz hardware remain unverified.

## Performance checks

The [Customize benchmark](../tools/customize-benchmark.py) and [stability test](../tools/preview-stability.py) use a disposable English API 35 emulator with Apex saved, a 1080 × 2400 display, 337 dpi and 1.3× text. Place a folder called Daily in the second Home slot and keep the grid empty at (520, 1700). Customize should be centered near (275, 2079) in Edit. Use sample apps only. Start the optimized preview unlocked on Home. The benchmark restarts Vyu and captures the Customize view. The stability test runs for about 15 minutes. Use a fresh prefix and CSV path for each run.

```sh
python3 tools/customize-benchmark.py emulator-5584 evidence/v1104-timing
python3 tools/preview-stability.py emulator-5584 evidence/Stability.csv
```

[Launcher source](../app/src/main/java/dev/vyu/launcher) · [Unit tests](../app/src/test/java/dev/vyu/launcher) · [Theme artwork](../THEME-ART.md) · [Design research](../RESEARCH-1.8.md)
