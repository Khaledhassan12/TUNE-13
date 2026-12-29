#!/usr/bin/env python3
"""Checks the theme and design-system findings on TUNE-13.

Run from the repository root:  python3 tools/design_system_check.py

Each finding gets one check, and each check is written so that it fails on the
code as it was before the fix and passes after it. The checks are static - they
read the sources - so they run without an Android SDK; the build itself is the
CI run on the pull request.
"""

import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent

THEME_DIR = "app/src/main/java/khaled/hassan/tune13/ui/theme"
BOOKS_LAYOUT = "app/src/main/java/khaled/hassan/tune13/ui/components/books/BooksLayout.kt"
BOOKS_UI = "app/src/main/java/khaled/hassan/tune13/ui/components/books/BooksUi.kt"
COMMON = "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/components/Common.kt"
SEARCH = "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/SearchScreen.kt"
HOME = "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/HomeScreen.kt"
LIBRARY = "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/LibraryScreen.kt"
MIXES = "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/MixesScreen.kt"
HISTORY = "app/src/main/java/khaled/hassan/tune13/ui/screens/HistoryScreen.kt"
AUDIOBOOKS = "app/src/main/java/khaled/hassan/tune13/ui/screens/AudiobooksScreen.kt"
FEEDS = "app/src/main/java/khaled/hassan/tune13/ui/screens/FeedsScreens.kt"

failures = []


def read(rel):
    return (ROOT / rel).read_text()


def check(name, ok, detail=""):
    print(("PASS  " if ok else "FAIL  ") + name + (("  - " + detail) if detail and not ok else ""))
    if not ok:
        failures.append(name)


def kotlin_files():
    for pattern in ("app/src/**/*.kt", "sharedUi/src/**/*.kt", "shared/src/**/*.kt",
                    "tv/src/**/*.kt", "wearos/src/**/*.kt"):
        for path in ROOT.glob(pattern):
            if "/build/" not in str(path):
                yield path


# 1. Every colour role the app reads is one the theme sets, in both schemes.
used = set()
for path in kotlin_files():
    used |= set(re.findall(r"colorScheme[.]([A-Za-z]+)", path.read_text()))

# The schemes are built somewhere in the theme package, not necessarily in
# Theme.kt: they were moved out of it into Palette.kt, and this check kept
# reading the one file and died with a traceback when they left. It now follows
# the builder wherever it is, and says so when it cannot find it.
#
# A parse that finds almost nothing is also a failure. A renamed builder or a
# scheme written another way would otherwise leave the check comparing the app
# against an empty set of roles and passing, which is the same as not checking.
MIN_SCHEME_ROLES = 20


def scheme_roles(scheme):
    """The roles a scheme sets, and the file that sets them."""
    for path in sorted((ROOT / THEME_DIR).glob("*.kt")):
        text = path.read_text()
        if scheme not in text:
            continue
        start = text.index(scheme)
        block = text[start:text.index("\n)", start)]
        return set(re.findall(r"^\s{4}([a-zA-Z]+) = ", block, re.M)), path.name
    return None, None


def role_coverage():
    dark_roles, dark_in = scheme_roles("darkColorScheme(")
    light_roles, light_in = scheme_roles("lightColorScheme(")
    if dark_roles is None or light_roles is None:
        return False, ("no darkColorScheme( or lightColorScheme( under " + THEME_DIR +
                       " - the palette is built somewhere this check cannot see")
    if min(len(dark_roles), len(light_roles)) < MIN_SCHEME_ROLES:
        return False, (f"parsed {len(dark_roles)} roles from {dark_in} and {len(light_roles)} from "
                       f"{light_in}, under the {MIN_SCHEME_ROLES} a full scheme sets - the parser "
                       "no longer matches the code")
    missing = sorted(role for role in used if role not in dark_roles or role not in light_roles)
    return not missing, "not defined: " + ", ".join(missing)


covered, detail = role_coverage()
check("1. every colorScheme role used in the app is defined in both themes", covered, detail)


