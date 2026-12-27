<img src="../brand/Vyu-icon.png" width="84" alt="Vyu app icon">

# Vyu Launcher

Vyu is an offline Android home screen with a floating glass dock, folders, app search and fourteen built-in themes. Open Vyu to try it before choosing it as the default Home app. Long-press empty space and select **Customize** to preview a theme. **Cancel** restores the saved look.

**Private preview 1.10.1** · Android 8.0 and up · `dev.vyu.launcher`

This update keeps unrelated Undo actions when an app is uninstalled, blocks taps through closing panels and preserves theme choices during quick edits. Matching full-size Studio artwork now avoids an extra bitmap copy.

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

Version 1.10.1 passed 41 local unit tests and 45 distinct instrumentation checks on each of Android 8 and 15. On Android 15 the Library category check passed separately with the overflow button visible. Both emulators opened the optimized preview. Lint reported 14 warnings and zero errors.

A Galaxy M32 on Android 13 kept its default Home role and all 24 visible app and folder positions through the update. Edit swipes averaged 88.7 FPS. Compared with 1.10.0, the first Search gap improved from 411 to 189 ms, the first Customize gap grew from 244 to 332 ms, and the first four Studio switches averaged 57.1 FPS versus 63.6 previously. These short samples do not establish a sustained frame rate. The 90 Hz smoothness goal remains open. A 120 Hz phone and extended battery testing are still needed.

[Launcher source](../app/src/main/java/dev/vyu/launcher) · [Unit tests](../app/src/test/java/dev/vyu/launcher) · [Theme artwork](../THEME-ART.md) · [Design research](../RESEARCH-1.8.md)
