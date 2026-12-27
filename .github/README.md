<img src="../brand/Vyu-icon.png" width="84" alt="Vyu app icon">

# Vyu Launcher

Vyu is an offline Android home screen with a floating glass dock, folders, app search and fourteen built-in themes. Open Vyu to try it before choosing it as the default Home app. Long-press empty space and select **Customize** to preview a theme. **Cancel** restores the saved look.

**Private preview 1.10.2** · Android 8.0 and up · `dev.vyu.launcher`

Customize starts preparing the controls when the Edit toolbar appears. The launcher keeps only the saved and active wallpaper choices for reuse and loads the selected thumbnail collection on demand. Monochrome adaptive icon masks use less memory on Android 13 and later.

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

The 1.10.2 build passed 41 unit tests, 51 Android 15 checks and 50 Android 8 checks. The Android 13+ monochrome test only applies to the newer emulator. On Android 15, the Library category test passed separately with the overflow tile visible. Lint reported zero errors and 14 warnings.

On the Android 15 emulator, quick taps of Customize improved from 38.2 to 10.6 ms of UI-thread work in the busiest frame, using the median of four cold-process trials per version. Delayed taps were 10.4 and 11.4 ms respectively. The highest sampled native allocation during seven wallpaper selections dropped from 69.5 to 55.5 MiB. Process memory at startup varied. The first opening still had a long frame.

On a Galaxy M32 running Android 13 at 90 Hz, the optimized update preserved the default Home role and visible layout. Four Edit swipes averaged 87.8 FPS and four Customize scrolls averaged 80.8 FPS. The highest sampled process memory during seven theme selections fell from 240.5 to 215.6 MiB. A 345 ms display gap on the first quick Customize opening after installation fell to 67–78 ms on three later quick trials with fresh processes. The first Koi switch had a 333 ms gap. The 90 FPS target remains unmet.

The [Customize benchmark](../tools/customize-benchmark.py) uses a disposable English API 35 emulator with the saved Apex theme, a 1080 × 2400 display, 337 dpi and 1.3× text. Keep the grid empty at (520, 1700) with Customize centered near (275, 2079) in Edit. Use the optimized preview APK with the emulator unlocked and the launcher in preview mode. This command restarts Vyu and captures the emulator's Customize view, so use a test layout with sample apps only.

```sh
python3 tools/customize-benchmark.py emulator-5584 evidence/1.10.2
```

[Launcher source](../app/src/main/java/dev/vyu/launcher) · [Unit tests](../app/src/test/java/dev/vyu/launcher) · [Theme artwork](../THEME-ART.md) · [Design research](../RESEARCH-1.8.md)
