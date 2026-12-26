"""Sample HWUI frame timestamps during manual gestures. No taps, screenshots, resets or installs."""
import argparse
import csv
import math
from pathlib import Path
import statistics
import subprocess
import time

PACKAGE = "dev.vyu.launcher"


def frames(output):
    columns = []
    for line in output.splitlines():
        if line.startswith("Flags,"):
            columns = line.rstrip(",").split(",")
        elif columns and line.startswith("0,"):
            values = dict(zip(columns, map(int, line.rstrip(",").split(","))))
            start = values["IntendedVsync"]
            end = values["FrameCompleted"]
            deadline = values.get("FrameDeadline", 0)
            if 0 < end - start < 10_000_000_000:
                yield (start, end, deadline if start < deadline < start + 1_000_000_000 else 0)


def summarize(rows):
    durations = sorted((end - start) / 1e6 for start, end, _ in rows)
    if not durations:
        return "No completed frames recorded. Check the selected device, app and gesture."
    late = [end > deadline for _, end, deadline in rows if deadline]
    missed = (f"{sum(late)}/{len(late)} late ({100 * sum(late) / len(late):.2f}%)"
              if late else "No frame deadlines available from this Android build")
    return (f"{len(rows)} frames, median {statistics.median(durations):.2f} ms, "
            f"p95 {durations[math.ceil(.95 * len(rows)) - 1]:.2f} ms, "
            f"max {max(durations):.2f} ms, {missed}.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial", help="Device serial shown by adb devices")
    parser.add_argument("output", type=Path, help="New CSV file")
    parser.add_argument("--seconds", type=int, default=45, choices=range(5, 301), metavar="5..300")
    args = parser.parse_args()

    def sample():
        result = subprocess.check_output(
            ["adb", "-s", args.serial, "shell", "dumpsys", "gfxinfo", PACKAGE, "framestats"],
            timeout=8, text=True)
        return list(frames(result))

    if args.output.exists():
        parser.error("Choose a new output name to keep existing samples.")
    cutoff = max((row[0] for row in sample()), default=0)
    rows = {}
    print("Start the gesture now. Keep Vyu in the foreground.", flush=True)
    finish = time.monotonic() + args.seconds
    while time.monotonic() < finish:
        time.sleep(min(.8, max(0, finish - time.monotonic())))
        for row in sample():
            if row[0] > cutoff:
                rows[row[0]] = row
    with args.output.open("x", newline="") as out:
        writer = csv.writer(out)
        writer.writerow(["intendedNs", "completedNs", "deadlineNs"])
        writer.writerows(rows.values())
    print(summarize(rows.values()))


if __name__ == "__main__":
    main()
