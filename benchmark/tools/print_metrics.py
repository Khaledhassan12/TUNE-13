#!/usr/bin/env python3
"""Print the frame numbers a benchmark run wrote, and fail if it wrote none.

The workflow's last word on a measurement is this script. A job that booted a
device, ran nothing and produced no result file must not come out green: a green
tick here is read as "the numbers are fine", which is the one thing this run
cannot say if it measured nothing.

Usage:
    python3 benchmark/tools/print_metrics.py [result.json ...]

With no arguments it looks under benchmark/build for *benchmarkData.json.
Writes the same table into $GITHUB_STEP_SUMMARY when that is set.
"""

from __future__ import annotations

import glob
import json
import os
import sys


def find_results(argv: list[str]) -> list[str]:
    if argv:
        return argv
    found = glob.glob("benchmark/build/**/*benchmarkData.json", recursive=True)
    return sorted(found)


def percentile(runs: list[float], pct: float) -> float:
    """The percentile androidx.benchmark reports, from the raw runs."""
    if not runs:
        return float("nan")
    ordered = sorted(runs)
    if len(ordered) == 1:
        return ordered[0]
    rank = (pct / 100.0) * (len(ordered) - 1)
    low = int(rank)
    high = min(low + 1, len(ordered) - 1)
    weight = rank - low
    return ordered[low] * (1.0 - weight) + ordered[high] * weight


def flatten(runs: list) -> list[float]:
    """Frame metrics arrive as one list of frames per iteration."""
    flat: list[float] = []
    for run in runs:
        if isinstance(run, list):
            flat.extend(float(v) for v in run)
        else:
            flat.append(float(run))
    return flat


def metric_rows(name: str, metric: dict) -> list[str]:
    runs = flatten(metric.get("runs", []))
    if not runs:
        return [f"| {name} | no samples | - | - | - | - | - |"]
    # Frame metrics carry the framework's own percentiles; sample counts come
    # from the runs. Prefer the framework's numbers when they are there.
    p50 = metric.get("P50", percentile(runs, 50))
    p90 = metric.get("P90", percentile(runs, 90))
    p95 = metric.get("P95", percentile(runs, 95))
    p99 = metric.get("P99", percentile(runs, 99))
    return [
        "| {} | {} | {:.2f} | {:.2f} | {:.2f} | {:.2f} | {:.2f} |".format(
            name, len(runs), p50, p90, p95, p99, max(runs)
        )
    ]


def main(argv: list[str]) -> int:
    files = find_results(argv)
    if not files:
        print("::error::No benchmarkData.json was written, so this run measured nothing. "
              "Do not read a green run here as a number.")
        return 1

    lines: list[str] = []
    for path in files:
        with open(path, "r", encoding="utf-8") as handle:
            data = json.load(handle)
        lines.append(f"### {os.path.basename(path)}")
        lines.append("")
        for bench in data.get("benchmarks", []):
            title = "{}#{}{}".format(
                bench.get("className", "").rsplit(".", 1)[-1],
                bench.get("name", ""),
                " " + json.dumps(bench["params"]) if bench.get("params") else "",
            )
            lines.append(f"**{title}** - {bench.get('repeatIterations', '?')} iterations")
            lines.append("")
            lines.append("| metric | samples | P50 | P90 | P95 | P99 | worst |")
            lines.append("| --- | --- | --- | --- | --- | --- | --- |")
            for metric_name, metric in bench.get("metrics", {}).items():
                lines.extend(metric_rows(metric_name, metric))
            # Frame timing lands here, not in "metrics": one list of frames per
            # iteration, with the framework's own percentiles alongside.
            for metric_name, metric in bench.get("sampledMetrics", {}).items():
                lines.extend(metric_rows(metric_name, metric))
            lines.append("")

    table = "\n".join(lines)
    print(table)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as summary:
            summary.write("## Home benchmark\n\n")
            summary.write(table)
            summary.write("\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
