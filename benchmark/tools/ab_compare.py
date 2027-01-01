#!/usr/bin/env python3
"""Compare two heads measured alternately on one device, and refuse to flatter.

The route this compares on is an emulator with a software GPU: two runs of the
same code were 19.5% apart. So a delta only means something if it is larger than
the spread the same code shows when it is measured more than once in the same
session. This script computes that spread from the data itself, prints it next
to every delta, and says "below what this route can resolve" instead of calling
a small difference a win.

Cold launch is compared as timeToInitialDisplayMs (milliseconds from the start
call to the first frame), which is the app-opening number; the frame metrics are
compared alongside it because the same run also scrolls Home once.

Usage:
    python3 benchmark/tools/ab_compare.py <results-dir>

The directory holds A1.json, B1.json, A2.json, B2.json ... as ab_run.sh writes
them: A is the head compared against (the baseline), B is the head under test.
"""

from __future__ import annotations

import glob
import json
import os
import re
import statistics
import sys

METRICS = (
    "timeToInitialDisplayMs",
    "timeToFullDisplayMs",
    "frameDurationCpuMs",
    "frameOverrunMs",
)

# (metric, percentile, the label printed for it)
ROWS = (
    ("timeToInitialDisplayMs", 50, "timeToInitialDisplayMs P50 (cold launch, ms)"),
    ("timeToInitialDisplayMs", 90, "timeToInitialDisplayMs P90 (cold launch, ms)"),
    ("frameDurationCpuMs", 50, "frameDurationCpuMs P50"),
    ("frameDurationCpuMs", 90, "frameDurationCpuMs P90"),
    ("frameOverrunMs", 50, "frameOverrunMs P50"),
)


def percentile(values: list[float], pct: float) -> float:
    if not values:
        return float("nan")
    ordered = sorted(values)
    if len(ordered) == 1:
        return ordered[0]
    rank = (pct / 100.0) * (len(ordered) - 1)
    low = int(rank)
    high = min(low + 1, len(ordered) - 1)
    weight = rank - low
    return ordered[low] * (1.0 - weight) + ordered[high] * weight


def frames(path: str) -> dict[str, list[float]]:
    """Every sample of every metric in one result file, flattened."""
    with open(path, "r", encoding="utf-8") as handle:
        data = json.load(handle)
    collected: dict[str, list[float]] = {name: [] for name in METRICS}
    for bench in data.get("benchmarks", []):
        for name in METRICS:
            # Frame metrics are sampled, one list per iteration, and live under
            # sampledMetrics. Startup timing is one value per iteration and lives
            # under metrics. Reading only the first made every launch row print
            # "this metric is not in the result files" while the number sat in the
            # file the tool had just opened.
            metric = (bench.get("sampledMetrics", {}).get(name)
                      or bench.get("metrics", {}).get(name))
            if not metric:
                continue
            for run in metric.get("runs", []):
                if isinstance(run, list):
                    collected[name].extend(float(v) for v in run)
                else:
                    collected[name].append(float(run))
    return collected


def label(path: str) -> tuple[str, int]:
    name = os.path.basename(path)
    match = re.match(r"([AB])(\d+)\.json$", name)
    if not match:
        return ("?", 0)
    return (match.group(1), int(match.group(2)))


