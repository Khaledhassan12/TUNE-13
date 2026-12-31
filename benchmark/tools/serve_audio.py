#!/usr/bin/env python3
"""Serve one audio file over HTTP the way a network does, for the latency test.

The app's streamed playback has to fetch before it can decode, and a `file://`
URI hides that cost entirely. This server puts it back, deterministically:

  * a fixed wait before the first byte of every response, which stands in for
    the round trip to a CDN. Real, and the same on every run, so a before/after
    comparison is about the app and not about the network.
  * an optional byte-rate ceiling, so a track cannot arrive in one burst.
  * Range requests, because Media3 asks for them and a server that ignores
    them makes the player fetch the whole file before it starts.

The device reaches it through `adb reverse tcp:8087 tcp:8087`, so the URL the
test plays is `http://127.0.0.1:8087/<name>`.

Usage:
    python3 benchmark/tools/serve_audio.py --file sample.m4a --port 8087 \
        --first-byte-delay-ms 120 --bytes-per-second 262144
"""

from __future__ import annotations

import argparse
import os
import re
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

RANGE_RE = re.compile(r"bytes=(\d*)-(\d*)")
CHUNK = 16 * 1024


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    payload_path = ""
    first_byte_delay_s = 0.0
    bytes_per_second = 0

    def log_message(self, fmt: str, *args) -> None:  # quieter runs
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _range(self) -> tuple[int, int] | None:
        size = os.path.getsize(self.payload_path)
        header = self.headers.get("Range")
        if not header:
            return None
        match = RANGE_RE.match(header.strip())
        if not match:
            return None
        start_raw, end_raw = match.group(1), match.group(2)
        if start_raw == "":
            # suffix range: the last N bytes
            length = int(end_raw or 0)
            start = max(0, size - length)
            end = size - 1
        else:
            start = int(start_raw)
            end = int(end_raw) if end_raw else size - 1
        if start >= size:
            return None
        return start, min(end, size - 1)

    def do_HEAD(self) -> None:  # noqa: N802
        size = os.path.getsize(self.payload_path)
        self.send_response(200)
        self.send_header("Content-Type", "audio/mp4")
        self.send_header("Content-Length", str(size))
        self.send_header("Accept-Ranges", "bytes")
        self.end_headers()

    def do_GET(self) -> None:  # noqa: N802
        size = os.path.getsize(self.payload_path)
        span = self._range()
        if span is None:
            start, end = 0, size - 1
            self.send_response(200)
        else:
            start, end = span
            self.send_response(206)
            self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        length = end - start + 1
        self.send_header("Content-Type", "audio/mp4")
        self.send_header("Content-Length", str(length))
        self.send_header("Accept-Ranges", "bytes")
        self.end_headers()

        # The round trip, before any of the body.
        if self.first_byte_delay_s:
            time.sleep(self.first_byte_delay_s)

        remaining = length
        position = start
        started = time.monotonic()
        sent = 0
        with open(self.payload_path, "rb") as handle:
            handle.seek(position)
            while remaining > 0:
                chunk = handle.read(min(CHUNK, remaining))
                if not chunk:
                    break
                try:
                    self.wfile.write(chunk)
                except (BrokenPipeError, ConnectionResetError):
                    return
                remaining -= len(chunk)
                sent += len(chunk)
                if self.bytes_per_second > 0:
                    due = started + sent / float(self.bytes_per_second)
                    ahead = due - time.monotonic()
                    if ahead > 0:
                        time.sleep(ahead)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--file", required=True)
    parser.add_argument("--port", type=int, default=8087)
    parser.add_argument("--first-byte-delay-ms", type=int, default=120)
    parser.add_argument("--bytes-per-second", type=int, default=262_144)
    args = parser.parse_args(argv)

    if not os.path.isfile(args.file):
        print("no such file: %s" % args.file, file=sys.stderr)
        return 1

    Handler.payload_path = os.path.abspath(args.file)
    Handler.first_byte_delay_s = max(0, args.first_byte_delay_ms) / 1000.0
    Handler.bytes_per_second = max(0, args.bytes_per_second)

    server = ThreadingHTTPServer(("0.0.0.0", args.port), Handler)
    print(
        "serving %s on :%d (first byte +%dms, %d bytes/s)"
        % (args.file, args.port, args.first_byte_delay_ms, args.bytes_per_second),
        flush=True,
    )
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        while True:
            time.sleep(3600)
    except KeyboardInterrupt:
        server.shutdown()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
