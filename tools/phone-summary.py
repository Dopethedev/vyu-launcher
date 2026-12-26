"""Summarize Vyu's exported single-device frame durations, without ADB access.

Run python3 tools/phone-summary.py evidence/m32-18/frames.csv
"""
import argparse
import csv
import math
import statistics
from collections import defaultdict

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('csv', type=argparse.FileType('r'))
    args = parser.parse_args()
    runs = defaultdict(list)
    for row in csv.DictReader(args.csv):
        duration = float(row['durationMs'])
        deadline = float(row['deadlineMs'])
        if not math.isfinite(duration) or not math.isfinite(deadline) or min(duration, deadline) <= 0:
            raise ValueError('Expected positive durations and deadline intervals')
        runs[row['version'], row['task']].append((duration, deadline))
    for (version, task), frames in runs.items():
        ms = sorted(duration for duration, _ in frames)
        count = len(ms)
        late = sum(duration > deadline for duration, deadline in frames)
        print(f'{version} / {task} / {count} frames / median {statistics.median(ms):.1f} ms / '
              f'p95 {ms[math.ceil(.95*count)-1]:.1f} ms / late {late/count:.1%} / '
              f'over 100 ms {sum(t>100 for t in ms)} / max {ms[-1]:.1f} ms')

if __name__ == '__main__':
    main()
