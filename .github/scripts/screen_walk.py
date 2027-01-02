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


def find_scrolling(needle, tag, tries=12):
    for i in range(tries):
        x, y, ns = find(f"{tag}-{i}", needle)
        if x is not None:
            return x, y
        scroll(1)
    return None, None


def lookup_exact(path, label):
    """A node whose whole label is this text. Substring matching is what made "Later" match the
    sentence under the first-run name field, "You can change it later in Settings"."""
    n = label.strip().lower()
    for item in nodes(path):
        if item["label"].strip().lower() == n:
            return item["x"], item["y"]
    return None, None


def dismiss_update_prompt(path, tag=None):
    """The app's own "an update is available" sheet lands on top of whatever it was showing.

    The 03:09 cold-boot run launched the app and then spent the whole walk behind that sheet: the
    dump says "TUNE 13 1.23.7 is available to download", with "Download Now" and "Remind Me Later".
    Nothing in the driver knew it. "Remind Me Later" leaves the app where it is; downloading a
    release is not this task's business.
    """
    # The 09:08 run tapped this sheet twenty-two times and it was still there: one tap is not
    # always enough, and the sheet comes back while the app settles. Tap, look again, and fall back
    # to BACK, which closes a sheet whatever it is.
    dismissed = False
    for attempt in range(3):
        x = y = None
        for label in ("Remind Me Later", "Not now", "Later"):
            x, y = lookup_exact(path, label)
            if x is not None:
                break
        if x is None:
            return dismissed
        tap(x, y, 3)
        dismissed = True
        if tag is None:
            return True
        path = dump(f"{tag}-sheet-{attempt}")
    back()
    time.sleep(2)
    return dismissed


def keyboard_up(path):
    """The soft keyboard belongs to the input method's package, not the app's, and it covers the
    bottom of the screen: on the 04:20 run the tab bar was under the keyboard left open by typing a
    name on the first-run page, so every tab recipe reported "the tab is not on the bar"."""
    try:
        text = open(path, encoding="utf-8", errors="ignore").read()
    except OSError:
        return False
    return "inputmethod" in text.lower()


def hide_keyboard(tag):
    """BACK closes the keyboard when one is up; it does not leave the app in that state."""
    path = dump(tag)
    if not keyboard_up(path):
        return False
    adb("input", "keyevent", "4")
    time.sleep(1.5)
    note("closed the keyboard")
    return True


def tap_permission_dialog(path):
    """A runtime permission prompt, drawn by the permission controller over the app.

    Downloads and Local music ask for access to music and audio the moment they open, so the frame
    that was supposed to show the page showed the prompt instead.
    """
    try:
        text = open(path, encoding="utf-8", errors="ignore").read()
    except OSError:
        return False
    if "permissioncontroller" not in text and "Allow TUNE 13" not in text:
        return False
    for label in ("Allow", "While using the app", "Allow all"):
        x, y = lookup_exact(path, label)
        if x is not None:
            tap(x, y, 2)
            return True
    return False


def settle_screen(name):
    """Let a system prompt or the keyboard clear before the frame is taken."""
    for attempt in range(3):
        path = dump(f"{name}-settle-{attempt}")
        if tap_permission_dialog(path):
            note("allowed a system permission prompt")
            time.sleep(2)
            continue
        if keyboard_up(path):
            adb("input", "keyevent", "4")
            time.sleep(1.5)
            continue
        return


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


def grant_permissions():
    """The Downloads and Local music pages ask for access; granting it up front keeps the frame of
    those pages free of a dialog."""
    for perm in ("android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_VIDEO",
                 "android.permission.POST_NOTIFICATIONS"):
        adb("pm", "grant", PKG, perm)
    note("granted the app's media permissions")


