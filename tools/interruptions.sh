#!/bin/bash
set -e
[[ "${ANDROID_SERIAL:?}" == emulator-* ]] || exit 2
W="${1:-evidence}"
# Start at Home with Vyu in preview.
adb shell 'am force-stop dev.vyu.launcher; am start -n dev.vyu.launcher/.MainActivity; sleep 1.5'
for i in 1 2 3; do
  adb shell 'input tap 414 215; sleep .09; input keyevent BACK; sleep .55; input tap 538 1976; sleep .19; input tap 967 175; sleep .55; input motionevent DOWN 942 1042; input motionevent MOVE 515 1042; input motionevent MOVE 834 1042; input motionevent UP 919 1042; sleep .75; dumpsys window |grep mCurrentFocus'
  adb exec-out screencap -p >"$W/interrupt$i.png"
done
adb shell 'input swipe 930 1020 117 1020 240; sleep .05; input tap 181 229; sleep 1.5; dumpsys window |grep mCurrentFocus'
adb shell 'am start -n dev.vyu.launcher/.MainActivity; sleep .6; input keyevent HOME; sleep .55; am start -n dev.vyu.launcher/.MainActivity; sleep .5; dumpsys window | grep mCurrentFocus'
adb logcat -b crash -d -t 10
