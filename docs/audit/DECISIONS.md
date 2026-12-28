# Decisions during the audit (2026-12-28)

## An audit-only workflow, so the baseline can be measured

**Decision:** add `.github/workflows/audit-baseline.yml`, `workflow_dispatch` only.

**Reason:** the repo has no lint job and no release-build job outside the publish
workflow, so two of the four baseline measurements could not be taken at all,
and Check prints no per-test counts because it runs Gradle without `--info` and
uploads no JUnit XML. The new workflow measures exactly those three things:
`:app:lintDevDebug`, `:app:assembleProdRelease` (unsigned - no keystore is
restored there), and the unit tests with their JUnit XML uploaded so executed
pass and fail counts are real numbers rather than declared test counts. It
publishes nothing, tags nothing, never runs on main, and changes neither
`check.yml` nor `debug-apk.yml`.

## The YouTube download path and PoToken minting stay

**Decision:** keep both. State them in the final report as a known risk, not as a bug.

**Reason:** the app is distributed only through GitHub and has no Play listing,
so the policy the finding cites does not govern how this app reaches people;
Khaled already accepts this class of risk knowingly; and removing either would
remove the feature the app is built around.

## The audit workflow lands on main, because otherwise it cannot run at all

**Decision:** land `.github/workflows/audit-baseline.yml` alone on main as a
one-file commit (3cb5a4a6a), then dispatch it against the audit branch.

**Reason:** GitHub answers 404 for a dispatch of a workflow that exists only on a
non-default branch, and does not list it either, so the file on the audit branch
was inert. It is safe to sit on main because it holds to every condition that
makes it inert there: `workflow_dispatch` only, it publishes nothing, it tags
nothing, it reads no secret `check.yml` does not already read, and it neither
modifies nor weakens `check.yml` or `debug-apk.yml`. Nothing runs it unless
someone dispatches it against a branch.

## F13 is not a bug: the null is rejected before it is dereferenced

**Decision:** nothing to fix. Recorded so the finding is not re-opened.

**Reason:** the `!!` at `BoundedContextPersistence.kt:210` sits behind
`validateState`, which rejects a null `queueEntryId` on the way in. The value
cannot be null at that line, so the assertion is a guard against a state that
never reaches it, not a crash waiting to happen.

## `DownloadStoreTest` asserts false on purpose now

**Decision:** the assertion changed from `assertTrue` to `assertFalse`, and the
change is the finding rather than a fix to the test.

**Reason:** the test asserted that a null connection passes the Wi-Fi-only gate.
That is the bug: an unknown connection was treated as an unmetered one and let a
queue run. The gate now refuses it, so the assertion that documents the correct
behaviour is `assertFalse`.

## PB-01 cannot be met literally, so it is met where it can be

**Decision:** internet traffic is https-only; cleartext stays allowed on the local
network. Written down rather than quietly half-done.

**Reason:** the Android network security config names hosts, not address ranges,
so "forbid cleartext" cannot be expressed for `192.168.x.x` and friends. UPnP,
WebDAV and a self-hosted party server are LAN features by definition and need
plain HTTP. Forbidding cleartext app-wide would break all three; forbidding it
for every named internet host keeps the exposure to the local network.

## PB-05 was already implemented

**Decision:** nothing committed.

**Reason:** the behaviour the finding asks for is already in the tree. Committing
a no-op change to satisfy a scanner would make the log less honest, not more.

## Area 7 (the two main-thread blocks) is deliberately not attempted

**Decision:** leave both where they are and say why in the report.

**Reason:** moving `DriveBackup.init` off the main thread is what shipped the
1.18.12 black screen. It registers a lifecycle observer, and that registration
has to happen on the main thread. The same is true of `PlaylistSync.init`. A
"fix" here would trade a measured startup stall for a launch crash.

## The privacy policy is published, and says what the app is

**Decision:** publish it at https://khaledhassan12.github.io/privacy/ and link it
from Settings.

**Reason:** the audit found no privacy policy anywhere, and the Drive backup
OAuth app is stuck in Testing for want of one. The page states plainly that
TUNE 13 is an unofficial third-party client distributed outside Google Play,
because that is what it is and a policy that implied otherwise would be false.

## The lint backlog is a separate branch, and no lint check was silenced

**Decision:** the lint work sits on its own branch cut from main, not in the audit
history, and it changes no lint configuration.

**Reason:** it was cut from main and does not depend on the audit fixes, so mixing
it in would make both harder to review. It closes the errors by fixing them: no
`@Suppress`, no `lint.xml`, no baseline file, and `abortOnError` untouched. The
patch text was checked for all four before it was applied.

## `SourcesTest` "prefers the better of two answers that arrive together" is flaky

**Decision:** recorded as a flaky test with its evidence, not as a defect.

**Reason:** it failed in run 52296490781 on a tree that differs from the passing
run 52298441217 only by the seam added to the forget test, and it touches a
subsystem (source ranking) that no commit in this session changes. The test's own
name is about two answers arriving together, which is an ordering race.

**Confirmation (2026-12-28):** the same tree was re-run as attempt 4 of run
52296490781. `SourcesTest` passed in that attempt - the only failure in it was
`DownloadForgetOffThreadTest`, which is the pre-seam test that the corrected
commit 14 fixes. So the same test on the same code failed once and passed once:
intermittent, not a defect.

## The real locale numbers

**Decision:** the audit reports these numbers and no others.

**Reason:** 19 locales carry the 38 `replay_year_*` strings, present but still in
English, with Arabic and Swedish translated. Separately, a 26-key missing-key gap
per locale predates this work. The figures 14 and 27 that appeared in an earlier
note are wrong and are not repeated.

## The TV About screen keeps its credit

**Decision:** "Kushagra Singh - Original app" stays on the TV About screen.

**Reason:** the GPL and the NOTICE require the attribution. It is not a leftover
trace of the fork; removing it would be the wrong kind of tidy, and would breach
the licence the app is distributed under.

## The runtime workflow sits on main, because a branch copy cannot be dispatched

**Decision:** `audit-runtime.yml` is a one-file commit on main (b57154bed, later
replaced by d832c12ed when the APK staging step was corrected), and the run is
dispatched from `audit/runtime-ci` against whichever branch it should measure.

**Reason:** GitHub answers 404 for a dispatch of a workflow that exists only on a
non-default branch - the same wall `audit-baseline.yml` hit. It is safe to sit on
main for the same reasons: `workflow_dispatch` only, `publish_results` defaults
to false so a stray dispatch writes nothing, `contents: write` is scoped to the
publish job alone, and it modifies none of `check.yml`, `debug-apk.yml` or
`audit-baseline.yml`.

## The contrast guard was pointed at the code, not loosened

**Decision:** `ContrastGuardTest` follows the code the session moved it away from.
Nothing was deleted, no threshold moved, and it still throws when a name is
missing.

**Reason:** it is a pre-existing source-text guard that anchored on `DarkColors`
in `Theme.kt` and on a file-level `TRACK_FILL`. The palette moved to `Palette.kt`
and the constant is no longer where the guard looked, by design. A guard that
cannot find its anchor is not a guard, and one that quietly passes when it finds
nothing is worse than none - so the anchors were corrected to where the code now
is, and the throw on a missing name stayed.
