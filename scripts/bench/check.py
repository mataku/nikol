#!/usr/bin/env python3
"""Checks bench results against the limits in AGENTS.md (Performance) and exits 1 when one is over.

Usage: check.py <result file>...
A result file is either what run.sh writes or what NIKOL_PROBE names; the kind is read from its lines.
"""
import re
import statistics
import sys
from pathlib import Path

# Seconds for one cat of each generated file, at the size below.
CAT_LIMITS = {"ascii": 0.48, "japanese": 0.25, "sgr": 0.37}
# rows cols, as stty size prints them.
SIZE = "40 122"
# Milliseconds from a key to the frame that shows it.
KEY_LIMITS = {"p50": 3.0, "p95": 5.0}


def check_cat(lines):
    problems = []
    sizes = [line.split(maxsplit=1)[1] for line in lines if line.startswith(("size ", "size-after "))]
    if any(size != SIZE for size in sizes):
        problems.append(f"measured at {sizes}, not {SIZE} (rows cols): the limits hold only at 122x40")
    times = {}
    for line in lines:
        parts = line.split()
        if len(parts) == 3 and parts[0] in CAT_LIMITS:
            times.setdefault(parts[0], []).append(float(parts[2]))
    for name, limit in CAT_LIMITS.items():
        if name not in times:
            problems.append(f"{name}: no runs")
            continue
        # The median, so that one run slowed by something else on the machine does not decide.
        median = statistics.median(times[name])
        verdict = "ok" if median <= limit else "OVER"
        print(f"cat {name}: median {median:.3f} s of {len(times[name])} runs, limit {limit} s: {verdict}")
        if median > limit:
            problems.append(f"cat {name}: {median:.3f} s > {limit} s")
    return problems


def check_probe(lines):
    line = next((line for line in lines if line.startswith("key to drawn ")), None)
    if line is None or "n=0" in line:
        return ["key to drawn: no keys were measured"]
    problems = []
    for key, limit in KEY_LIMITS.items():
        match = re.search(rf"\b{key}=([0-9.]+)ms", line)
        if match is None:
            problems.append(f"key to drawn: no {key}")
            continue
        value = float(match.group(1))
        verdict = "ok" if value <= limit else "OVER"
        print(f"key to drawn {key}: {value:.2f} ms, limit {limit} ms: {verdict}")
        if value > limit:
            problems.append(f"key to drawn {key}: {value:.2f} ms > {limit} ms")
    return problems


def main(paths):
    if not paths:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    problems = []
    for path in paths:
        lines = Path(path).read_text().splitlines()
        if any(line.startswith("key to drawn ") for line in lines):
            problems += check_probe(lines)
        elif any(line.startswith("size ") for line in lines):
            problems += check_cat(lines)
        else:
            problems.append(f"{path}: neither a run.sh result nor a NIKOL_PROBE result")
    for problem in problems:
        print(f"FAIL {problem}", file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
