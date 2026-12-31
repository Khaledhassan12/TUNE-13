#!/usr/bin/env python3
"""Print the memory rows a model run logged, and fail if it logged none.

The workflow's last word on the measurement is this script. A job that booted a device, ran
nothing and produced no rows must not come out green: a green tick here is read as "the
numbers are fine", which is the one thing the run cannot say if it measured nothing.

Rows come from `ModelMemoryTest` under the tag `ModelMemory`, one per step:

    MEMORY|<step>|<peakKb>|<rssKb>|<pssKb>|<nativeKb>|<note>

Peak is the kernel's `VmHWM` for the test process, reset before each step, so each row is that
step's own peak rather than the maximum of everything before it. Resident is `VmRSS` at the end
of the step. PSS and native PSS come from the platform's own accounting.

Usage:
    python3 benchmark/tools/print_memory.py [model-memory.txt]

Writes the same table into $GITHUB_STEP_SUMMARY when that is set.
"""

from __future__ import annotations

import os
import sys


def megabytes(value: int) -> str:
    return "-" if value < 0 else "{:.1f}".format(value / 1024.0)


def parse(lines: list[str]) -> list[dict[str, object]]:
    rows = []
    for line in lines:
        line = line.strip()
        # logcat wraps the row in its own prefix (`I/ModelMemory( 6292): ...`), so the row
        # starts wherever MEMORY| does rather than at the beginning of the line.
        marker = line.find("MEMORY|")
        if marker < 0:
            continue
        parts = line[marker:].split("|")
        if len(parts) < 7:
            continue
        rows.append(
            {
                "step": parts[1],
                "peak": int(parts[2]),
                "rss": int(parts[3]),
                "pss": int(parts[4]),
                "native": int(parts[5]),
                "note": parts[6],
            }
        )
    return rows


def main(argv: list[str]) -> int:
    path = argv[0] if argv else "model-memory.txt"
    if not os.path.exists(path):
        print(f"::error::{path} does not exist, so this run measured nothing.")
        return 1
    with open(path, "r", encoding="utf-8") as handle:
        rows = parse(handle.readlines())
    if not rows:
        print(f"::error::No MEMORY rows in {path}, so this run measured nothing. "
              "Do not read a green run here as a number.")
        return 1

    table = [
        "| step | peak RSS | resident | PSS | native PSS | note |",
        "| --- | --- | --- | --- | --- | --- |",
    ]
    for row in rows:
        table.append(
            "| {} | {} MB | {} MB | {} MB | {} MB | {} |".format(
                row["step"],
                megabytes(int(row["peak"])),
                megabytes(int(row["rss"])),
                megabytes(int(row["pss"])),
                megabytes(int(row["native"])),
                row["note"],
            )
        )
    body = "\n".join(table)
    print(body)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as summary:
            summary.write("## Model memory\n\n")
            summary.write(body)
            summary.write("\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
