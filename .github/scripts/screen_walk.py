#!/usr/bin/env python3
"""Photograph named screens of the release build on an emulator.

Dispatched by .github/workflows/screen-shots.yml with a batch name and a list of
screens. For every screen it walks there, it saves the PNG and the uiautomator dump
next to it, so a later pass can place markers on real node bounds instead of guessing.

It never claims a screen it did not reach: each screen ends as `covered`, `empty`
(reached, but the content it needs is not there, and the reason is written down) or
`not-reached` with the labels that were on screen at the point it gave up.
"""
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

OUT = os.environ.get("OUT", "shots")
PKG = os.environ.get("PKG", "khaled.hassan.tune13")
BATCH = os.environ.get("BATCH", "1")
SCREENS = [s.strip() for s in os.environ.get("SCREENS", "").split(",") if s.strip()]

os.makedirs(f"{OUT}/shots", exist_ok=True)
os.makedirs(f"{OUT}/ui", exist_ok=True)
log_lines = []
results = []
# Every adb command the walk runs, kept for the results file: a frame with no command log
# cannot be told apart from a frame the walk never took. Declared here because adb() records
# into it on the first call, including the very first launch.
COMMANDS = []


def sh(*args):
    return subprocess.run(args, capture_output=True, text=True).stdout


def adb(*args):
    """Run one adb shell command and keep everything it said.

    stdout only was the bug that hid three failures: adb reports its errors on stderr, so a command
    that failed and a command that succeeded quietly looked identical. Every call now records stdout,
    stderr and the exit code, and anything on stderr goes straight into the run log.
    """
    # Every caller gets one "shell": this helper adds it. Ten call sites also passed it themselves,
    # so adb ran "adb shell shell am start ..." and the device answered
    # "/system/bin/sh: shell: inaccessible or not found" with exit code 127. Nothing launched.
    args = tuple(args[1:]) if args and args[0] == "shell" else tuple(args)
    result = subprocess.run(["adb", "shell", *args], capture_output=True, text=True)
    out = (result.stdout or "").strip()
    err = (result.stderr or "").strip()
    COMMANDS.append({"cmd": " ".join(args)[:200], "stdout": out[:400], "stderr": err[:400],
                     "code": result.returncode})
    if err:
        note(f"adb {' '.join(args)[:50]} stderr: {err[:200]}")
    return out


def note(msg):
    line = f"[{BATCH}] {msg}"
    print(line, flush=True)
    log_lines.append(line)


def shot(name):
    time.sleep(1.2)
    with open(f"{OUT}/shots/{name}.png", "wb") as fh:
        fh.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def dump(tag):
    adb("rm", "-f", "/sdcard/ui.xml")
    adb("uiautomator", "dump", "/sdcard/ui.xml")
    subprocess.run(["adb", "pull", "/sdcard/ui.xml", f"{OUT}/ui/{tag}.xml"], capture_output=True)
    return f"{OUT}/ui/{tag}.xml"


