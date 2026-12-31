#!/usr/bin/env bash
# Alternating A/B/A/B measurement of two heads on one device.
#
# The emulator on a free runner is noisy between runs, not inside one: two runs
# of the same code came out 19.5% apart. Comparing two heads in two different
# runs therefore compares the machine, not the change. This script keeps the
# comparison inside one job on one runner and alternates the sides, so a drift
# over the session lands on both of them instead of on one.
#
#   BASE_DIR  checkout of the head to compare against (A)   default: base
#   HEAD_DIR  checkout of the head under test (B)           default: head
#   ROUNDS    A/B pairs to run                              default: 4
#   OUT       where the result files are kept               default: /tmp/ab-results
#
# Each side is measured ROUNDS times. A side that produces no result file stops
# the run: a green job that measured nothing is the failure this route was built
# to avoid.
set -uo pipefail

BASE_DIR=${BASE_DIR:-base}
HEAD_DIR=${HEAD_DIR:-head}
ROUNDS=${ROUNDS:-4}
# The tab A/B measures one test, so a round is not two tests long.
CLASS_FILTER=${CLASS_FILTER:-khaled.hassan.tune13.benchmark.TabReturnBenchmark}
OUT=${OUT:-/tmp/ab-results}

mkdir -p "$OUT"

run_one() {
    local side="$1" dir="$2" round="$3"
    echo "=== $side round $round in $dir ==="
    # Remove both packages first. Two heads can carry different version codes,
    # and installing the older one over the newer is refused as a downgrade; a
    # fresh install also means every round starts from the same empty app.
    adb uninstall khaled.hassan.tune13.benchmark >/dev/null 2>&1
    adb uninstall khaled.hassan.tune13.benchmarktests >/dev/null 2>&1
    local class_arg=""
    if [ -n "${CLASS_FILTER:-}" ]; then
        class_arg="-Pandroid.testInstrumentationRunnerArguments.class=${CLASS_FILTER}"
    fi
    if ! ( cd "$dir" && ./gradlew --quiet :benchmark:connectedBenchmarkAndroidTest $class_arg ); then
        echo "FAILED: $side round $round did not complete"
        return 1
    fi
    local found
    found=$(find "$dir/benchmark/build" -name '*benchmarkData.json' 2>/dev/null | head -1)
    if [ -z "$found" ]; then
        echo "FAILED: $side round $round wrote no benchmarkData.json"
        return 1
    fi
    cp "$found" "$OUT/${side}${round}.json" || return 1
    echo "kept $OUT/${side}${round}.json"
}

for round in $(seq 1 "$ROUNDS"); do
    # Alternate the order so a warm emulator or a warming runner does not sit on
    # one side: even rounds measure A first, odd rounds measure B first.
    if [ $((round % 2)) -eq 0 ]; then
        run_one A "$BASE_DIR" "$round" || exit 1
        run_one B "$HEAD_DIR" "$round" || exit 1
    else
        run_one B "$HEAD_DIR" "$round" || exit 1
        run_one A "$BASE_DIR" "$round" || exit 1
    fi
done

echo "=== result files ==="
ls -l "$OUT"
