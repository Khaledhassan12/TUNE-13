# The bundled typefaces

Settings → Appearance → Font offers six entries. Two of them are the SF Pro
Display cuts the app has always carried (`DEFAULT`, `LEGACY`). `SYSTEM` sets the
app in the phone's own typeface, so a font picked in the phone's font store
reaches the app. The other three ship inside the app, for phones with no font
store to pick from:

| Setting | Family | Files |
| --- | --- | --- |
| Readex Pro | Readex Pro | `readex_pro_regular/medium/semibold/bold.ttf` |
| Cairo | Cairo | `cairo_regular/medium/semibold/bold.ttf` |
| Alexandria | Alexandria | `alexandria_regular/medium/semibold/bold.ttf` |

All three are under the SIL Open Font License 1.1. The copyright lines and the
licence text are in `app/src/main/assets/THIRD_PARTY_NOTICES.txt`, which the app
shows under Settings → Third-party licences. All three are redistributed without
renaming, and none of them declares a Reserved Font Name that this app would
have to drop.

## Where they come from

The upstream files are the variable fonts in the Google Fonts repository:

```
https://raw.githubusercontent.com/google/fonts/main/ofl/readexpro/ReadexPro%5BHEXP%2Cwght%5D.ttf
https://raw.githubusercontent.com/google/fonts/main/ofl/cairo/Cairo%5Bslnt%2Cwght%5D.ttf
https://raw.githubusercontent.com/google/fonts/main/ofl/alexandria/Alexandria%5Bwght%5D.ttf
```

Each one is pinned to a static instance per weight (400, 500, 600, 700) with
fontTools, because the app names each cut as a resource rather than asking
Compose to interpolate a variable font:

```python
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools.ttLib import TTFont

for wght in (400, 500, 600, 700):
    f = TTFont("ReadexPro[HEXP,wght].ttf")
    inst = instantiateVariableFont(f, {"wght": wght, "HEXP": 100}, updateFontNames=False)
    inst["OS/2"].usWeightClass = wght
    inst.save("readex_pro_%s.ttf" % {400: "regular", 500: "medium", 600: "semibold", 700: "bold"}[wght])
```

Cairo also pins `slnt` to 0. The four cuts are about 1.7 MB on disk, about
0.8 MB in the APK once packed.

## What they cover

Measured against every string the app ships in English, Arabic, German, Spanish,
French, Italian, Portuguese, Polish, Swedish, Turkish, Vietnamese and Indonesian:

- **Readex Pro** and **Alexandria** have a glyph for every character in all of
  those, including Vietnamese.
- **Cairo** is missing the Vietnamese diacritics (ế, ộ, ữ and the rest). Those
  characters are drawn from the system font, so Vietnamese reads mixed while
  Cairo is selected.
- None of the three draws Hebrew, Hindi, Russian, Thai, Chinese, Japanese or
  Korean. Android falls back per glyph for those, so those languages stay
  readable and simply do not change appearance with this setting.
- The `→` in a couple of strings comes from the system font in Readex Pro and
  Cairo.

## How they are set

`Tune13Theme` in `app/src/main/java/khaled/hassan/tune13/ui/theme/Theme.kt`:

- **No tracking.** The letter spacing in the SF Pro scale was measured off Apple
  Music's screens and is negative where SF Pro wants closing up; on an Arabic
  face it pulls the joins between letters apart. Every family other than SF Pro
  is set at `0.sp`, Latin included.
- **A fixed line height.** Each style carries `1.1934 × fontSize`, which is SF
  Pro's own ratio (1950 + 494 over 2048). Without it an Arabic face, whose
  ascent and descent are taller, would make every row it is set in grow the
  moment somebody picked it.
- **Weights as they come.** The one-cut-lighter shift the app applies to SF Pro
  was measured against Apple Music and belongs to SF Pro alone. `W800` is drawn
  by the bold cut, since none of the three ships a heavier one.

## Adding a fourth

1. Check the licence allows bundling and that the family draws Arabic (a
   Latin-only face would fall back for every Arabic string).
2. Add the four cuts to `app/src/main/res/font/`, lowercase with underscores.
3. Declare the `FontFamily` beside `ReadexPro` in `Theme.kt` and add the entry to
   `AppFont` in `AppSettings.kt`, after the existing ones so nothing already
   selected moves.
4. Add the label and subtitle to `values/strings.xml` and
   `values-b+ar+EG/strings.xml`, and a branch to `AppFont.localizedLabel()` and
   `AppFont.description()` in `SettingsSheet.kt`.
5. Add the copyright line and licence text to `THIRD_PARTY_NOTICES.txt`.
