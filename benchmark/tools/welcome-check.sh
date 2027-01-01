#!/usr/bin/env bash
# Does the shipped app survive the welcome flow?
#
# Installs the release APK users get, launches it, drives the welcome flow the way
# the Home benchmark's setup block does (a name, Next, Skip sign in), then reads
# whether the process is still alive and whether its window is still there.
#
# Every reading is written to a file and printed with its size and exit code, so
# an empty answer can be told apart from a read that never ran. Nothing here
# changes the app; it is all adb.
set -uo pipefail

PKG=${PKG:-khaled.hassan.tune13}
ACT=${ACT:-khaled.hassan.tune13/.LauncherDefault}
OUT=${OUT:-/tmp/welcome}
DRIVE="$(cd "$(dirname "$0")" && pwd)/welcome-drive.py"
rm -rf "$OUT"; mkdir -p "$OUT"

echo "package: $PKG"
echo "activity: $ACT"
echo "driver: $DRIVE"

report() { # report <name> <file> <exit code>
    local name="$1" file="$2" rc="$3"
    echo "---- $name | exit=$rc | bytes=$(wc -c < "$file" 2>/dev/null || echo missing) ----"
    if [ -s "$file" ]; then cat "$file"; else echo "(empty)"; fi
    echo "---- end $name ----"
}

shell_to() { # shell_to <name> <device command>
    local name="$1" cmd="$2" f="$OUT/$1.txt"
    adb shell "$cmd" > "$f" 2>&1
    report "$name" "$f" "$?"
}

readings() { # readings <tag>
    local tag="$1"
    shell_to "$tag-pidof"        "pidof $PKG"
    shell_to "$tag-window"       "dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp'"
    shell_to "$tag-activities"   "dumpsys activity activities | grep -iE 'mResumedActivity|ResumedActivity' | head -10"
    shell_to "$tag-exit-info"    "dumpsys activity exit-info $PKG"
    shell_to "$tag-crash-buffer" "logcat -d -b crash"
    shell_to "$tag-app-log"      "logcat -d -t 800 | grep -iE '$PKG|AndroidRuntime|FATAL' | tail -60"
}

flow() { # flow <iteration>
    local n="$1"
    echo
    echo "############ iteration $n ############"
    adb uninstall "$PKG" > "$OUT/$n-uninstall.txt" 2>&1
    report "$n-uninstall" "$OUT/$n-uninstall.txt" "$?"

    adb install -r -g apks/tune13-release.apk > "$OUT/$n-install.txt" 2>&1
    local irc=$?
    report "$n-install" "$OUT/$n-install.txt" "$irc"
    [ $irc -ne 0 ] && return 1

    shell_to "$n-version" "dumpsys package $PKG | grep -m2 -E 'versionName|versionCode'"

    adb shell am start -W -n "$ACT" > "$OUT/$n-launch.txt" 2>&1
    report "$n-launch" "$OUT/$n-launch.txt" "$?"
    sleep 3

    echo "### before the flow ###"
    readings "$n-before"

    python3 "$DRIVE" "$OUT" "$n"

    sleep 1
    echo "### one second after the flow ###"
    readings "$n-after-flow"

    sleep 8
    echo "### nine seconds after the flow ###"
    readings "$n-late"
}

flow 1
flow 2

echo
echo "############ summary ############"
for f in "$OUT"/*-pidof.txt; do
    printf '%s: ' "$(basename "$f")"
    if [ -s "$f" ]; then printf 'alive, pid %s\n' "$(tr -d '\n' < "$f")"; else printf 'NOT RUNNING\n'; fi
done
echo "exit reasons recorded in the *-exit-info.txt files above"
