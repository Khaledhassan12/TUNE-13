#!/usr/bin/env bash
# Cold launch, two apps, one device, alternating.
#
# Force-stop, launch, read the framework's own TotalTime and WaitTime, and swap
# which app goes first every round so a warming runner lands on both. The first
# launch of each freshly installed APK is discarded: it pays for the dexopt and
# neither app should carry that into the numbers.
#
# The package names are read off the device rather than assumed: install one APK,
# diff the third-party package list, install the other, diff again.
set -uo pipefail

ROUNDS=${ROUNDS:-6}
OUT=/tmp/launch.txt
: > "$OUT"

install_apk() {
    local apk="$1"
    if ! adb install -r -g "$apk" > /tmp/install.log 2>&1; then
        echo "::error::install failed for $apk"
        cat /tmp/install.log
        return 1
    fi
    echo "installed $apk"
}

before=$(adb shell pm list packages -3 | sort)
install_apk apks/tune13.apk || exit 1
after_tune=$(adb shell pm list packages -3 | sort)
install_apk apks/bitchord.apk || exit 1
after_both=$(adb shell pm list packages -3 | sort)

TUNE_PKG=$(comm -13 <(printf '%s\n' "$before") <(printf '%s\n' "$after_tune") | sed 's/^package://' | head -1)
BC_PKG=$(comm -13 <(printf '%s\n' "$after_tune") <(printf '%s\n' "$after_both") | sed 's/^package://' | head -1)

component() {
    adb shell cmd package resolve-activity --brief "$1" | tail -1 | tr -d '\r'
}

TUNE=$(component "${TUNE_PKG:-none}")
BC=$(component "${BC_PKG:-none}")
echo "tune13  package: ${TUNE_PKG:-?} component: ${TUNE:-?}"
echo "bitchord package: ${BC_PKG:-?} component: ${BC:-?}"
adb shell dumpsys package "${TUNE_PKG:-none}" | grep -m1 versionName || true
adb shell dumpsys package "${BC_PKG:-none}" | grep -m1 versionName || true
ls -l apks
sha256sum apks/*.apk || true

case "$TUNE" in */*) ;; *) echo "::error::no launchable activity for TUNE-13"; exit 1;; esac
case "$BC" in */*) ;; *) echo "::error::no launchable activity for BitChord"; exit 1;; esac

# Discarded warm-up: one launch each, after the install's dexopt.
for c in "$TUNE" "$BC"; do
    adb shell am force-stop "${c%%/*}" > /dev/null 2>&1
    adb shell am start -W -n "$c" > /dev/null 2>&1
    sleep 3
done

for r in $(seq 1 "$ROUNDS"); do
    if [ $((r % 2)) -eq 0 ]; then order="tune13 bitchord"; else order="bitchord tune13"; fi
    for app in $order; do
        if [ "$app" = "tune13" ]; then c="$TUNE"; else c="$BC"; fi
        adb shell am force-stop "${c%%/*}" > /dev/null 2>&1
        sleep 2
        out=$(adb shell am start -W -n "$c" 2>&1)
        total=$(printf '%s\n' "$out" | sed -n 's/.*TotalTime: \([0-9]*\).*/\1/p' | head -1)
        wait=$(printf '%s\n' "$out" | sed -n 's/.*WaitTime: \([0-9]*\).*/\1/p' | head -1)
        echo "$app $r ${total:-NA} ${wait:-NA}" >> "$OUT"
        echo "$app round $r total=${total:-NA} wait=${wait:-NA}"
        sleep 2
    done
done
cat "$OUT"