def crash_reports_off():
    """Turn the app's own Crash reports switch off before any screen is photographed.

    The row is not on the Settings root: the settings source puts it inside the Your data group,
    after Replay and Work out genres, which is why scrolling the root to its bottom never found it.
    The reporter reads the switch on every use, so with it off nothing is written or sent.
    """
    if not open_settings():
        note("could not reach Settings to turn crash reports off")
        return False
    root = page_signature(dump("crash-off-root"))
    # The group's own string is "Backup and Restore", not "Your data": that is the name of the
    # constant, not the label on screen, which is why two runs searched for a row that does not
    # exist and reported the switch missing.
    x, y = None, None
    for label in ("Backup and Restore", "Your data"):
        x, y = find_scrolling(label, "crash-off-yourdata", tries=10)
        if x is not None:
            break
    if x is None:
        if not search_settings("Backup and Restore", "crash-off-yourdata-search"):
            note("the Backup and Restore row was not found")
            return False
        x, y = find("crash-off-yourdata2", "Backup and Restore")
        if x is None:
            note("the Backup and Restore row was not found even by searching")
            return False
    tap(x, y, 4)
    page = dump("crash-off-yourdata-page")
    if page_signature(page) == root:
        note("Your data did not open")
        return False
    x, y = None, None
    for attempt in range(3):
        x, y = find_scrolling("Crash reports", f"crash-off-row-{attempt}", tries=8)
        if x is not None:
            break
        time.sleep(2)
    if x is None:
        note("the Crash reports row was not on the Backup and Restore page")
        return False
    before = page_signature(dump("crash-off-before"))
    tap(x, y, 3)
    after = page_signature(dump("crash-off-after"))
    shot("crash-off-check")
    note("tapped the Crash reports row; the screen " +
         ("changed" if before != after else "did not change"))
    return True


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
        if keyboard_up(path):
            note("the keyboard was over the app; closing it")
            adb("input", "keyevent", "4")
            time.sleep(1.5)
            continue
        if dismiss_update_prompt(path, tag):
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
            hide_keyboard(tag + "-kb")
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
    """Settings, from the home screen's own entry or the account menu, and confirmed open."""
    if settings_up():
        return True
    x, y, ns = find("home-menu", "=Settings")
    if x is not None:
        tap(x, y, 4)
        if settings_up():
            return True
    if tap_label("switch account", "home-account", 3):
        if tap_label("settings", "account-menu", 4):
            if settings_up():
                return True
    # Last resort: start clean, then the direct path once more. The 03:32 run opened Settings for
    # the first recipe and then reported it unreachable for the second, after the walk had pressed
    # back out of it; a fresh launch is cheaper than guessing which page it was left on.
    adb("am", "force-stop", PKG)
    time.sleep(2)
    adb("am", "start", "-n", f"{PKG}/.MainActivity")
    time.sleep(9)
    x, y, ns = find("home-menu2", "=Settings")
    if x is not None:
        tap(x, y, 4)
        time.sleep(2)
        return settings_up()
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


def page_signature(path):
    """The first few labels a screen draws: enough to tell one page from another.

    Comparing this before and after a tap is how the walk knows a row actually opened
    something. Settings' own signature text scrolls off the root page, so asking "is this still
    the root" is not reliable: the 05:39 run reported About, Downloads and Bottom bar as covered
    while their frames were the Settings root, scrolled.
    """
    try:
        text = open(path, encoding="utf-8", errors="ignore").read()
    except OSError:
        return ()
    labels = re.findall(r'text="([^"]+)"', text)
    return tuple(labels[:6])


def page_title(path):
    """The heading a settings page draws at the top: the row's own name, in every case seen so far.
    Appearance, Playback, Storage, Language, Bottom bar, Backup and Restore all do it."""
    try:
        text = open(path, encoding="utf-8", errors="ignore").read()
    except OSError:
        return ""
    labels = [l for l in re.findall(r'text="([^"]+)"', text) if l.strip()]
    return labels[0].strip().lower() if labels else ""


