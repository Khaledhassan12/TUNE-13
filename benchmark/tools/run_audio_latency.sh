#!/usr/bin/env bash
# Runs the play-request-to-first-audio measurement on the emulator the workflow
# just booted, and makes sure a failure says why.
#
# This is a script and not a `script:` block because that block runs every line
# as its own `/usr/bin/sh -c`: a backslash-joined command arrives truncated, and
# a variable set on one line is gone on the next. Two runs were spent learning
# that. One line here, in a file, is one command.
#
# The other half is the reporting. A failed step used to say only "exit code 1",
# and the job log needs a session to read, so nothing could be diagnosed without
# a browser. Every failure below prints itself as an annotation instead, which
# the API returns to anyone.
#
# Usage, from the repository root, on a booted device:
#   bash benchmark/tools/run_audio_latency.sh
set -u

PACKAGE=khaled.hassan.tune13.dev
SAMPLE=t13-audio-sample.m4a
PORT=8087
RESULT=audio-latency.json

note() { echo "::error::$*"; }
section() { echo; echo "--- $*"; }

status=0

section "the audio server"
python3 benchmark/tools/serve_audio.py \
  --file "$SAMPLE" --port "$PORT" \
  --first-byte-delay-ms 120 --bytes-per-second 262144 \
  > serve_audio.log 2>&1 &
SERVER=$!
trap 'kill "$SERVER" 2>/dev/null || true' EXIT
sleep 2

if ! adb reverse "tcp:$PORT" "tcp:$PORT"; then
  note "adb reverse did not map tcp:$PORT, so the device cannot reach the server"
  status=1
fi

if ! curl -s -o /dev/null -w "server answered %{http_code} in %{time_total}s\n" \
  -r 0-1023 "http://127.0.0.1:$PORT/$SAMPLE"; then
  note "the audio server did not answer on 127.0.0.1:$PORT"
  cat serve_audio.log
  status=1
fi

section "gradle"
# A clean buffer, so the lines read back below are this run's.
adb logcat -c || true
./gradlew :app:connectedDevDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=khaled.hassan.tune13.playback.PlaybackStartLatencyTest \
  -Pandroid.testInstrumentationRunnerArguments.streamUrl="http://127.0.0.1:$PORT/$SAMPLE" \
  > gradle.log 2>&1
GRADLE=$?
echo "gradle exited $GRADLE"

if [ "$GRADLE" -ne 0 ]; then
  status=1
  section "gradle output, last 40 lines"
  tail -40 gradle.log
  tail -6 gradle.log | while IFS= read -r line; do
    [ -n "$line" ] && echo "::error::gradle: $line"
  done
  section "instrumented test failures"
  find app/build/outputs/androidTest-results -name '*.xml' -print0 2>/dev/null \
    | xargs -0 grep -h -E '<failure|testsuite .*failures="[1-9]' 2>/dev/null \
    | head -6 | while IFS= read -r line; do
        echo "::error::test: $line"
      done
fi

section "results"
# The test logs every sample as well as writing the file, because the
# connected test task uninstalls the app when it finishes and the uninstall
# takes the app's external files with it. The logcat copy is the one that
# survives; the file is preferred only because it is already structured.
adb logcat -d -s T13AUDIO:I > logcat.txt || true
if [ -s logcat.txt ]; then
  # "SAMPLE {" and not "T13AUDIO SAMPLE": logcat puts the tag in its own
  # column, so the tag and the message are separated by spaces and a colon.
  # This is the marker print_audio_latency.py reads, so the two agree on what
  # counts as a sample.
  grep -c "SAMPLE {" logcat.txt | sed 's/^/sample lines in logcat: /'
fi

if adb pull "/sdcard/Android/data/$PACKAGE/files/$RESULT" "$RESULT"; then
  echo "read the result file"
elif grep -q "SAMPLE {" logcat.txt; then
  echo "the result file was gone, as expected; the samples are in logcat"
else
  note "no result file and no sample lines, so nothing was measured"
  status=1
fi

exit "$status"
