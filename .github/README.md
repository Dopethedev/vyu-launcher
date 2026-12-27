<img src="../brand/Vyu-icon.png" width="84" alt="Vyu app icon">

# Vyu Launcher

Vyu is an offline Android home screen with a floating glass dock, folders, app search and fourteen built-in themes. Open Vyu to try it before choosing it as the default Home app. Long-press empty space and select **Customize** to preview a theme. **Cancel** restores the saved look.

**Private preview 1.10.3** · Android 8.0 and up · `dev.vyu.launcher`

Customize can finish preparing its controls after an interrupted swipe. Theme previews can reuse a recent built-in wallpaper while its image is still in memory. Vyu excludes imported photos from this reuse. During a fade, Vyu adjusts the incoming image layer and switches system icon contrast when the new wallpaper becomes dominant. Glass uses one rounded clip for the surface and its refraction.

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

Vyu 1.10.3 passed 42 JVM tests, 53 Android 8 checks and 54 Android 15 checks. The monochrome icon comparison requires Android 13 or later. On Android 15, the Library category test passed in a separate run with enough apps to show the overflow tile. Lint found zero errors and 14 warnings.

Across seven theme changes on a 60 Hz Android 15 emulator, the median of the busiest UI thread frames fell from 4.41 to 3.47 ms compared with 1.10.2. The first Koi selection had a longer renderer frame, increasing from 36.32 to 46.43 ms. The median longest frame opening Customize stayed at 33.4 ms across eight trials per version. The highest sampled native allocation during theme changes stayed at 55.5 MiB. These trials show no clear improvement in opening time or total memory.

During a 15-minute emulator run the same Vyu process completed 27 cycles with no recorded crash or Android “app not responding” event. The host interrupted the driver briefly and it resumed against that process. Five outward App Library gestures required a second swipe. Post-cycle memory samples ranged from 77.2 to 86.9 MiB PSS.

The last physical test used **1.10.2** on a Galaxy M32 running Android 13 at 90 Hz. Edit swipes averaged 87.8 FPS and Customize scrolling averaged 80.8 FPS. The first quick Customize opening after the update had a 345 ms display gap. The first Koi switch had a 333 ms gap. The 1.10.3 emulator run could not reproduce those stalls. Keep 1.10.3 in private testing until physical checks cover the first opening, theme changes, paging, sustained memory, heat and battery use. A 120 Hz phone is also needed to verify the higher refresh rate.

## Performance checks

The [Customize benchmark](../tools/customize-benchmark.py) and [stability test](../tools/preview-stability.py) use a disposable English API 35 emulator with Apex saved, a 1080 × 2400 display, 337 dpi and 1.3× text. Place a folder called Daily in the second Home slot and keep the grid empty at (520, 1700). Customize should be centered near (275, 2079) in Edit. Use sample apps only. Start the optimized preview unlocked on Home. The benchmark restarts Vyu and captures the Customize view. The stability test runs for about 15 minutes. Use a fresh prefix and CSV path for each run.

```sh
python3 tools/customize-benchmark.py emulator-5584 evidence/v1103-timing
python3 tools/preview-stability.py emulator-5584 evidence/Stability.csv
```

[Launcher source](../app/src/main/java/dev/vyu/launcher) · [Unit tests](../app/src/test/java/dev/vyu/launcher) · [Theme artwork](../THEME-ART.md) · [Design research](../RESEARCH-1.8.md)
