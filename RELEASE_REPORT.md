# TUNE 13 release report — full audit, 2026-12-28

Verdict: **GO** for 1.18.16, on the audit branch tip `707037540` (branch `audit/full-2026-12-28`,
draft PR #71). Previous release: 1.18.15, versionCode 82.

Everything below is measured. Where something could not be measured it is under
**Not tested**, with the reason, and it is not counted as a pass anywhere in this document.

## What was verified on a runtime

Emulator passes on the dev debug APK built from `707037540`, three API levels, screenshots
and uiautomator trees kept as artifacts of run 52354301895.

- **API 30: launch, onboarding, home.** Cold launch reached the app's own window and its own
  tree; the onboarding pages were walked, the welcome overlay dismissed, and the app settled
  on its real home screen. 34 trees and 25 screenshots, every dump succeeding on the first
  attempt in 3–11 s.
- **API 30: contrast and font scale.** The home and the first navigation page were captured in
  light and dark at normal and large font scale (four passes, `50-*` trees and shots).
- **API 30: rotation, backgrounding, force stop, airplane mode.** Each captured with a tree.
- **API 31: launch and the same screens rendering.** The app rendered and its onboarding
  screens were captured; the harness could not read that emulator reliably (below).
- **API 35: the app renders.** Two real trees with real labels: `Switch account` at
  952,114–1002,164 and at 952,184–1002,234, "What should we call you?", "Millions of songs,
  stream on TUNE 13", "Next". That is the app running and drawing its own semantics on 35.

## Not tested, and why

- **Settings walk, licences screens, Bluetooth codec row — every API.** No control labelled
  exactly "Settings" is reachable from the home screen, so the walk never started
  (`SETTINGS-NOT-REACHABLE.txt`, `BLUETOOTH-NOT-TESTED.txt`). Not tested, not passed.
- **API 35 at depth.** The harness could not read that emulator on demand: the readiness probe
  gave up at 150 s after 25 attempts, the first usable tree arrived at 129 s after 21 attempts,
  and every other dump gave up at 60–65 s after 11–12 attempts. On API 30 in the same run every
  dump succeeded in 3–11 s. The 129-second number is a measurement of the harness, not of the
  app.
- **The navigation pages, against a before picture.** Neither run ever settled on a navigation
  page with a comparable before frame, so the nav pages are new coverage only; they are not
  claimed to be unchanged.
- **The avatar's sheet opening in landscape.** The v6 pass died before that step (a harness bug,
  fixed as v7 and not dispatched), so it was never executed on any API.

## The fixes, each with the evidence it did what it claimed

1. **Commit 33 — the sign-in card is clear of the floating pill in landscape.** In the after
   pixels the card occupies 48–2290 by 750–842 and the floating pill starts at 851, so they no
   longer overlap. *Not* claimed: any change to the portrait card. There is no honest before
   frame for it — the before run's only portrait frames with that card are four onboarding-overlay
   frames, and the rest of its portrait shots are the sign-in sheet.
2. **Commit 34 — the covered page leaves the accessibility tree while the welcome is up.**
   Same screen, before and after: the before tree carries 17 labels, including the page's own
   "Identify the song playing", "Your luck today", "Sign in to YouTube Music", "Sign in with
   Google", the five mood chips, "Top Picks for You" and the prefetched card. The after tree
   carries 5: the welcome's four ("What should we call you?", its explanatory line, "Next") plus
   the top bar. The page's labels are gone; the top bar's "Switch account" and the brand line
   remain because the welcome does not cover the top bar, and neither is clickable while it is
   up. This was the one genuine accessibility defect found, and it is fixed.
3. **Commit 35 — the top-bar horizontal inset is inert on this configuration.** The leading
   title sits at 44,397–411,462 in landscape in both runs and the avatar did not move, so the
   inset had no effect here. That is correct behaviour rather than a failure: the inset applies
   only where a platform reports a horizontal system-bar inset, and on this configuration it is
   zero.

## Two artifacts, so nobody re-opens them

- **The three zero-bounds Top Picks labels are a prefetched card, not an invisible card.** The
  same three labels sit at the same position in the tree at 0,0,0,0 across three runs, with a
  different card drawn at that position on a different API ("Energy" on API 30, "Mood for You" on
  API 31), while every neighbour on the same screen has real bounds. No user-facing defect.
- **The landscape avatar's 0,0,0,0 is a semantics rect clipped at the root, not a missing
  control.** The app lays out and paints against the full 2340 px display — the landscape sign-in
  card spans 48–2290, symmetric margins, centred on 1169 — while the accessibility root stops at
  2072 and clips every rect at it. The avatar's disc is drawn at 2043–2163, clear of the system
  buttons at 2254–2294. The avatar is on screen; the tree is what under-reports it.

## One observation for the next batch

In a short window the sign-in card sits below the fold at rest, and scrolling brings it into
view. Not a defect, and the ordering change is queued for after this release.

## Build and test evidence

- Checks on `707037540`: green.
- Audit Baseline run 52322707115: app 2175 + shared 278 + tv 16 = 2469 tests, 0 failed,
  1 skipped. Lint 347 errors / 1009 warnings / 11 hints, first failure
  `RecognitionSession.kt:242 MissingPermission`. Release build OK, `app-prod-release-unsigned.apk`
  89,505,168 bytes.
- Lint series: 9 commits on `audit/lint` (draft PR #72), all green, no check silenced, no new
  strings.
