#!/usr/bin/env python3
"""Drive the app's welcome flow through adb, and say what it found at each step.

Coordinates come from the live hierarchy, never from a guess. Every step prints
whether it found its target, and when it did not it prints the texts and content
descriptions that were actually on screen, so a failure describes the screen.
"""
import os
import re
import subprocess
import sys
import time

out, tag = sys.argv[1], sys.argv[2]


def sh(cmd, timeout=120):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)


def dump():
    sh("adb shell uiautomator dump /sdcard/ui.xml")
    path = os.path.join(out, "%s-ui.xml" % tag)
    r = sh("adb pull /sdcard/ui.xml %s" % path)
    if r.returncode != 0:
        print("DUMP FAILED: %s" % r.stdout.strip())
        return ""
    try:
        with open(path, encoding="utf-8", errors="replace") as handle:
            return handle.read()
    except OSError as exc:
        print("DUMP UNREADABLE: %s" % exc)
        return ""


def nodes(xml):
    for match in re.finditer(r"<node[^>]*?/?>", xml):
        node = match.group(0)
        fields = dict(re.findall(r'([\w-]+)="([^"]*)"', node))
        bounds = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", fields.get("bounds", ""))
        if bounds:
            x1, y1, x2, y2 = map(int, bounds.groups())
            fields["cx"] = (x1 + x2) // 2
            fields["cy"] = (y1 + y2) // 2
        yield fields


def find(xml, **match):
    for fields in nodes(xml):
        if all(fields.get(k) == v for k, v in match.items()):
            return fields
    return None


def describe(xml, label):
    texts = sorted({n.get("text", "") for n in nodes(xml) if n.get("text")})
    descs = sorted({n.get("content-desc", "") for n in nodes(xml) if n.get("content-desc")})
    pkgs = sorted({n.get("package", "") for n in nodes(xml) if n.get("package")})
    print("%s texts=%s descs=%s packages=%s" % (label, texts, descs, pkgs))


def dismiss_system_dialogs(xml):
    """Taps Wait on an "isn't responding" dialog, which otherwise covers the app.

    The CI emulator ANRs its own launcher and system processes under a software
    GPU; the dialog is the top window and nothing behind it can be seen or tapped
    until it goes.
    """
    for fields in nodes(xml):
        text = fields.get("text", "")
        if "responding" in text:
            wait = find(xml, text="Wait")
            if wait and "cx" in wait:
                print("DISMISS: %r, tapping Wait at (%d,%d)" % (text, wait["cx"], wait["cy"]))
                tap(wait)
                return True
            close = find(xml, text="Close app")
            if close and "cx" in close:
                print("DISMISS: %r, tapping Close app at (%d,%d)" % (text, close["cx"], close["cy"]))
                tap(close)
                return True
    return False


def step(name, **match):
    xml = dump()
    for _ in range(3):
        if dismiss_system_dialogs(xml):
            time.sleep(2.0)
            xml = dump()
        else:
            break
    found = find(xml, **match)
    if found and "cx" in found:
        print("STEP %s -> found at (%d,%d)" % (name, found["cx"], found["cy"]))
    else:
        print("STEP %s -> NOT FOUND" % name)
        describe(xml, "STEP %s screen:" % name)
    return found


def tap(found):
    sh("adb shell input tap %d %d" % (found["cx"], found["cy"]))
    time.sleep(0.9)


field = step("name-field", **{"class": "android.widget.EditText"})
if field:
    tap(field)
    sh("adb shell input text Benchmark")
    time.sleep(0.6)

next_button = step("next-button", text="Next")
if next_button:
    tap(next_button)

time.sleep(1.2)

skip = step("skip-sign-in", text="Skip sign in")
if skip:
    tap(skip)

describe(dump(), "AFTER FLOW:")