def main(argv: list[str]) -> int:
    if len(argv) != 1:
        print("usage: ab_compare.py <results-dir>")
        return 2
    paths = sorted(glob.glob(os.path.join(argv[0], "*.json")))
    if not paths:
        print("::error::No result files in {} - nothing was measured.".format(argv[0]))
        return 1

    rounds: dict[str, dict[int, dict[str, list[float]]]] = {"A": {}, "B": {}}
    for path in paths:
        side, number = label(path)
        if side not in rounds:
            print("skipping {} (not an A/B result file)".format(path))
            continue
        rounds[side][number] = frames(path)

    if not rounds["A"] or not rounds["B"]:
        print("::error::Need at least one A and one B result file.")
        return 1

    lines: list[str] = []
    lines.append("| side | round | frames | launch P50 | launch P90 | CPU P50 | CPU P90 | overrun P50 |")
    lines.append("| --- | --- | --- | --- | --- | --- | --- | --- |")
    per_round: dict[str, dict[int, dict[str, float]]] = {"A": {}, "B": {}}
    for side in ("A", "B"):
        for number in sorted(rounds[side]):
            data = rounds[side][number]
            cpu = data["frameDurationCpuMs"]
            over = data["frameOverrunMs"]
            launch = data["timeToInitialDisplayMs"]
            per_round[side][number] = {
                "launch_p50": percentile(launch, 50),
                "launch_p90": percentile(launch, 90),
                "cpu_p50": percentile(cpu, 50),
                "cpu_p90": percentile(cpu, 90),
                "over_p50": percentile(over, 50),
            }
            lines.append(
                "| {} | {} | {} | {:.1f} | {:.1f} | {:.1f} | {:.1f} | {:.1f} |".format(
                    side, number, len(cpu),
                    per_round[side][number]["launch_p50"],
                    per_round[side][number]["launch_p90"],
                    per_round[side][number]["cpu_p50"],
                    per_round[side][number]["cpu_p90"],
                    per_round[side][number]["over_p50"],
                )
            )

    keys = (
        ("launch_p50", "timeToInitialDisplayMs P50 (cold launch, ms)"),
        ("launch_p90", "timeToInitialDisplayMs P90 (cold launch, ms)"),
        ("cpu_p50", "frameDurationCpuMs P50"),
        ("cpu_p90", "frameDurationCpuMs P90"),
        ("over_p50", "frameOverrunMs P50"),
    )

    verdicts: list[str] = []
    for key, title in keys:
        a_values = [per_round["A"][n][key] for n in per_round["A"]]
        b_values = [per_round["B"][n][key] for n in per_round["B"]]
        if not a_values or not b_values:
            continue
        if any(v != v for v in a_values + b_values):  # NaN: the metric is absent
            verdicts.append("| {} | no samples | no samples | - | - | this metric is not in the result files |".format(title))
            continue
        a_median = statistics.median(a_values)
        b_median = statistics.median(b_values)
        # The noise floor is the spread the same code shows across its own
        # rounds: half of the widest A or B range, as a share of that median.
        spread = max(
            (max(a_values) - min(a_values)) if len(a_values) > 1 else 0.0,
            (max(b_values) - min(b_values)) if len(b_values) > 1 else 0.0,
        )
        floor = (spread / 2.0) / a_median * 100.0 if a_median else float("nan")
        delta = (b_median - a_median) / a_median * 100.0 if a_median else float("nan")
        few = min(len(a_values), len(b_values)) < 3
        if few:
            # The spread of two numbers is not a noise estimate, it is the
            # distance between two numbers. With fewer than three rounds per side
            # a 1.3% difference crossed a +/-0.9% "floor" between two heads whose
            # app code was identical, so no verdict is given at all.
            call = ("too few rounds ({}) to call this - run at least 3 rounds per side"
                    .format(min(len(a_values), len(b_values))))
        elif abs(delta) > floor:
            call = "moved {:.1f}%, outside the noise floor of +/-{:.1f}%".format(delta, floor)
        else:
            call = ("below what this route can resolve: {:.1f}% against a noise floor of "
                    "+/-{:.1f}% - not a win and not a regression".format(delta, floor))
        verdicts.append("| {} | {:.1f} | {:.1f} | {:+.1f}% | +/-{:.1f}% | {} |".format(
            title, a_median, b_median, delta, floor, call))

    lines.append("")
    lines.append("| metric | A median | B median | delta | noise floor | verdict |")
    lines.append("| --- | --- | --- | --- | --- | --- |")
    lines.extend(verdicts)

    table = "\n".join(lines)
    print(table)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as handle:
            handle.write("## Benchmark A/B\n\n" + table + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
