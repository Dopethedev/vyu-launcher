"""Recompute swipe rates from Vyu's SurfaceFlinger presentation samples.

Reads a local CSV only. No ADB or device required.
Usage: python3 tools/swipe-report.py evidence/v13/presentation.csv
"""
import argparse
import collections
import csv
import statistics


def rates(times):
    if len(times) < 2 or times[0] != 0 or times != sorted(set(times)):
        raise ValueError("Expected strictly increasing presentation times relative to the first frame")
    full = sum(0 < t <= 960 for t in times) / .96
    middle = sum(100 <= t < 800 for t in times) / .70
    gap = max(b - a for a, b in zip(times, times[1:]) if a < 960)
    return full, middle, gap, times[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('csv', type=argparse.FileType('r'))
    args = parser.parse_args()
    samples = collections.defaultdict(list)
    for row in csv.DictReader(args.csv):
        data = rates([float(t) for t in row['presentationTimesMs'].split()])
        samples[row['pass'], row['action']].append(data)
    for (build, action), records in samples.items():
        full, middle, gaps, initial = zip(*records)
        print(f"{build} / {action} / {len(records)} swipes / "
              f"{statistics.mean(full):.1f} FPS full / {statistics.mean(middle):.1f} FPS middle / "
              f"{statistics.mean(initial):.1f} ms mean first gap / {max(gaps):.1f} ms longest gap")


if __name__ == '__main__':
    main()
