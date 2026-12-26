#!/bin/bash
[[ "${ANDROID_SERIAL:?}" == emulator-* ]] || exit 2
set -e
adb shell 'am force-stop dev.vyu.launcher; am start -n dev.vyu.launcher/.MainActivity; sleep 1.7'
for t in .05 .10 .15 .20 .25 .35; do
    echo "Delay $t s"
    adb shell "input swipe 930 1020 117 1020 240; sleep $t; input tap 181 229; sleep 1.15; dumpsys window|grep mCurrentFocus"
    adb shell 'am force-stop dev.vyu.launcher; am start -n dev.vyu.launcher/.MainActivity; sleep 1.7'
done
