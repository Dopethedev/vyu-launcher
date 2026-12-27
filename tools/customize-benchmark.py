"""Measure first Customize frames and native heap on a disposable API 35 AVD.

Use the English 1080x2400 fixture at 337 dpi with 1.3x fonts, an empty
Home slot at (520,1700), and a visible Studio tab. Run once per installed
preview build. Does not install, clear app data, change settings or tap Done.
"""
import argparse
import csv
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = 'dev.vyu.launcher'
OFFSETS = ('HandleInputStart', 'AnimationStart', 'PerformTraversalsStart',
           'DrawStart', 'SyncQueued', 'FrameCompleted', 'FrameDeadline')


def frame_stats(lines):
    frames = []
    for line in lines.splitlines():
        if line.startswith('Flags,'):
            columns = line.rstrip(',').split(',')
        elif line.startswith('0,'):
            row = dict(zip(columns, map(int, line.rstrip(',').split(','))))
            start = row['IntendedVsync']
            if 0 < row['FrameCompleted'] - start < 10**10:
                frames.append([start] + [round((row[k] - start) / 1e6, 3) for k in OFFSETS])
    return frames


def summarize(frames):
    if len(frames) < 2:
        raise RuntimeError('Too few rendered frames to measure the interaction')
    return dict(n=len(frames), worst_ui_ms=round(max(t[5] - t[1] for t in frames), 1),
                worst_frame_ms=round(max(t[6] for t in frames), 1),
                late=sum(t[6] > t[7] for t in frames))


