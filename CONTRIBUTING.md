# Contributing to Vyu Launcher

Thank you for your interest in Vyu Launcher! Before opening a pull request, please review the project's architecture and verification standards.

## Development Requirements

- **JDK 21**
- **Android SDK Platform 37** and **Build Tools 37.0.0**
- Set `ANDROID_HOME` (or `sdk.dir` in an untracked `local.properties`)

## Build & Verify Locally

Run unit tests, Android Lint, and build an R8-optimized preview APK:

```sh
./gradlew testDebugUnitTest lintDebug assemblePreview
```

On memory-constrained machines:

```sh
./gradlew --no-daemon --max-workers=1 \
  -Dorg.gradle.jvmargs="-Xmx1152m -XX:+UseSerialGC" \
  :app:testDebugUnitTest :app:lintDebug :app:assemblePreview
```

Verify APK permissions, manifest surface, and backup exclusions:

```sh
tools/verify-apk.sh app/build/outputs/apk/preview/app-preview.apk preview
```

## Running Instrumented UI Tests

> **Never run UI tests on a personal phone.** Instrumented tests modify launcher layout, folders, and settings.

Run them only on a dedicated English-language `1080 × 2400` Android emulator (`API 26` or `API 35`):

```sh
./gradlew assembleDebug assembleDebugAndroidTest
```

## Project Standards

- **Zero network / zero tracking:** Do not add `INTERNET`, telemetry, ad libraries, or unnecessary dependencies.
- **No personal data in commits:** Never commit keystores, `.env` files, personal device screenshots, UI dumps, or local `evidence/` logs.
- **Measure performance claims:** Frame-rate and startup improvements should be backed by real emulator or hardware traces (see [`tools/README.md`](tools/README.md)).
- **Read the architecture first:** See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the full Kotlin module map.
