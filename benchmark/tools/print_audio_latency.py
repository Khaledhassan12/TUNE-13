#!/usr/bin/env python3
"""Print the tap-to-audio numbers a device run wrote, and fail if it wrote none.

The last word on a measurement is this script. A job that booted an emulator,
ran nothing and produced no result file must not come out green: a green tick
here is read as "the numbers are fine", which is the one thing a run that
measured nothing cannot say.

Usage:
    python3 benchmark/tools/print_audio_latency.py [result.json]

With no argument it looks for audio-latency.json in the working directory.
Writes the same table into $GITHUB_STEP_SUMMARY when that is set.
"""

from __future__ import annotations

import json
import os
import sys


def median(values: list[float]) -> float:
    ordered = sorted(values)
    if not ordered:
        return float("nan")
    middle = len(ordered) // 2
    if len(ordered) % 2:
        return ordered[middle]
    return (ordered[middle - 1] + ordered[middle]) / 2.0


def mark(sample: dict, key: str) -> float | None:
    value = sample.get(key)
    return float(value) if isinstance(value, (int, float)) else None


def summarise(samples: list[dict], key: str) -> tuple[int, float, float, float]:
    values = [v for v in (mark(s, key) for s in samples) if v is not None]
    if not values:
        return 0, float("nan"), float("nan"), float("nan")
    return len(values), median(values), min(values), max(values)


def main(argv: list[str]) -> int:
    path = argv[0] if argv else "audio-latency.json"
    if not os.path.isfile(path):
        print(
            "::error::No %s was written, so this run measured nothing. "
            "Do not read a green run here as a number." % path
        )
        return 1

    with open(path, "r", encoding="utf-8") as handle:
        data = json.load(handle)

    lines: list[str] = []
    lines.append("### Play request to first audio frame")
    lines.append("")
    lines.append(
        "Device: %s (API %s), %s, source: %s"
        % (
            data.get("device", "?"),
            data.get("sdk", "?"),
            data.get("audio", "?"),
            data.get("source", "?"),
        )
    )
    lines.append("")
    lines.append("All times in ms, measured from the play request.")
    lines.append("")
    lines.append(
        "| case | samples | total P50 | total min | total max "
        "| ready P50 | decoder P50 | track P50 | playing P50 | advancing P50 |"
    )
    lines.append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |")

    failures: list[str] = []
    for case in data.get("cases", []):
        samples = case.get("samples", [])
        good = [s for s in samples if not s.get("error")]
        for sample in samples:
            if sample.get("error"):
                failures.append("%s: %s" % (case.get("case"), sample["error"]))

        count, total_med, total_min, total_max = summarise(good, "totalMs")
        _, ready_med, _, _ = summarise(good, "readyMs")
        _, decoder_med, _, _ = summarise(good, "decoderMs")
        _, track_med, _, _ = summarise(good, "trackMs")
        _, playing_med, _, _ = summarise(good, "playingMs")
        _, advancing_med, _, _ = summarise(good, "advancingMs")

        def fmt(value: float) -> str:
            return "-" if value != value else "%.0f" % value

        lines.append(
            "| %s | %d/%d | %s | %s | %s | %s | %s | %s | %s | %s |"
            % (
                case.get("case", "?"),
                count,
                len(samples),
                fmt(total_med),
                fmt(total_min),
                fmt(total_max),
                fmt(ready_med),
                fmt(decoder_med),
                fmt(track_med),
                fmt(playing_med),
                fmt(advancing_med),
            )
        )

    lines.append("")
    decoders = sorted(
        {
            s.get("decoder")
            for case in data.get("cases", [])
            for s in case.get("samples", [])
            if s.get("decoder")
        }
    )
    if decoders:
        lines.append("Decoder: %s" % ", ".join(decoders))
        lines.append("")
    if failures:
        lines.append("Failed samples (%d):" % len(failures))
        for failure in failures[:20]:
            lines.append("- %s" % failure)
        lines.append("")

    notes = [
        (case.get("case"), case.get("note"))
        for case in data.get("cases", [])
        if case.get("note")
    ]
    if notes:
        lines.append("What each case is:")
        lines.append("")
        for name, note in notes:
            lines.append("- **%s** - %s" % (name, note))
        lines.append("")

    table = "\n".join(lines)
    print(table)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as summary:
            summary.write(table)
            summary.write("\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
