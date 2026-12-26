#!/usr/bin/env bash
# For a disposable Android 15 emulator only. Checks that the embedded
# baseline can be installed. No phone, role or layout changes.
set -euo pipefail
[[ ${ANDROID_SERIAL:-} = emulator-* ]]
[[ $(adb shell getprop ro.build.version.sdk |tr -d '\r') = 35 ]]
app=dev.vyu.launcher
adb shell "am force-stop $app; cmd package compile -m verify -f $app"
adb shell "am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE -n $app/androidx.profileinstaller.ProfileInstallReceiver"
adb shell "am force-stop $app; cmd package compile -m speed-profile -f $app"
adb shell "dumpsys package dexopt | grep -A5 '\[$app\]' | head -6"
adb shell "am start -W -n $app/.MainActivity; sleep 2; dumpsys window | grep mCurrentFocus"
