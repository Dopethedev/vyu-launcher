#!/usr/bin/env bash
# Dedicated English API 35 test emulator with Daily in column 2, 1080x2400 at 440 dpi.
# Never run on a user's phone. The app's test signature and layout must already match.
set -euo pipefail
[[ "${ANDROID_SERIAL:-}" = emulator-* ]]
[[ $(adb shell getprop ro.build.version.sdk |tr -d '\r') = 35 ]]
[[ $(adb shell wm size) = *1080x2400* ]]
p=dev.vyu.launcher
out=${1:?Specify a scratch directory}
mkdir -p "$out"
adb install -r app/build/outputs/apk/capture/app-capture.apk
adb shell "am force-stop $p; cmd package compile -m verify -f $p; am start -W -n $p/.MainActivity"
dump() {
    adb shell "am broadcast -a androidx.profileinstaller.action.SAVE_PROFILE -n $p/androidx.profileinstaller.ProfileInstallReceiver; sleep 1; pm dump-profiles --dump-classes-and-methods $p"
    adb shell "cat /data/misc/profman/$p-primary.prof.txt" | tr -d '\r' | LC_ALL=C grep -E '^[HSP]*Ldev/vyu/launcher/' | LC_ALL=C sort -u > "$out/$1.txt"
    wc -l "$out/$1.txt"
}
sleep 5
adb exec-out screencap -p > "$out/start.png"
dump startup
for i in 1 2 3; do
    adb shell 'input tap 414 206; sleep 1.2; input tap 574 1820; sleep .7; input tap 541 1981; sleep 1; input text ca; sleep .5; input tap 967 170; sleep .75; input swipe 930 1340 103 1340 260; sleep 1; input swipe 140 1300 945 1300 260; sleep 1'
    adb exec-out screencap -p > "$out/end$i.png"
done
dump baseline
# Discard unstable synthetic names and use only the load-time subset for DEX layout.
grep -v 'ExternalSynthetic' "$out/baseline.txt" > "$out/baseline-prof.txt"
grep -E '^(L|H?S)' "$out/startup.txt" | grep -v 'ExternalSynthetic' > "$out/startup-prof.txt"