class Trial:
    def __init__(self, serial, out):
        self.out = out
        self.serial = serial
        if not serial.startswith('emulator-') or self.shell('getprop ro.kernel.qemu') != '1':
            raise RuntimeError('Use a disposable emulator only')
        if (self.shell('getprop ro.build.version.sdk') != '35' or
                not self.shell('wm size').endswith('1080x2400') or
                not self.shell('wm density').endswith('337') or
                self.shell('settings get system font_scale') != '1.3'):
            raise RuntimeError('Expected API 35 at 1080x2400, 337 dpi and 1.3x text')

    def adb(self, *args):
        return subprocess.check_output(['adb', '-s', self.serial, *args], timeout=30)

    def shell(self, command):
        return self.adb('shell', command).decode().strip()

    def launch(self):
        self.shell(f'am force-stop {PACKAGE}; am start -W -n {PACKAGE}/.MainActivity')
        time.sleep(3.5)

    def memory(self):
        lines = self.shell('dumpsys meminfo ' + PACKAGE)
        heap = re.search(r'Native Heap\s+([0-9 ]+)\n', lines)
        totals = [int(re.search(key + r':\s+(\d+)', lines)[1])
                  for key in ('TOTAL PSS', 'Native Heap', 'Java Heap')]
        return [*totals, int(heap[1].split()[-2])]

    def labels(self):
        xml = self.shell('uiautomator dump /data/local/tmp/vyu-trial.xml >/dev/null; '
                         'cat /data/local/tmp/vyu-trial.xml')
        return {n.get('text'): tuple(map(int, re.findall(r'\d+', n.get('bounds'))))
                for n in ET.fromstring(xml).iter('node')
                if n.get('package') == PACKAGE and n.get('text')}

    def tap(self, bounds):
        x, y, right, bottom = bounds
        if bottom >= 2300:
            raise RuntimeError('Control not fully visible')
        self.shell(f'input tap {(x+right)//2} {(y+bottom)//2}')
        time.sleep(.85)

    def opening(self, number, delay):
        self.launch()
        home = self.memory()
        # Mark the last Edit frame on the guest. Host round trips at this point
        # would give the toolbar extra time to prepare the quick opening.
        self.shell(f'dumpsys gfxinfo {PACKAGE} reset >/dev/null; '
                   f'input swipe 520 1700 520 1700 740; sleep {delay:.2f}; '
                   f'dumpsys gfxinfo {PACKAGE} framestats >/data/local/tmp/vyu-before.txt; '
                   'input tap 275 2079')
        time.sleep(1.2)
        before = frame_stats(self.shell('cat /data/local/tmp/vyu-before.txt'))
        split = max(row[0] for row in before)
        frames = frame_stats(self.shell(f'dumpsys gfxinfo {PACKAGE} framestats'))
        if not any(row[0] == split for row in frames):
            raise RuntimeError('Lost the Edit frame boundary')
        sheet = self.memory()
        if not {'Preview', 'Cancel'}.issubset(self.labels()):
            raise RuntimeError('Customize failed to open at the fixture coordinates')
        return dict(n=number, wait=delay, home=home[:3], sheet=sheet[:3], frames=frames,
                    split=split, edit=summarize([r for r in frames if r[0] <= split]),
                    tap=summarize([r for r in frames if r[0] > split]))

    def record_memory(self, writer):
        def checkpoint(stage):
            data = [stage, *self.memory()]
            writer.writerow(data)
            print(data, flush=True)

        actions = []

        def action(name, command, settle=.85):
            self.shell(f'dumpsys gfxinfo {PACKAGE} reset >/dev/null; input {command}')
            time.sleep(settle)
            data = frame_stats(self.shell(f'dumpsys gfxinfo {PACKAGE} framestats'))
            if not data:
                raise RuntimeError('No rendered frames for ' + name)
            actions.append(dict(name=name, frames=data))

        self.launch()
        time.sleep(.5)
        checkpoint('Home')
        self.shell('input swipe 520 1700 520 1700 740')
        time.sleep(2.4)
        checkpoint('Edit')
        self.tap(self.labels()['Customize'])
        time.sleep(1.5)
        self.capture('sheet')
        checkpoint('Customize')
        cards = self.labels()
        if 'Koi' not in cards:
            self.tap(cards['Studio'])
            cards = self.labels()
        for index, name in enumerate(['Himal', 'Koi', 'Apex', 'Echo', 'Koi', 'Himal', 'Echo']):
            left, top, right, bottom = cards[name]
            if bottom >= 2300:
                raise RuntimeError('Theme not fully visible')
            action(name, f'tap {(left + right)//2} {(top + bottom)//2}')
            checkpoint(name)
            if index in (1, 2):
                self.capture(name.lower())
        for _ in range(2):
            action('ScrollDown', 'swipe 539 2020 539 1150 650', .6)
            action('ScrollUp', 'swipe 539 1150 539 2020 650', .6)
        self.out.with_name(self.out.name + '-actions.json').write_text(json.dumps(actions))
        time.sleep(2.5)
        checkpoint('Settled')
        if 'Cancel' not in self.labels():
            raise RuntimeError('Unexpected sheet state')
        self.shell('input keyevent 4; sleep .7; input keyevent 4')
        time.sleep(2.5)
        checkpoint('Home again')
        if 'Search' not in self.labels():
            raise RuntimeError('Did not return to Home')

    def capture(self, name):
        self.out.with_name(f'{self.out.name}-{name}.png').write_bytes(
            self.adb('exec-out', 'screencap', '-p'))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('serial')
    parser.add_argument('prefix', type=Path)
    args = parser.parse_args()
    trial = Trial(args.serial, args.prefix)
    args.prefix.parent.mkdir(parents=True, exist_ok=True)
    with args.prefix.with_suffix('.jsonl').open('x') as stream:
        for number, wait in enumerate([0, 1.65] * 4):
            row = trial.opening(number, wait)
            print(number, wait, row['edit'], row['tap'], flush=True)
            print(json.dumps(row), file=stream, flush=True)
    trial.shell('input keyevent 4; sleep .4; input keyevent 4')
    with Path(str(args.prefix) + '-memory.csv').open('x', newline='') as stream:
        writer = csv.writer(stream)
        writer.writerow(['stage', 'pss_KiB', 'native_pss_KiB', 'java_pss_KiB', 'native_allocated_KiB'])
        trial.record_memory(writer)


if __name__ == '__main__':
    main()
