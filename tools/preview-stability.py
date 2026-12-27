"""Exercise the Android 15 emulator fixture in preview, without saving a draft.

Use the same English Apex layout and display settings as customize-benchmark.py,
with Daily in slot two. Start Vyu on Home before running the script.
"""
import argparse
import csv
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "dev.vyu.launcher"


class Preview:
    def __init__(self, serial):
        if not serial.startswith("emulator-"):
            raise RuntimeError("Select a disposable emulator")
        self.serial = serial
        if (self.shell("getprop ro.kernel.qemu") != "1" or
                self.shell("getprop ro.build.version.sdk") != "35" or
                not self.shell("wm size").endswith("1080x2400") or
                not self.shell("wm density").endswith("337") or
                self.shell("settings get system font_scale") != "1.3"):
            raise RuntimeError("Expected a 1080x2400 API 35 emulator, 337 dpi and 1.3x text")
        self.pid = self.shell("pidof " + PACKAGE)
        self.start = time.monotonic()
        self.home()

    def shell(self, cmd):
        return subprocess.check_output(["adb", "-s", self.serial, "shell", cmd],
                                       text=True, timeout=30).strip()

    def labels(self):
        raw = self.shell("f=$(mktemp /data/local/tmp/vyu.XXXXXX) || exit 1; "
                         "trap 'rm -f \"$f\"' EXIT; "
                         "uiautomator dump \"$f\" >/dev/null && cat \"$f\"")
        labels = {}
        for node in ET.fromstring(raw).iter("node"):
            if node.get("package") != PACKAGE:
                continue
            label = node.get("text") or node.get("content-desc")
            if label:
                left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                labels[label] = ((left + right) // 2, (top + bottom) // 2)
        return labels

    def home(self):
        if self.shell("pidof " + PACKAGE) != self.pid:
            raise RuntimeError("Vyu process changed")
        labels = self.labels()
        if "Daily" not in labels or "Search" not in labels or "Customize" in labels:
            raise RuntimeError("Expected the test Home layout")
        return labels

    def run_input(self, command, wait=.65):
        self.shell("dumpsys window | grep mCurrentFocus | grep -q 'dev.vyu.launcher/' "
                   "|| exit 1; input " + command)
        time.sleep(wait)

    def tap(self, labels, key):
        x, y = labels[key]
        if not (0 < x < 1080 and 0 < y < 2280):
            raise RuntimeError("Control not fully visible")
        self.run_input(f"tap {x} {y}")

    def cycle(self):
        home = self.home()
        # A long host scheduling pause can leave an injected swipe on
        # its starting page. Report it even if a second attempt succeeds.
        for command, target, origin in [
                ("swipe 930 1640 110 1640 350", "App Library", "Search"),
                ("swipe 110 1640 930 1640 350", "Search", "App Library")]:
            for attempt in range(2):
                self.run_input(command)
                visible = self.labels()
                if target in visible:
                    break
                if origin not in visible or attempt:
                    raise RuntimeError("Paging failed to reach " + target)
                print(self.seconds(), "Missed swipe to", target, flush=True)
        self.tap(home, "Daily")
        if "Folder name" not in self.labels():
            raise RuntimeError("Folder did not open")
        self.run_input("keyevent BACK")
        self.tap(home, "Search")
        self.tap(self.labels(), "Cancel")
        self.run_input("swipe 520 1700 520 1700 740", .1)
        self.tap(self.labels(), "Customize")
        cards = self.labels()
        for name in ("Himal", "Koi", "Apex"):
            self.tap(cards, name)
        self.run_input("swipe 539 2020 539 1150 550")
        self.run_input("swipe 539 1150 539 2020 550")
        self.tap(self.labels(), "Cancel")
        self.run_input("keyevent BACK")
        self.home()

    def memory(self):
        data = self.shell("dumpsys meminfo " + PACKAGE)
        return [int(re.search(key + r":\s+(\d+)", data)[1])
                for key in ("TOTAL PSS", "Native Heap", "Java Heap", "Graphics")]

    def seconds(self):
        return round(time.monotonic() - self.start, 1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    parser.add_argument("output", type=Path)
    parser.add_argument("--seconds", type=int, default=900)
    args = parser.parse_args()
    trial = Preview(args.serial)
    count = 0
    with args.output.open("x") as f:
        writer = csv.writer(f)
        writer.writerow(["elapsed_s", "cycles", "pss_KiB", "native_KiB", "java_KiB", "graphics_KiB"])
        while True:
            sample = [trial.seconds(), count, *trial.memory()]
            print(*sample, flush=True)
            writer.writerow(sample)
            f.flush()
            if sample[0] >= args.seconds:
                break
            trial.cycle()
            count += 1
    trial.home()
    trial.shell("dumpsys gfxinfo " + PACKAGE + " reset >/dev/null")
    time.sleep(5)
    print(trial.shell("dumpsys gfxinfo " + PACKAGE + " | grep 'Total frames rendered'"))
    print("Completed", count, "cycles with the original process and Home controls")


if __name__ == "__main__":
    main()
