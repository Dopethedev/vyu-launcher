# Vyu Launcher Developer Tools

Scripts for APK security verification, ART Baseline Profile capture, emulator benchmarking, and regenerating Vyu Studio artwork.

> **Safety rule:** Every emulator script checks `ANDROID_SERIAL=emulator-*` and refuses to run on a physical phone. Only `phone_frames.py` (passive frame sampling) and `phone-summary.py` (offline CSV summary) are intended for real hardware logs.

## APK Verification & Baseline Profiles

| Script | Purpose |
| --- | --- |
| `verify-apk.sh <apk> [release\|preview\|benchmark\|debug]` | Verifies V2 signing certificate, manifest exported components, strict permission allowlist (zero `INTERNET`), and 5-domain Android backup/D2D exclusions. |
| `capture-profile.sh` | Drives Vyu on a dedicated English Android 15 (`1080×2400`, 440 dpi) emulator and extracts ART `baseline-prof.txt` and `startup-prof.txt`. |
| `check-profile.sh` | Verifies that the packaged `baseline.prof` installs cleanly on a disposable Android 15 emulator. |

## Performance & Stability Testing

| Script | Purpose |
| --- | --- |
| `customize-benchmark.py` | Measures cold & warm Customize sheet open timing and native heap on an Android 15 emulator (`337 dpi`, `1.3×` font scale). |
| `preview-stability.py` | Stress-tests repeated Studio theme switches, scrolling, and Cancel paths on an emulator without saving drafts. |
| `measure.py` | Captures frame timing traces across Home swipes, folders, Search, and App Library on an Android 15 emulator. |
| `phone_frames.py` | Passively samples HWUI frame timestamps during manual gestures on a physical device (zero taps, installs, or settings changes). |
| `phone-summary.py` | Offline analyzer that computes frame duration percentiles and hitched frames from exported CSVs. |
| `compare.py` | Compares per-frame timestamp CSVs across two builds (never averages precomputed percentiles). |
| `report.py` | Aggregates frame percentile summary rows across trace CSVs in a run directory. |
| `swipe-report.py` | Computes effective swipe FPS from SurfaceFlinger presentation CSVs. |
| `search-repeat.py` | Repeats glass Search open/close traces twice on an emulator to check warm consistency. |
| `settling.sh` | Captures cold launch settling frames at staged delays on an emulator. |
| `interruptions.sh` | Tests Back, Home, Recents, and focus interruption recovery on an emulator. |

## Test Fixtures & Artwork

| Script | Purpose |
| --- | --- |
| `studio.mjs` | Deterministic vector-to-WebP generator for the four Vyu Studio prints (`Himal`, `Koi`, `Apex`, `Echo`). Requires Node, `rsvg-convert`, and `ffmpeg` (`libwebp`). Usage: `node tools/studio.mjs app/src/main/res/drawable-nodpi` |
| `fixture.sh` | Generates two minimal test-only APKs for verifying package install, update, and uninstall handling on an isolated emulator. |
| `catalog-fixture.sh` | Builds a test-only app catalog fixture for large-library emulator testing. |
| `PickerFixture.java` | Generates deterministic sample images for Android Photo Picker import instrumentation tests. |
