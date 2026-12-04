#!/usr/bin/env python3
"""Verify one Windows Java 17 projection run with ProjectionVsyncWitness attached."""
import argparse
import json
import math
from pathlib import Path
import re
import sys


STAGES = ("tangent", "handoff", "radial-up")
WITNESS = re.compile(
    r"\[vsync-witness\] (\S+) sample=(\d+) option=(true|false) interval=(-?\d+) "
    r"active=(true|false) display=(\S+) hz=(\d+) xy=(-?\d+,-?\d+) size=(\d+x\d+)$"
)
METRICS = re.compile(
    r"\[projection-capture\] (\S+) frame metrics: samples=(\d+), "
    r"average=([.\d]+) ms, max=([.\d]+) ms, over50ms=(\d+)$"
)


def verify(log: str, expected_on: bool = True) -> dict:
    stages = {}
    finished = 0
    active = None
    samples = []
    for line in log.splitlines():
        arm = re.search(r"\[projection-capture\] (\S+) capture armed\b", line)
        if arm:
            if active is not None or len(stages) >= len(STAGES) or arm[1] != STAGES[len(stages)]:
                raise ValueError(f"Unexpected capture order at {arm[1]}")
            active = arm[1]
        if "[vsync-witness]" in line:
            hit = WITNESS.search(line)
            if not hit or hit[1] != active or int(hit[2]) != len(samples) + 1:
                raise ValueError("Malformed or out-of-stage native measurement")
            if (hit[3] == "true") != expected_on or int(hit[4]) != int(expected_on):
                raise ValueError(f"{active}: saved VSync={hit[3]}, effective interval={hit[4]}")
            if hit[5] != "true" or hit[6] == "null" or int(hit[7]) <= 0:
                raise ValueError(f"{active}: an active window on an identified monitor is required")
            samples.append((hit[6], int(hit[7]), hit[8], hit[9]))
        metrics = METRICS.search(line)
        if metrics:
            if active != metrics[1] or len(samples) != 2 or samples[0] != samples[1]:
                raise ValueError(f"{metrics[1]}: two matching in-stage native measurements required")
            display, hz, position, size = samples[0]
            count, avg, maximum, over = int(metrics[2]), float(metrics[3]), float(metrics[4]), int(metrics[5])
            if not (0 < avg <= maximum and math.isfinite(maximum) and count * avg >= 8000
                    and 0 <= over <= count and bool(over) == (maximum > 50)):
                raise ValueError(f"{active}: invalid or short frame sample")
            if expected_on:
                period = 1000 / hz
                if not 0.85 * period <= avg <= 1.15 * period or over > max(1, count * 0.01):
                    raise ValueError(f"{active}: {avg:.2f} ms at {hz} Hz, {over}/{count} intervals over 50 ms")
            stages[active] = dict(display=display, refreshHz=hz, position=position, size=size,
                                  option=expected_on, nativeInterval=int(expected_on),
                                  samples=count, averageMs=avg, maximumMs=maximum, over50ms=over)
            active, samples = None, []
        if "[projection-capture] result=" in line:
            if "[projection-capture] result=true, captures complete" not in line or tuple(stages) != STAGES:
                raise ValueError("Incomplete projection")
            finished += 1
    if tuple(stages) != STAGES or finished != 1 or active is not None:
        raise ValueError("A single completed three-stage projection is required")
    return dict(status="VSYNC_ON_VERIFIED" if expected_on else "VSYNC_OFF_CONTROL", stages=stages)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path, help="logs/latest.log from the disposable projection profile")
    parser.add_argument("--off-control", action="store_true", help="Verify a saved-off preference and native interval zero")
    args = parser.parse_args()
    try:
        print(json.dumps(verify(args.log.read_text(encoding="utf-8"), not args.off_control), indent=2))
    except (OSError, ValueError) as error:
        sys.exit(f"VSync verification failed: {error}")