# 2. The books ladder is the app's tokens, and has no dead rungs left.
layout = read(BOOKS_LAYOUT)
token_map = {
    "PageGutter": "PAGE_GUTTER",
    "Space3": "LIBRARY_GRID_SPACING",
    "ContinueCardWidth": "SHELF_CARD_WIDTH",
}
bad = [f"{name} is not {token}" for name, token in token_map.items()
       if not re.search(rf"val {name} = {token}\b", layout)]
check("2a. the books page inset, card gap and card width are the app's tokens", not bad, "; ".join(bad))
check("2b. a book's row cover is the app row artwork (52dp)",
      re.search(r"val RowArtwork = 52[.]dp", layout) is not None)
declared = set(re.findall(r"^\s{4}val ([A-Za-z0-9]+) = ", layout, re.M))
unused = []
for name in declared:
    callers = [p for p in kotlin_files()
               if p.name != "BooksLayout.kt" and f"BooksLayout.{name}" in p.read_text()]
    if not callers:
        unused.append(name)
check("2c. no book measurement is declared and never used", not unused, ", ".join(sorted(unused)))


# 3. The books frame carries the app's head fade, and every books page hands it its list.
ui = read(BOOKS_UI)
check("3a. BooksPageScaffold takes the page's scroll state", "scrollState: LazyListState?" in ui)
check("3b. the frame draws the app's own fade (BottomFadeScrim) at its head", "BottomFadeScrim(" in ui)
pages = read(AUDIOBOOKS) + read(FEEDS)
scaffolds = len(re.findall(r"BooksPageScaffold[(]", pages))
with_state = len(re.findall(r"scrollState = listState", pages))
check("3c. every books page passes its list to the frame", scaffolds == with_state and scaffolds >= 5,
      f"{with_state} of {scaffolds} call sites")


# 4. The scroll edge shade is on the page lists, in the page's own colour.
expected = {HOME: 1, LIBRARY: 1, SEARCH: 1, HISTORY: 1, AUDIOBOOKS: 3, FEEDS: 2}
short = []
for rel, want in expected.items():
    got = len(re.findall(r"scrollEdges\(listState, colour = MaterialTheme[.]colorScheme[.]background\)",
                         read(rel)))
    if got < want:
        short.append(f"{rel}: {got} of {want}")
check("4. every page list carries the scroll edge shade in the page colour", not short, "; ".join(short))


# 5. The keyboard cannot cover the books and podcast results.
missing_ime = []
for rel in (AUDIOBOOKS, FEEDS):
    body = read(rel)
    if "WindowInsets.ime.asPaddingValues()" not in body or "imeBottom" not in body:
        missing_ime.append(rel)
check("5. the two lists with the field inside them pad for the keyboard", not missing_ime,
      ", ".join(missing_ime))


# 6. Search results are the app's shelves, not a flat run of rows.
search = read(SEARCH)
check("6a. search builds its sections from ShelfRow", "ShelfRow(" in search)
check("6b. and draws them with the app's ShelfCard", "ShelfCard(" in search)
check("6c. under the app's own section heading", "SectionHeader(title = stringResource(title))" in search)
check("6d. with a card shelf and a row list as separate kinds",
      "SearchSectionKind.CARDS" in search and "SearchSectionKind.ROWS" in search)


# 7. The thirteen-card ceiling exists, and the card rows use it.
common = read(COMMON)
check("7a. SHELF_MAX_CARDS is thirteen", re.search(r"const val SHELF_MAX_CARDS = 13\b", common) is not None)
capped = {
    "books continue shelf": (AUDIOBOOKS, "RECENT_BOOKS = SHELF_MAX_CARDS"),
    "books chart shelves": (AUDIOBOOKS, "minOf(shows.size, SHELF_MAX_CARDS)"),
    "books feeds shelf": (AUDIOBOOKS, "feeds.take(SHELF_MAX_CARDS)"),
    "search card shelves": (SEARCH, "take(SHELF_MAX_CARDS)"),
    "home card shelves": (HOME, "shelf.items.take(SHELF_MAX_CARDS)"),
    "mixes card shelves": (MIXES, "items.take(SHELF_MAX_CARDS)"),
}
short = [name for name, (rel, marker) in capped.items() if marker not in read(rel)]
check("7b. every card row stops at thirteen", not short, ", ".join(short))

print()
if failures:
    print(f"{len(failures)} check(s) failed")
    sys.exit(1)
print("all checks passed")