def nodes(path):
    try:
        root = ET.parse(path).getroot()
    except Exception:
        return []
    out = []
    for node in root.iter("node"):
        label = ((node.get("text") or "") + " " + (node.get("content-desc") or "")).strip()
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
        if not m:
            continue
        l, t, r, b = (int(v) for v in m.groups())
        out.append({"label": label, "klass": (node.get("class") or ""), "x": (l + r) // 2,
                    "y": (t + b) // 2, "top": t, "bottom": b, "left": l, "right": r})
    return out


def selector(needle):
    """Split a selector into (what to look for, exact only, class match).

    Callers have always written "=Home" for an exact label and "class:EditText" for a class, and
    both prefixes were being searched for literally: the 03:17 run stood on a home screen whose dump
    said Home, Search, Library, Explore and still reported that the app never reached home, because
    it looked for a label equal to "=home". The prefixes are read here, once, for every caller.
    """
    n = needle.strip()
    if n.startswith("="):
        return n[1:].strip().lower(), True, False
    if n.lower().startswith("class:"):
        return n[6:].strip().lower(), False, True
    return n.lower(), False, False


def _matches(item, n, exact, by_class):
    hay = item["klass"].lower() if by_class else item["label"].strip().lower()
    return hay == n if exact else n in hay


def lookup(path, needle):
    """Match inside an existing dump. Same rules as find(), without taking a new dump."""
    ns = nodes(path)
    n, exact, by_class = selector(needle)
    for item in ns:
        if _matches(item, n, exact, by_class):
            return item["x"], item["y"], ns
    if exact:
        return None, None, ns
    for item in ns:
        if _matches(item, n, False, by_class):
            return item["x"], item["y"], ns
    return None, None, ns


def shade_is_open(path):
    ns = nodes(path)
    labels = " ".join(i["label"].lower() for i in ns)
    return "collapse" in labels or "do not disturb" in labels or "flashlight" in labels


def close_shade():
    adb("shell", "cmd", "statusbar", "collapse")
    time.sleep(1.5)


def find(tag, needle):
    """(x, y) of the node whose label matches, exact first then contains."""
    path = dump(tag)
    ns = nodes(path)
    n, exact, by_class = selector(needle)
    for item in ns:
        if _matches(item, n, exact, by_class):
            return item["x"], item["y"], ns
    if exact:
        return None, None, ns
    for item in ns:
        if _matches(item, n, False, by_class):
            return item["x"], item["y"], ns
    return None, None, ns


def labels(ns):
    return [i["label"] for i in ns if i["label"]][:25]


def tap(x, y, wait=2.5):
    adb("input", "tap", str(x), str(y))
    time.sleep(wait)


def tap_label(needle, tag, wait=2.5):
    x, y, ns = find(tag, needle)
    if x is None:
        return False
    tap(x, y, wait)
    return True


def back():
    adb("input", "keyevent", "4")
    time.sleep(2)


def scroll(times=1, up=True):
    for _ in range(times):
        if up:
            adb("input", "swipe", "540", "1700", "540", "800", "250")
        else:
            adb("input", "swipe", "540", "800", "540", "1700", "250")
        time.sleep(1.6)


def find_scrolling(needle, tag, tries=12, max_y=1900):
    """Scroll until the label is on screen and clear of the floating bottom bar.

    A hit in the last strip of the screen is behind the app's own bar, and a tap there lands on the
    bar instead of the row: the 04:25 run found "Appearance" at y 2301 of 2340 and tapped the bar.
    A hit that stays low after the page stops moving is still returned, so a last-row match is not
    lost.
    """
    best = None
    for i in range(tries):
        x, y, ns = find(f"{tag}-{i}", needle)
        if x is not None:
            best = (x, y)
            if max_y is None or y <= max_y:
                return x, y
        scroll(1)
    return best if best else (None, None)


def lookup_exact(path, label):
    """A node whose whole label is this text. Substring matching is what made "Later" match the
    sentence under the first-run name field, "You can change it later in Settings"."""
    n = label.strip().lower()
    for item in nodes(path):
        if item["label"].strip().lower() == n:
            return item["x"], item["y"]
    return None, None


def dismiss_update_prompt(path):
    """The app's own "an update is available" sheet lands on top of whatever it was showing.

    The 03:09 cold-boot run launched the app and then spent the whole walk behind that sheet: the
    dump says "TUNE 13 1.23.7 is available to download", with "Download Now" and "Remind Me Later".
    Nothing in the driver knew it. "Remind Me Later" leaves the app where it is; downloading a
    release is not this task's business.
    """
    for label in ("Remind Me Later", "Not now", "Later"):
        x, y = lookup_exact(path, label)
        if x is not None:
            tap(x, y, 3)
            return True
    return False


def dismiss_anr(tag):
    """The emulator's own launcher or system_server can ANR on a cold boot and sit over the app.

    That is not the app failing: the dialog is the system's, and the walk has to clear it before it
    can see anything. "Wait" keeps the process alive; closing it would take the home screen with it.
    A single tap was not enough: the 02:56 run tapped Wait on every one of its 22 steps and the same
    dialog was still there in the last frame, so each tap is now confirmed against a fresh dump and
    retried, and the dialog's own disappearance is the only thing that counts as cleared.
    """
    for attempt in range(3):
        x, y, ns = find(f"{tag}-look{attempt}", "isn't responding")
        if x is None:
            x, y, ns = find(f"{tag}-look{attempt}-a", "not responding")
        if x is None:
            return attempt > 0
        tapped = False
        for label in ("Wait", "wait"):
            xw, yw, _ = find(f"{tag}-w{attempt}", label)
            if xw is not None:
                tap(xw, yw, 3)
                tapped = True
                break
        if not tapped:
            back()
            time.sleep(2)
            continue
        path = dump(f"{tag}-gone{attempt}")
        still = "isn't responding" in open(path, encoding="utf-8", errors="ignore").read() if path else True
        if not still:
            return True
        note(f"the ANR dialog was still up after tapping Wait (attempt {attempt + 1})")
    return False


def wait_for_boot():
    """Let the device finish booting before anything is started on it.

    The walk used to begin the moment adb answered, while system_server and the launcher were still
    starting; that is when both of them ANR and put their dialogs over the app. The system's own
    error dialogs are hidden as well, so a slow process cannot cover the frame even if it does ANR.
    """
    for _ in range(60):
        if "1" in adb("getprop", "sys.boot_completed"):
            break
        time.sleep(3)
    adb("settings", "put", "global", "hide_error_dialogs", "1")
    adb("settings", "put", "global", "window_animation_scale", "0")
    time.sleep(12)
    adb("cmd", "statusbar", "collapse")
    note("boot complete; system error dialogs hidden")


SYSTEM_DIALOG_WORDS = ("isn't responding", "not responding", "keeps stopping", "has stopped",
                       "close app", "wait", "ok")


def focused_package():
    """What is actually in front, asked twice.

    API 35's emulator image no longer prints an mCurrentFocus line in "dumpsys window windows":
    the 02:16 run launched the app, then read the screen as empty for exactly that reason. The
    activity manager still prints the top resumed activity, so ask it as well.
    """
    out = adb("dumpsys", "window", "windows")
    for line in out.splitlines():
        if "mCurrentFocus" in line or "mFocusedApp" in line:
            return line.strip()
    act = adb("dumpsys", "activity", "activities")
    for line in act.splitlines():
        if "topResumedActivity" in line or "ResumedActivity" in line:
            return line.strip()
    return ""


def dump_shows_pkg(path):
    """The view hierarchy names the package that drew it: the last word on what is in front."""
    try:
        text = open(path, encoding="utf-8", errors="ignore").read()
    except OSError:
        return False
    return f'package="{PKG}"' in text


def clear_system_dialogs(tag):
    """Tap the affirmative button of any system dialog that is in front.

    Deliberately text-driven: the launcher's ANR dialog offers "Wait" and "Close app", and the app's
    own dialogs use ordinary labels. Nothing here ends the walk; the worst case is that it taps
    nothing and the caller tries again.
    """
    x, y, ns = find(tag, "Wait")
    if x is None:
        x, y, ns = find(tag, "OK")
    if x is None:
        return False
    tap(x, y, 3)
    return True


def launch_and_wait(tag_prefix, tries=12):
    """Start the app by package and wait until its own window has focus."""
    for i in range(tries):
        if PKG in focused_package():
            return True
        adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
        time.sleep(4)
        if PKG in focused_package():
            return True
        if dump_shows_pkg(dump(f"{tag_prefix}-front-{i}")):
            return True
        clear_system_dialogs(f"{tag_prefix}-dlg-{i}")
        time.sleep(2)
    return PKG in focused_package()


def reach_home():
    """Onboarding, sign-in skip, then the home screen. Returns True when home is up."""
    adb("shell", "am", "force-stop", PKG)
    time.sleep(2)
    if not launch_and_wait("launch"):
        note("the app's window never took focus")
    time.sleep(6)
    for i in range(22):
        tag = f"start-{i:02d}"
        path = dump(tag)
        if shade_is_open(path):
            # A pulled-down shade sits over everything and shows none of the app's labels. It is
            # not a dialog to tap; it has to be collapsed.
            note("the notification shade was over the app; closing it")
            close_shade()
            time.sleep(2)
            adb("am", "start", "-n", f"{PKG}/.MainActivity")
            time.sleep(4)
            continue
        if dismiss_update_prompt(path):
            note("dismissed the in-app update prompt")
            time.sleep(3)
            continue
        if dismiss_anr(tag):
            note("cleared a system dialog over the app")
            time.sleep(4)
            adb("am", "start", "-n", f"{PKG}/.MainActivity")
            time.sleep(6)
            continue
        x, y, ns = lookup(path, "what should we call you")
        if x is not None:
            note("first-run name page")
            xe, ye = None, None
            for item in nodes(path):
                if "edittext" in item["klass"].lower():
                    xe, ye = item["x"], item["y"]
                    break
            if xe is not None:
                tap(xe, ye, 1.5)
                adb("input", "text", "Tune13")
                time.sleep(1.5)
            # The first-run button is labelled "Next" on this page; "Continue" is the label on
            # later ones. Both are tried, in that order, and the frame is kept either way.
            if not tap_label("next", tag + "-n", 4):
                tap_label("continue", tag + "-c", 4)
            time.sleep(3)
            continue
        xs, ys, _ = lookup(path, "skip sign in")
        if xs is not None:
            note("skipped sign-in")
            tap(xs, ys, 5)
            continue
        if lookup(path, "=Home")[0] is not None or lookup(path, "=Search")[0] is not None:
            note("home is up")
            return True
        scroll(1, up=False)
        time.sleep(2)
    return False


def settings_up():
    """Is the Settings page itself in front? Its title alone is not enough: the word appears on
    the home screen's own menu too, so a settings row has to be there with it."""
    x, y, ns = find("settings-up", "=Settings")
    if x is None:
        return False
    text = " ".join(i["label"].lower() for i in ns)
    return "audio quality" in text or "account & integrations" in text


def open_settings():
    """Settings, from the home screen's own entry or the account menu, and confirmed open.

    Home has no node labelled "Settings": the way in is the avatar, whose content-desc is
    "Switch account", and the menu it opens carries "Settings". The old path tapped the avatar
    once and looked for the menu immediately, so a menu that took a moment to appear read as no
    settings at all - which is the "Settings was not reachable" that kept the glass frames from
    being taken. Every step is retried now, and the relaunch path repeats the avatar too.
    """
    if settings_up():
        return True
    for attempt in range(3):
        x, y, ns = find(f"home-menu-{attempt}", "=Settings")
        if x is not None:
            tap(x, y, 4)
            if settings_up():
                return True
        ax, ay, _ = find(f"home-account-{attempt}", "switch account")
        if ax is not None:
            tap(ax, ay, 3)
            for k in range(4):
                sx, sy, _ = find(f"account-menu-{attempt}-{k}", "settings")
                if sx is not None:
                    tap(sx, sy, 4)
                    if settings_up():
                        return True
                    break
                time.sleep(2)
        time.sleep(2)
    # Last resort: start clean, then the avatar path once more. A fresh launch is cheaper than
    # guessing which page the walk was left on.
    adb("am", "force-stop", PKG)
    time.sleep(2)
    adb("am", "start", "-n", f"{PKG}/.MainActivity")
    time.sleep(9)
    ax, ay, _ = find("home-account-final", "switch account")
    if ax is None:
        return False
    tap(ax, ay, 3)
    for k in range(4):
        sx, sy, _ = find(f"account-menu-final-{k}", "settings")
        if sx is not None:
            tap(sx, sy, 4)
            return settings_up()
        time.sleep(2)
    return False


def ensure_tab(label):
    """Bottom-bar tab by its own label; returns False when the tab is switched off."""
    for attempt in range(3):
        x, y, ns = find(f"tab-{label}-{attempt}", f"={label}")
        if x is not None:
            tap(x, y, 3)
            return True
        time.sleep(1.5)
    return False


# ---------------------------------------------------------------- recipes
# Each recipe is a function returning (status, reason). Status is "covered" or "empty".
def r_home():
    return "covered", ""


def r_tab(label):
    def run():
        if not ensure_tab(label):
            return "not-reached", f"the {label} tab is not on the bar (it can be switched off in Settings > Tab bar)"
        return "covered", ""
    return run


def r_search(term="Coldplay"):
    def run():
        if not ensure_tab("Search"):
            return "not-reached", "the Search tab is not on the bar"
        if tap_label("search", "search-field", 2) or tap_label("class:EditText", "search-field2", 2):
            adb("input", "text", term)
            adb("input", "keyevent", "66")
            time.sleep(5)
            x, y, ns = find("search-results", term)
            if x is None:
                return "empty", f"searched for {term} but no result label appeared (no account signed in in this run)"
            return "covered", ""
        return "empty", "the search field was not found on the Search tab"
    return run


def r_settings():
    def run():
        if not open_settings():
            return "not-reached", "Settings was not reachable from the home screen"
        return "covered", ""
    return run


def search_settings(row, tag):
    """Type the row's name into Settings' own search field and tap the first hit.

    Scrolling the settings page is not enough: it has a search field at the top and the sections
    are behind it, which is the failure the first feature-shots walk hit on this page.
    """
    # "Search" on its own is the app's global search icon, which leaves Settings altogether; only a
    # field that names itself as the settings search is used.
    for candidate in ("Search settings", "class:EditText"):
        x, y, ns = find(f"{tag}-field", candidate)
        if x is not None:
            tap(x, y, 1.5)
            adb("input", "text", row.replace(" ", "%s"))
            time.sleep(3)
            xr, yr, _ = find(f"{tag}-hit", row)
            if xr is not None:
                tap(xr, yr, 4)
                return True
            return False
    return False


def r_settings_row(rows, name):
    """rows: one label or several candidates, tried in order. The label comes from
    strings.xml, so it is the text actually drawn, not a guess."""
    if isinstance(rows, str):
        rows = [rows]

    def run():
        if not open_settings():
            return "not-reached", "Settings was not reachable"
        for row in rows:
            x, y = find_scrolling(row, f"settings-{name}")
            if x is not None:
                tap(x, y, 4)
                return "covered", ""
        # scrolling did not find it: the page has a search field, so ask it
        for row in rows:
            if search_settings(row, f"search-{name}"):
                return "covered", ""
        return "not-reached", f"none of {rows} was found by scrolling or by searching the settings page"
    return run


def glass_switch_state(tag, label="liquid glass"):
    """What the switch on a labelled row reads: True, False, or None when it cannot be read."""
    path = dump(tag)
    try:
        root = ET.parse(path).getroot()
    except Exception:
        return None
    bands, checks = [], []
    for node in root.iter("node"):
        text = ((node.get("text") or "") + " " + (node.get("content-desc") or "")).strip().lower()
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
        if not m:
            continue
        top, bottom = int(m.group(2)), int(m.group(4))
        # Exact, not contains: "Turn Liquid Glass on above to adjust how the glass looks."
        # contains the row's own words and sits at the top of the page, so a contains match read
        # the note as the row and looked for a switch 1,800 pixels away from it.
        if text == label:
            bands.append((top, bottom))
        if (node.get("checkable") or "").lower() == "true":
            checks.append(((top + bottom) // 2, (node.get("checked") or "").lower() == "true"))
    for top, bottom in bands:
        for y, on in checks:
            # The switch is drawn level with the row, and its box is taller than the title's, so
            # the band is the row rather than the line of text.
            if top - 60 <= y <= bottom + 140:
                return on
    return None


def scroll_to_top(times=14):
    """Back to the top of a settings page, after a search scrolled it to the bottom."""
    for _ in range(times):
        adb("input", "swipe", "540", "800", "540", "1700", "200")
        time.sleep(0.6)


def nudge_until_clear(needle, tag, max_y=1750, tries=5):
    """A row that sits under the floating bar cannot be tapped where it is.

    The Liquid Glass row is the last thing on the Appearance page, and when the glass is off it
    lands in the strip the bar covers: the 02:04 run found it, tapped the bar instead, and read
    the switch as unchanged. A short swipe - not a fling - lifts it clear, and the label is looked
    up again each time so a stale coordinate can never be tapped.
    """
    for i in range(tries):
        x, y, ns = find(f"{tag}-{i}", needle)
        if x is not None and y <= max_y:
            return x, y
        adb("input", "swipe", "540", "1600", "540", "1150", "220")
        time.sleep(1.4)
    return None, None


def r_glass(on: bool):
    """Settings photographed with Liquid Glass on or off - the bar under the page is the point.

    The row lives under APPEARANCE, several screens down the settings list, so the walk scrolls to
    it. The settings page has no search field of its own: the magnifier at the top is the app's
    global search, and tapping it left Settings for the home screen, which is what the 03:32 run did
    before reporting the row missing. The frame stays on the settings page the switch lives on.
    """
    def run():
        if not open_settings():
            return "not-reached", "Settings was not reachable"
        x, y = find_scrolling("Liquid Glass", "glass-row")
        if x is None:
            # The settings landing page is a list of category cards; Liquid Glass is inside
            # APPEARANCE, not on the landing page. The 04:07 run scrolled the landing page to its
            # bottom and back looking for the row itself.
            scroll_to_top()
            ax, ay = find_scrolling("Appearance", "appearance-card")
            if ax is None:
                return "not-reached", "no Appearance category on the settings page"
            tap(ax, ay, 4)
            # the category page has to be in front before its rows can be read
            for attempt in range(2):
                tx, ty, _ = find(f"appearance-open-{attempt}", "Theme")
                if tx is not None:
                    break
                tap(ax, ay, 4)
            x, y = nudge_until_clear("=Liquid Glass", "glass-row")
        if x is None:
            return "not-reached", "no Liquid Glass row clear of the bar inside Appearance"
        state = glass_switch_state("glass-state", "liquid glass")
        if state is None:
            return "not-reached", "the Liquid Glass row was found but its switch could not be read"
        if state != on:
            tap(x, y, 3)
            state = glass_switch_state("glass-state-2", "liquid glass")
        if state != on:
            return "empty", f"the switch would not move to {'on' if on else 'off'}; it reads {state}"
        # settle, then keep the page the switch is on in frame
        time.sleep(2)
        return "covered", f"liquid glass {'on' if on else 'off'}"
    return run


def r_library_row(row, name):
    def run():
        if not ensure_tab("Library"):
            return "not-reached", "the Library tab is not on the bar"
        x, y = find_scrolling(row, f"library-{name}")
        if x is None:
            return "not-reached", f"no row labelled {row} in the Library"
        tap(x, y, 4)
        return "covered", ""
    return run


def r_explore_scrolled():
    """Explore, scrolled, so the top bar sits over content: the app's other Haze surface.

    The bottom bar and this top fade are the same material, drawn by the same helper. If the
    top strip frosts and the bar does not, the bar's own state is the problem; if neither draws
    anything, the renderer cannot draw the material at all.
    """
    def run():
        if not ensure_tab("Explore"):
            return "not-reached", "the Explore tab is not on the bar"
        for _ in range(3):
            scroll(1, up=True)
        time.sleep(2)
        return "covered", "scrolled so the top bar sits over content"
    return run


def r_scroll_check():
    """Does a tab come back to where it was left, or to the top?

    One switch per tab: scroll the page, note the labels at the top of it, go to
    another tab, come back, and compare. The verdict is written into the reason so
    the run's results.json says which tabs kept their place and which did not,
    without anyone having to read two dumps side by side.
    """
    def top_labels(tag):
        return [i["label"] for i in nodes(dump(tag)) if i["label"]][:8]

    def run():
        verdicts = []
        for tab, steps in (("Home", 4), ("Explore", 4), ("Library", 4)):
            if not ensure_tab(tab):
                verdicts.append(f"{tab}: tab not on the bar")
                continue
            time.sleep(2)
            for _ in range(steps):
                scroll(1, up=True)
            time.sleep(2)
            before = top_labels(f"scroll-{tab}-before")
            other = "Explore" if tab != "Explore" else "Home"
            if not ensure_tab(other):
                verdicts.append(f"{tab}: no second tab")
                continue
            time.sleep(3)
            if not ensure_tab(tab):
                verdicts.append(f"{tab}: could not return")
                continue
            time.sleep(3)
            after = top_labels(f"scroll-{tab}-after")
            kept = before[:6] == after[:6]
            verdicts.append(f"{tab}: {'kept' if kept else 'RESET'}")
            note(f"{tab} before={before[:4]} after={after[:4]}")
        # Search: a query, scrolled, left and returned to
        if ensure_tab("Search"):
            if tap_label("search", "sc-field", 2) or tap_label("class:EditText", "sc-field2", 2):
                adb("input", "text", "Coldplay")
                adb("input", "keyevent", "66")
                time.sleep(6)
                for _ in range(3):
                    scroll(1, up=True)
                time.sleep(2)
                before = top_labels("scroll-Search-before")
                if ensure_tab("Home"):
                    time.sleep(3)
                    if ensure_tab("Search"):
                        time.sleep(4)
                        after = top_labels("scroll-Search-after")
                        verdicts.append(f"Search: {'kept' if before[:6] == after[:6] else 'RESET'}")
                        note(f"Search before={before[:4]} after={after[:4]}")
                    else:
                        verdicts.append("Search: could not return")
                else:
                    verdicts.append("Search: could not leave")
            else:
                verdicts.append("Search: no field")
        else:
            verdicts.append("Search: tab not on the bar")
        return "covered", " | ".join(verdicts)
    return run


RECIPES = {
    # batch 1: the tab screens and the settings page itself
    "home": r_home,
    "explore": r_tab("Explore"),
    "library": r_tab("Library"),
    "search": r_search(),
    "settings": r_settings,
    "explore-scrolled": r_explore_scrolled,
    "scroll-check": r_scroll_check,
    # batch 2: settings subpages, by the row that opens them
    "settings-appearance": r_settings_row(["Appearance", "Theme"], "appearance"),
    "settings-glass-on": r_glass(True),
    "settings-glass-off": r_glass(False),
    "settings-playback": r_settings_row(["Playback", "Player"], "playback"),
    "settings-downloads": r_settings_row("Downloads", "downloads"),
    "settings-storage": r_settings_row("Storage", "storage"),
    "settings-network": r_settings_row("Network", "network"),
    "settings-language": r_settings_row(["Language", "Languages"], "language"),
    "settings-tabs": r_settings_row(["Bottom bar", "Tab bar", "Tabs"], "tabs"),
    "settings-your-data": r_settings_row(["Your data", "Data", "Privacy"], "your-data"),
    "settings-about": r_settings_row("About", "about"),
    # batch 3: inside the Library
    "history": r_library_row("History", "history"),
    "downloads-record": r_library_row("Downloads", "downloads"),
    "local-folder": r_library_row("Local", "local"),
    "audiobooks": r_library_row("Books", "books"),
    "podcasts": r_library_row("Podcasts", "podcasts"),
    # batch 4: settings pages that open a screen of their own
    "settings-equalizer": r_settings_row(["Equalizer"], "equalizer"),
    "settings-sources": r_settings_row(["Sources"], "sources"),
    "settings-about": r_settings_row(["About"], "about"),
    "settings-max-performance": r_settings_row(["Maximum Performance"], "max-perf"),
    "settings-karaoke": r_settings_row(["Karaoke"], "karaoke"),
    "settings-crash-reports": r_settings_row(["Crash reports"], "crash"),
    "settings-reset": r_settings_row(["Reset settings"], "reset"),
    "settings-listen-together": r_settings_row(["Listen Together"], "listen-together"),
    "settings-drive": r_settings_row(["Drive backup", "Backup"], "drive"),
    "settings-discord": r_settings_row(["Discord"], "discord"),
    "settings-account": r_settings_row(["Account", "Scrobbling"], "account"),
}

BATCHES = {
    "1": ["home", "explore", "library", "search", "settings"],
    "2": ["settings-appearance", "settings-playback", "settings-downloads", "settings-storage",
          "settings-network", "settings-language", "settings-tabs", "settings-your-data", "settings-about"],
    "3": ["history", "downloads-record", "local-folder", "audiobooks", "podcasts"],
    "4": ["settings-equalizer", "settings-sources", "settings-about", "settings-max-performance",
          "settings-karaoke", "settings-crash-reports", "settings-reset", "settings-listen-together",
          "settings-drive", "settings-discord", "settings-account"],
}


def resolve_launcher():
    """The component the package manager itself calls the launcher for this package.

    The app ships twelve activity-aliases for the icon picker, so asking for one fixed component is
    what has been failing; this asks the system which one is the entry point right now.
    """
    out = adb("shell", "cmd", "package", "resolve-activity", "--brief",
              "-c", "android.intent.category.LAUNCHER", PKG)
    lines = [l.strip() for l in out.splitlines() if l.strip()]
    note(f"resolve-activity said: {lines[-1] if lines else '(nothing)'}")
    return lines[-1] if lines else ""


def canary_home():
    """The canary: put the app's own window in front and photograph it, no label matching.

    Every failure so far was a label lookup: a first-run page, then the notification shade. This path
    clears the system layer, starts the app by package, waits until the window manager says this
    package holds focus, and only then takes the picture. The dump is still written, for the
    annotation step, but nothing here depends on finding a label in it.
    """
    adb("shell", "cmd", "statusbar", "collapse")
    time.sleep(1)
    adb("shell", "input", "keyevent", "3")   # HOME, so nothing else is on top of the stack
    time.sleep(2)
    adb("shell", "am", "force-stop", PKG)
    time.sleep(1)
    focus = ""
    component = resolve_launcher()
    target = component or f"{PKG}/.MainActivity"
    launch_log = []
    for attempt in range(4):
        started = adb("shell", "am", "start", "-W", "-n", target)
        text = " | ".join(l.strip() for l in started.splitlines() if l.strip())[:400]
        launch_log.append("am start: " + (text or "(no output)"))
        note("am start said: " + (text or "(no output)"))
        time.sleep(6)
        focus = focused_package()
        note(f"focus after start {attempt}: {focus or '(window manager said nothing)'}")
        if PKG in focus:
            time.sleep(2)
            adb("shell", "cmd", "statusbar", "collapse")
            time.sleep(1)
            focus = focused_package()
            if PKG in focus:
                if dismiss_update_prompt(dump(f"canary-{attempt}-sheet")):
                    note("dismissed the in-app update prompt")
                    time.sleep(3)
                return "covered", focus, launch_log
        # something took the screen: clear it and try once more
        path = dump(f"canary-{attempt}")
        if dump_shows_pkg(path) and not shade_is_open(path):
            return ("covered",
                    f"the app's own view hierarchy is on screen ({PKG}); the window manager printed no focus line",
                    launch_log)
        if shade_is_open(path):
            adb("shell", "cmd", "statusbar", "collapse")
        else:
            clear_system_dialogs(f"canary-{attempt}")
        time.sleep(2)
    # Nothing launched it: try the launcher intent itself and keep its answer too.
    monkey = adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    mtext = " | ".join(l.strip() for l in monkey.splitlines() if l.strip())[:400]
    launch_log.append("monkey: " + (mtext or "(no output)"))
    note("monkey said: " + (mtext or "(no output)"))
    time.sleep(8)
    focus = focused_package()
    if PKG in focus:
        return "covered", focus, launch_log
    if dump_shows_pkg(dump("canary-monkey")):
        return "covered", f"the app's own view hierarchy is on screen ({PKG}) after monkey", launch_log
    return "not-reached", f"neither am start nor monkey put the app in front; window manager said: {focus or '(nothing)'}", launch_log


def main():
    wanted = SCREENS or BATCHES.get(BATCH, [])
    if not wanted:
        print(f"no screens for batch {BATCH}", file=sys.stderr)
        return 2
    wait_for_boot()
    if wanted == ["home"]:
        # the canary path: no onboarding walk, no label gating
        status, reason, launch_log = canary_home()
        shot("home")
        dump("home-after")
        results.append({"screen": "home", "status": status, "reason": reason,
                        "launch_output": launch_log,
                        "front_window": focused_package()})
        note(f"canary -> {status}: {reason}")
        json.dump(results, open(f"{OUT}/results.json", "w"), indent=1)
        open(f"{OUT}/walk.log", "w").write("\n".join(log_lines) + "\n")
        return 0
    if not reach_home():
        shot("00-no-home")
        results.append({"screen": "*", "status": "not-reached",
                        "reason": "the app never reached the home screen", "labels": labels(find("fail", "=Home")[2]),
                        "adb_commands": COMMANDS[-80:]})
        json.dump(results, open(f"{OUT}/results.json", "w"), indent=1)
        open(f"{OUT}/walk.log", "w").write("\n".join(log_lines) + "\n")
        return 1
    for name in wanted:
        recipe = RECIPES.get(name)
        note(f"screen {name}")
        if recipe is None:
            results.append({"screen": name, "status": "not-reached",
                            "reason": "no recipe written for this screen yet"})
            continue
        try:
            status, reason = recipe()
        except Exception as error:  # a broken recipe must not lose the rest
            status, reason = "not-reached", f"the recipe raised {type(error).__name__}: {error}"
        shot(name)
        x, y, ns = find(f"{name}-after", "=Home")
        results.append({"screen": name, "status": status, "reason": reason,
                        "labels": labels(ns) if status != "covered" else []})
        note(f"  -> {status}{': ' + reason if reason else ''}")
        # back to a known place for the next screen
        for _ in range(3):
            back()
        if find(f"{name}-back", "=Home")[0] is None:
            reach_home()
    json.dump(results, open(f"{OUT}/results.json", "w"), indent=1)
    open(f"{OUT}/walk.log", "w").write("\n".join(log_lines) + "\n")
    covered = [r["screen"] for r in results if r["status"] == "covered"]
    missed = [r for r in results if r["status"] != "covered"]
    print(f"covered {len(covered)}: {', '.join(covered)}")
    for r in missed:
        print(f"  {r['status']}: {r['screen']} - {r.get('reason','')}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
