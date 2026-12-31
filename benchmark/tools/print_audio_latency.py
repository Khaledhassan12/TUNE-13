#!/usr/bin/env python3
"""Print the play-request-to-first-audio numbers a device run wrote, and fail if
the run wrote none.

The last word on a measurement is this script. A job that booted an emulator,
ran nothing and produced no numbers must not come out green: a green tick here
is read as "the numbers are fine", which is the one thing a run that measured
nothing cannot say.

Two inputs, because the numbers can arrive two ways:

    python3 benchmark/tools/print_audio_latency.py audio-latency.json
    python3 benchmark/tools/print_audio_latency.py --logcat logcat.txt

The JSON is what the test writes on the device. The logcat form is the fallback
that matters in CI: the connected test task uninstalls the app when it finishes,
and the uninstall takes the app's files with it, so the file can be gone by the
time anything reads it. The same samples are logged as `T13AUDIO SAMPLE {...}`
lines, which outlive the app.

Writes the table into $GITHUB_STEP_SUMMARY when that is set.
"""

from __future__ import annotations

import json
import os
import sys

# With `logcat -v raw` the line is the message alone; in the default format the
# tag is its own column, so the marker starts at "SAMPLE". Both are accepted.
SAMPLE_MARKERS = ("T13AUDIO SAMPLE ", "SAMPLE {")
META_MARKERS = ("T13AUDIO META ", "META {")
QUEUE_MARKERS = ("T13AUDIO QUEUE ", "QUEUE {")


def payload(line: str, markers: tuple[str, ...]) -> str | None:
    for marker in markers:
        index = line.find(marker)
        if index >= 0:
            return line[index + len(marker) - (1 if marker.endswith("{") else 0):].strip()
    return None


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


def load_json(path: str) -> dict:
    with open(path, "r", encoding="utf-8") as handle:
        return json.load(handle)


def load_logcat(path: str) -> dict:
    """Rebuild the report from the lines the test logged.

    Logcat wraps the payload in its own columns, so everything from the prefix
    on is the JSON object the test wrote.
    """
    meta: dict = {}
    queue: list[dict] = []
    cases: dict[str, list[dict]] = {}
    order: list[str] = []
    with open(path, "r", encoding="utf-8", errors="replace") as handle:
        for line in handle:
            body = payload(line, SAMPLE_MARKERS)
            if body is not None:
                try:
                    record = json.loads(body)
                except json.JSONDecodeError:
                    continue
                name = record.get("case", "?")
                if name not in cases:
                    cases[name] = []
                    order.append(name)
                cases[name].append(record.get("sample", {}))
                continue
            body = payload(line, QUEUE_MARKERS)
            if body is not None:
                try:
                    queue.append(json.loads(body))
                except json.JSONDecodeError:
                    continue
                continue
            body = payload(line, META_MARKERS)
            if body is not None:
                try:
                    meta = json.loads(body)
                except json.JSONDecodeError:
                    continue
    return {
        **meta,
        "queue": queue,
        "cases": [{"case": name, "samples": cases[name]} for name in order],
    }


def render(data: dict) -> str:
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

    queue = data.get("queue") or []
    if queue:
        lines.append("")
        lines.append("### What a tap costs before the player is asked for anything")
        lines.append("")
        lines.append(
            "| songs in the queue | mapping P50 | mapping min | mapping max | with shuffle P50 |"
        )
        lines.append("| --- | --- | --- | --- | --- |")
        for row in sorted(queue, key=lambda r: r.get("songs", 0)):
            lines.append(
                "| %s | %.1f | %.1f | %.1f | %.1f |"
                % (
                    row.get("songs", "?"),
                    row.get("plainP50Ms", float("nan")),
                    row.get("plainMinMs", float("nan")),
                    row.get("plainMaxMs", float("nan")),
                    row.get("shuffleP50Ms", float("nan")),
                )
            )
        lines.append("")
        lines.append(
            "Media items are built for the whole queue before the player is called, "
            "so this is paid on every tap, not once."
        )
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

    return "\n".join(lines)


def main(argv: list[str]) -> int:
    if argv and argv[0] == "--logcat":
        path = argv[1] if len(argv) > 1 else "logcat.txt"
        if not os.path.isfile(path):
            print("::error::No %s was written, so this run measured nothing." % path)
            return 1
        data = load_logcat(path)
    else:
        path = argv[0] if argv else "audio-latency.json"
        if not os.path.isfile(path):
            print(
                "::error::No %s was written, so this run measured nothing. "
                "Do not read a green run here as a number." % path
            )
            return 1
        data = load_json(path)

    if not data.get("cases"):
        print("::error::No samples were found, so this run measured nothing.")
        return 1

    table = render(data)
    print(table)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as summary:
            summary.write(table)
            summary.write("\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