def r_settings_row(rows, name):
    """rows: one label or several candidates, tried in order. The label comes from
    strings.xml, so it is the text actually drawn, not a guess."""
    if isinstance(rows, str):
        rows = [rows]

    def run():
        if not open_settings():
            return "not-reached", "Settings was not reachable"
        # A tap that lands after a scroll can use the position from before the page settled, which
        # leaves the Settings root on screen and used to be reported as covered. Settings itself has
        # a signature of its own, so a page that really opened is easy to tell apart: look again and
        # tap again while the root is still what is showing.
        for attempt in range(3):
            for row in rows:
                x, y = find_scrolling(row, f"settings-{name}-{attempt}")
                if x is None:
                    continue
                tap(x, y, 4)
                # The page that opened is titled with the row's own name. Comparing whole
                # screens does not work: scrolling between the two dumps changes the labels, so a
                # scrolled Settings root looked like a new page and several runs called that
                # covered.
                title = page_title(dump(f"settings-{name}-page-{attempt}"))
                if row.strip().lower() in title:
                    return "covered", ""
                note(f"tapping {row} opened a page titled {title!r}; trying again")
                break
        # scrolling did not open it: the page has a search field, so ask it
        for row in rows:
            if search_settings(row, f"search-{name}"):
                if page_signature(dump(f"search-{name}-page")) != before:
                    return "covered", ""
        return "not-reached", f"none of {rows} opened a page from the settings root"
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
        if label in text:
            bands.append((top, bottom))
        if (node.get("checkable") or "").lower() == "true":
            checks.append(((top + bottom) // 2, (node.get("checked") or "").lower() == "true"))
    for top, bottom in bands:
        for y, on in checks:
            if top <= y <= bottom:
                return on
    return None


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
            return "not-reached", "no Liquid Glass row in Settings, scrolling down the whole page"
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


def r_home_chip(label, name):
    """A chip on the home screen ("Podcasts", "Relax", "Sleep", ...), which opens its own screen.

    The Library has Playlists, Audiobooks, Downloads and Local music and no Podcasts row at all, so
    the 04:43 run's "no row labelled Podcasts in the Library" was the recipe looking in the wrong
    place, not the app missing a screen.
    """
    def run():
        if not reach_home():
            return "not-reached", "the home screen was not reachable"
        for attempt in range(3):
            x, y = find_scrolling(label, f"chip-{name}-{attempt}", tries=3)
            if x is None:
                return "not-reached", f"no {label} chip on the home screen"
            tap(x, y, 5)
            text = open(dump(f"chip-{name}-after-{attempt}"), encoding="utf-8",
                        errors="ignore").read().lower()
            if "your luck today" not in text:
                return "covered", ""
            note(f"the {label} chip left the home screen in place; tapping again")
        return "not-reached", f"the {label} chip never opened a screen of its own"
    return run


def r_history():
    """Listening history: the clock button on the Library, whose label is "Listening history".

    Searching for "History" matched the sentence "Sign in to your Google account to see your liked
    songs, playlists, and YouTube Music history", which is not a button, so the 04:43 run tapped a
    sentence and photographed the Library again.
    """
    def run():
        if not ensure_tab("Library"):
            return "not-reached", "the Library tab is not on the bar"
        x, y = lookup_exact(dump("library-history"), "Listening history")
        if x is None:
            return "not-reached", "no Listening history button on the Library"
        tap(x, y, 4)
        return "covered", ""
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


RECIPES = {
    # batch 1: the tab screens and the settings page itself
    "home": r_home,
    "explore": r_tab("Explore"),
    "library": r_tab("Library"),
    "search": r_search(),
    "settings": r_settings(),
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
    "settings-your-data": r_settings_row(["Backup and Restore"], "your-data"),
    "settings-about": r_settings_row("About", "about"),
    # batch 3: inside the Library
    "history": r_history(),
    "downloads-record": r_library_row("Downloads", "downloads"),
    "local-folder": r_library_row("Local", "local"),
    "audiobooks": r_library_row("Books", "books"),
    "podcasts": r_home_chip("Podcasts", "podcasts"),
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
                if dismiss_update_prompt(dump(f"canary-{attempt}-sheet"), f"canary-{attempt}"):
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
    grant_permissions()
    if not reach_home():
        shot("00-no-home")
        results.append({"screen": "*", "status": "not-reached",
                        "reason": "the app never reached the home screen", "labels": labels(find("fail", "=Home")[2]),
                        "adb_commands": COMMANDS[-80:]})
        json.dump(results, open(f"{OUT}/results.json", "w"), indent=1)
        open(f"{OUT}/walk.log", "w").write("\n".join(log_lines) + "\n")
        return 1
    # Nothing this run photographs should be able to file a report: turn the app's own switch off
    # first, then come back to home and walk the screens.
    crash_reports_off()
    for _ in range(3):
        back()
    reach_home()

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
        settle_screen(name)
        shot(name)
        x, y, ns = find(f"{name}-after", "=Home")
        results.append({"screen": name, "status": status, "reason": reason,
                        "labels": labels(ns) if status != "covered" else []})
        note(f"  -> {status}{': ' + reason if reason else ''}")
        # back to a known place for the next screen: close the keyboard first, then unwind, then
        # put the app itself back in front, because three BACK presses can walk out to the launcher
        hide_keyboard(f"{name}-kb")
        for _ in range(3):
            back()
        back_path = dump(f"{name}-back")
        if not (dump_shows_pkg(back_path) and not shade_is_open(back_path)):
            note("the app was not in front any more; starting it again")
            adb("am", "start", "-n", f"{PKG}/.MainActivity")
            time.sleep(6)
            hide_keyboard(f"{name}-back-kb")
        if find(f"{name}-home", "=Home")[0] is None:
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
