# The quality program

Khaled's decision, 31 December 2026: the app gets one release at the end of six
phases, not a series of releases along the way. This file is the live record.
For each phase it says what is done, what is in progress, what remains, and the
measurement behind every claim.

Rewritten on 1 January 2027 against the artifacts, after the independent
verification pass. Where a claim could not be checked against a number, a commit
or a test, this file now says so instead of repeating the report that made it.

The phases, in the order he set them: stability, performance, security,
engineering quality, product superiority, independent verification.

## The release

1.22.0 shipped on 2026-12-31 at 21:33Z. The release job published it from
`2c210b7ddc2bac64103b49651f7241eb768e059f`, and that commit is pinned as the
annotated tag `v1.22.0` (tag object `4632fe77`), so the exact APK survives
`release-latest` moving on to the next version.

| | |
|---|---|
| Release | `release-latest`, id 496483556, updated 2026-12-31T21:33:03Z |
| APK | `TUNE-13-release.apk`, 93,238,515 bytes |
| Version | `version.json` reads 1.22.0; `versionCode` 99 |
| Attached with it | the three ONNX models: beat, stems, vocals |
| CI on that commit | Check success in 8m37s, Repository check and Contributors green |

Main is two commits ahead of what users have. #148 merged the Haze 1.6.10, Coil
3.4.0 and Media3 1.11.2 upgrades at 22:16Z, after the publish. They keep the
same `versionName`, the release job correctly refused to re-publish, and they go
out with the next release and its own notes.

## Where the six phases stand

| Phase | State | What decides it |
|---|---|---|
| 1 Stability | Shipped in 1.22.0 | No runtime result yet: it needs the first real reports |
| 2 Performance | Three of five slices in, two open | Cold start and tab entry have never been measured |
| 3 Security | All five slices shipped | Retiring the old `tune13-crash` Worker |
| 4 Engineering quality | Measured, not delivered | Lint debt and the audit baseline are open PRs |
| 5 Product superiority | A plan of seven ranked gaps | Khaled's decision on what "superior" means |
| 6 Independent verification | Done, 1 January 01:20 | Its own list of what does not hold, below |

---

## Phase 1 - Stability

**Shipped.** The app reports what breaks without asking anybody to take a
screenshot, and the faults the audit found are closed.

### Before and after

Measured between 1.21.7 (main at `018e38c`) and this branch.

| What | Before | After |
|---|---|---|
| Fields on a crash report | 9 | 16: adds kind, device class, memory class, free memory, heap in use, foreground, session age |
| Screen on a report | always `unknown`, because nothing ever called `CrashReporter.screen` | the page on display |
| Breadcrumbs | always empty | playback start, pause, a failed stream, a failed load |
| ANR | not captured | kind `anr`, from Android's own exit record |
| Sudden stop (native crash, kill for memory, fatal signal) | not captured | kind `stop` |
| Jank | not captured | kind `jank`: 120-frame window, a report only when 30% of frames miss twice the budget, sampled off the render path |
| A store failing at startup | logged, then silent | kind `startup`, held until the switch can answer |
| A report the intake refuses | sat at the head of the queue and blocked every report behind it | moved to `crash-reports-rejected`, the queue carries on |
| Retry | the next app start, and no other moment | the next start, plus a WorkManager attempt when there is a network |
| The reporter failing | could reach the default handler and kill the app | every entry point wrapped, with a re-entrancy guard |
| Reading reports | no read route on the live Worker at all (every path answered 404) | `GET /reports` behind a token, `GET /reports?group=cause` grouped |
| Grouping | none: a raw list, newest first | one row per cause with count, versions, device classes, first and last seen, representative stack |
| Counts over time | none | a `causes` table that survives the 30-day report sweep |
| A test gate going red for no commit's fault | Robolectric fetched SDK jars mid-run | jars pinned as dependencies (#112) |

### Evidence

- **The intake is live**: `https://tune13-crash-intake.khaledhassan12.workers.dev`.
  Its own Worker, its own Durable Object, its own read token. `/health` answers
  `{"ok":true}`; `/reports` answers 401 without the token and 200 with it;
  `/crash` answers 405 to a GET, so it takes POST only. The old `tune13-crash`
  route was never deployed over and still answers.
- **The intake's own suite**: 24 of 24 checks against a local dev server,
  including the grouped read.
- **The grouped read, measured**: three reports, two of them the same exception
  from 1.22.0 and 1.21.7 at `MainViewModel.kt:4412` and `:4419`, one low-RAM
  phone and one high-RAM. The grouped read returned two causes; the first had
  count 2, versions `{"1.22.0":1,"1.21.7":1}`, device classes
  `{"low":1,"high":1}`. The raw list still showed all three.
- **The app's unit tests**: 2402 run on the gate, of which the only failure was a
  test of mine asserting on shared state, fixed in `c7ec4f3`.
- **Tests added for this phase**: `CrashReportTest` (allow-list, scrubber),
  `CrashReporterTest` (switch, pruning, discard), `CrashBreadcrumbTest` (the
  wiring), `CrashDeliveryTest` (a refused report does not block the queue, no
  network keeps everything, the switch stops the walk), `ExitReportsTest` (which
  exit reasons are faults and how much of an ANR trace survives), `JankWatchTest`
  (the jank rule), `JankReportTest` (the jank payload), `StartupFailuresTest`
  (the startup buffer). Verification found all eight present on the shipped
  commit, and `CrashFields.all` at 16 entries.

### What the record does not show

Four merge commits on main have no workflow run of their own: `e0cecc3` (crash
intake), `12e1ccc` (party surface), `faf4498` (canvas bridge), `0c95b0d` (addon
credentials). Two more show Check cancelled. Their green evidence is the PR
head, not the main commit. Every merge after the gate split (#119) does have a
run on the main commit, including the release commit, so this is a gap in the
record for the early merges, not an open failure.

The suite counts in this file are the numbers those runs reported. Verification
could not reproduce all of them from the tree, and the intake file has 30
`check()` calls where this file says 24. Treat a count here as the report it
came from rather than as an independently confirmed figure.

### The TV pairing server, found by the on-disk audit (#123)

`tv/.../TvAuthServer.kt` serves a page on the local network that takes a pasted
YouTube session, and the same server drives playback, reads what is playing,
searches with the TV's own signed-in account, and plays any video it is told to.
It had no pairing step at all, so anyone on the same Wi-Fi could do all of it:
plant their own session on the TV, or take over the music.

Fixed by giving it the pairing step the flow was missing. The TV shows six
digits, the QR code carries them, and every route requires them: the code
exchanges for a cookie, a wrong code is refused, and ten wrong ones stop the TV
pairing at all until a person opens the sign-in screen again. The behaviour
lives in `TvAuthServer.kt`; there is no separate `TvPairingSession.kt`, whatever
one earlier report said.

What it costs a user: one line of text on the sign-in screen, and typing six
digits if they open the address by hand instead of scanning. Scanning is
unchanged. #123 made the QR string longer, which broke the code's own
generation on the TV; #130 fixed that and is in 1.22.0.

### One known-false check, so nobody chases it again

Every non-main branch carries a red **"Workers Builds: tune13-party"**, and it
is not the branch's code. Cloudflare's GitHub app creates a non-production
trigger per branch that runs `npx wrangler preview` with `root_directory: "/"`,
so wrangler starts at the repository root, where there is no wrangler config at
all - the two deploy configs live in `deploy/`, and that command never looks
there. The config it does read is the one Cloudflare synthesises for the build
from the worker's own settings, and that one has no `previews` block.

Checked rather than assumed: a clean clone of a branch, `CI=1 npx wrangler
preview` at its root, gets past configuration and fails only on a fake API
token. So a `previews` block in the repository cannot fix it, and #118 (which
added one to both deploy configs) was closed rather than merged.

What would fix it is a Cloudflare-side change - turning off non-production
branch builds, or setting their build command - which is not worth doing. The
check is known-false on non-main branches, and a gate report that lists it says
so. Main's own build deploys and succeeds.

### What remains in this phase

Not code. The first real reports, once 1.22.0 has been out long enough to
report, and the ranked fault list rebuilt from those reports instead of from the
audit.

---

## Phase 2 - Performance

**Four of the six slices are in. The tab-entry fix went in on 1 January and is
built on a real measurement from Khaled's own phone; the after is not taken yet.
Cold start has now been measured and does not pay. Playback start is still an
open PR.**

| Slice | State | Number |
|---|---|---|
| 1 Home's first scroll (#113) | in 1.22.0 | none that measures the scroll: the runner has no feed, so the benchmark's scroll is not a measurement of Home |
| 2 Cold start (#116) | measured, and it does not pay; PR still open | on the A/B, `+1.0%` against a `+/-4.0%` floor, p=0.663: no difference |
| 3 Playback start, tap to first audio frame (#138, taken off #136) | open | taken on the branch, with the harness that takes it |
| 4 Karaoke memory (#147) | in 1.22.0 | before and after on the same harness, below |
| 5 The gate's own speed (#119, #140) | in 1.22.0 | 11m00s to 14m13s before, 8m37s on the release commit |
| 6 Tab entry: a kept tab is a re-attach, not a rebuild (#152, was #115) | in main on 1 January (`879beecc`) | before: measured on Khaled's phone, below. After: not yet, taken on the same phone once it is in a build |

### What is measured, and what the numbers are

**Tab entry, slice 6.** Measured by Khaled on his own phone, on the shipped
1.22.0, before any change:

| | |
|---|---|
| Switches | 78 |
| Median frame | 34.4 ms against a 16.7 ms budget (60 Hz screen) |
| Over budget | 77 of 78 |
| GPU work | 11 ms typical, 21-22 ms at p90 |
| After every tap | the app draws continuously at about 58 fps for three seconds |
| Where the cost sits | the draw side, about 5 to 1 over slow UI-thread frames |

The change keeps the most recent tabs composed instead of rebuilding the page
from nothing on every return, which is where those three seconds of drawing come
from. `TabKeepAliveTest` proves the mechanism by counting composition entries -
the old host shape builds Home twice, the new one builds it once - and that test,
not a benchmark, is what makes the change safe.

**The after is not measured.** It gets taken on the same phone, with the same
procedure, once this is in a build. And a kept tab holds bitmaps the cover cache
may no longer reclaim, so peak memory with the keep-alive in place is a device
check with the next release: the rule is three tabs at a 256 MB memory class and
above, two below it or on any low-RAM device, with the cache's own share not
raised to pay for it.

**Karaoke memory, slice 4.** Two ONNX models are bundled and loaded for beat and
vocal separation. Measured before and after #147 on the same harness:

| | Before | After |
|---|---|---|
| Resident, after a pause | 670.2 MB | 626.6 MB |
| Native PSS, after a pause | 75.7 MB | 31.9 MB |
| Peak during a separation | 847.7 MB | 626.6 MB |
| Reopen after the release | - | about 0.3 s |

The models are now released when playback pauses and when the service is
destroyed, and reloaded on demand. #141 and #144 came from the same work: the
"getting ready" label no longer lies about what is happening, and playback
resumes on open with the last song instead of rebuilding the session.

**The gate's speed, slice 5.** A main push took 11m00s to 14m13s before #119
split the gate. It measured 9m28s on `a526f57` and 8m37s on the release commit,
with the same tests running. #140 added the lint cache and the Maven Central 429
retry, which took the rest of the flakiness out of the same path.

**Everything else.** No number. Not a small one, not an approximate one.

**Cold start, slice 2.** Measured after this file first said it had never been:
the A/B on main against #116, three interleaved rounds a side, 15 launches each.
Round level 4006 ms vs 4048 ms, `+1.0%` against a `+/-4.0%` noise floor; pooled,
Mann-Whitney p=0.663. The PR as it stands does not move cold start. That is an
answer, and the answer is no.

### The rule about numbers, and what the emulator route can carry

A slice is done when three things are true: its change is in, its tests prove the
behaviour, and its measurement is either taken on something that can resolve it
or said plainly to be below the route's noise floor. A number nobody can trust is
worse than no number, because it invites a decision.

The device route (#117) is CI-only instrumentation: a free runner, KVM, an
emulator that boots in about 30 s, and real frame durations from
`FrameTimingMetric` once the printer reads `sampledMetrics`. But two runs of the
identical branch came out **19.5% apart at P50 and 33% at P90**, so it resolves
nothing under roughly 20%. It is a smoke and gross-regression instrument, not a
before/after instrument. On a software GPU it reports about 2 fps, which is a
direction, not a phone.

The instrument that can resolve a change is the interleaved A/B (#139): one
runner, one device, A then B then A then B, with the baseline's own spread
printed as a noise floor next to every delta. Interleaved inside one job, two
runs of identical code sat within **plus or minus 1.1%**. That is the only
comparison this repository can trust. **#139 is on main** (`1695087d`), so a
before/after is one dispatch now, and the tool compares the launch metric as
well as frames. It refuses a verdict below three rounds a side, after it called a
1.3% P90 difference a win between two heads whose app code was identical.

### What every worker hands back

In this order, and a slice is not finished until all four exist:

1. **The measurement before** - the number, on which device class, how it was
   taken, and the command or harness that takes it again.
2. **The change** - what was changed and why that is the cause rather than a
   guess; the file and the line for each.
3. **The proof** - the same measurement after, and the test that fails without
   the change and passes with it.
4. **The safe-push line** - verbatim: `SAFE: <sha> -> origin/<branch>, every file
   verified against the remote tree.`

A slice that cannot show all four is not done, whatever the diff looks like.

---

## Phase 3 - Security

**All five slices are shipped.** The two Workers were reviewed first, because
they are the only part of this product a stranger can reach without installing
anything: every route read in source, then probed live. `tune13-crash-intake`
came out clean. `tune13-party` had two holes, both fixed in #120. The four
in-app slices followed.

| Slice | What was wrong | Where it is |
|---|---|---|
| Party surface (#120) | any URL in an avatar or thumbnail, loaded by every other member's phone; no CSP, no Referrer-Policy on the invite page; the limiter keyed on the client address in the clear | `12e1ccc`, `deploy/party-server-cf/src/artwork-hosts.ts` and its test |
| Canvas bridge (#121) | the bridge handed the page more than it needed | `faf4498`, `SpotifyToken.kt` and its device test |
| Drive backup (#122) | the backup took a scope wider than the backup needs | `3bad0334`, `BackupScopePolicyTest` |
| Add-on credentials (#125) | credentials could be read outside the add-on that owns them | `0c95b0d9` |
| Data at rest (#134) | data written in the clear where it should be sealed | `029f91d3`, `DataAtRestGuardTest`; this rebased #126, which was closed |
| Sign-in cookie jar (#142) | the cookie jar's device behaviour was asserted, not proven | `3a6a6479`, with a device test |
| TV pairing (#123) | no pairing step at all; anyone on the Wi-Fi could plant a session or take the music | `3fb8e6f2`, `TvAuthServer.kt` |

### Before and after, the party surface

| | Before | After |
| --- | --- | --- |
| A member's `avatarUrl` and a track's `thumbnailUrl` | Any string, handed to every other member's phone and loaded as an image | https only, on a host that serves artwork for a catalogue this app plays from; anything else dropped |
| The invite page's headers | No Referrer-Policy, no CSP | `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, CSP allowing the page's own script by hash and nothing else |
| The limiter's row key | The client address, in the clear | Eight bytes of SHA-256, the same shape the crash intake uses |

What the first one cost: anyone with a party code (which is everyone in the
party) could set their avatar to `http://10.0.0.5:8080/x.png` and every other
member's device would fetch it, which tells them each member's public address
and probes their home network from their own phone. A party code is a shared
secret, not a trust boundary.

What the second one cost: the invite page's URL is the party code and its one
outbound link is to github.com, so every invite a person opened sent the code to
GitHub in a Referer header.

### Evidence

- `deploy/party-server-cf/test/party-surface.mjs`: **21/21 pass**, and **14 of
  the same 21 fail** against the tree without the fix. The legitimate artwork and
  avatar URLs are asserted to survive, so a fix that dropped every image would
  not pass.
- `test/rate-window-table.mjs` 26/26, `test:rate-limit` 8/8 + 7/7 + 14/14, two
  clients 42/42, `tsc --noEmit` clean.
- Verification re-read every slice above on the shipped commit rather than on
  the report, and found each one in place. Security is the strongest phase.

### What remains in this phase

- Retirement, not a fix: the old `tune13-crash` Worker stays as it is until
  1.22.0 has been out long enough that older versions stop reporting to it.
- Not a finding, and left alone: the party server's per-address gate fails open
  when its counter object is unreachable. That is Khaled's decision of 30 Dec,
  written out in `deploy/party-server-cf/src/index.ts` with what the window
  costs and how it is observed.

---

## Phase 4 - Engineering quality

**Started, measured, not delivered.** The measure is the gate's own numbers, and
both numbers moved; the code that moves the second one is still in open PRs.

| | Before | Now |
|---|---|---|
| Lint errors against the baseline | 140 | 98 on `lint/debt` (#127), 59 on `lint/compose-resources` (#133) |
| A main push, end to end | 11m00s to 14m13s | 8m37s on the release commit |

The shipped build keeps the 140-error baseline. #127 closes the error debt the
baseline was hiding; #133 reads strings through `LocalResources` instead of the
activity context, which is what the newer lint wants. Both are open drafts, both
green on their own heads, neither merged. That is the honest state: measured,
not delivered.

The audit baseline (#71) is also open: 40 commits, 82 files, last touched on
28 December, and now far enough behind main that it needs a rebase before it can
be judged rather than merged.

### The hole that let a compile error through

Nothing in the gate ever built `:benchmark`. The module is not part of the app
and no job named it, so a compile error there stayed invisible: on #115 a
benchmark used an experimental metric API without its opt-in, this build
compiles warnings as errors, and every check stayed green for hours. The same
hole covered the A/B tooling that any performance claim now depends on.

#149 closed it with `Android · benchmark compiles` (`8211119c`): its own job
beside the tests rather than after them, running `:benchmark:compileBenchmarkKotlin`
and never a benchmark, so nothing measures and nothing flakes. It takes 87
seconds, which is inside the tests job's run, so the gate's wall clock did not
move, and the aggregate Android check now waits on it.

Proven rather than assumed: with the pre-fix file put back, the job went red on
`This Metric API is experimental` while Backend, Party server and Tree check
stayed green. What it still does not prove is that a benchmark works - it
compiles the module, and #115's tab test still cannot find the tab bar.

---

## Phase 5 - Product superiority

**A plan, not a result.** Seven ranked gaps were written down by the
product-superiority pass; nothing on that list has been built, and nothing on it
has been measured on a device. The open question is Khaled's, and it is the one
the phase was built around: what "superior" means against Melo and the rest. The
ranked list goes to him first, and nothing gets built on a guess.

One decision did come out of this phase and is recorded: the blur audit closed
with the choice to fix our own blur code rather than move the library, so the
Haze upgrade that later landed is a bug-fix upgrade, not the answer to the blur
question.

---

## Phase 6 - Independent verification

**Done, 1 January 2027 at 01:20.** A fresh pass over the finished branch that
assumed every claim above was wrong and re-checked it against the artifact.
What holds: the release is real and is what users get, every security fix is in
the shipped commit, the crash intake is live and answers as described, the
karaoke memory numbers reproduce on their harness, and the gate is genuinely
faster.

What does not hold is below, with where each one stands now. This list is the
programme's real to-do list.

| # | What cannot be proven, or does not hold | State |
|---|---|---|
| 1 | This file contradicted the claims: it still said phases 2, 4, 5 and 6 never started, and called #120 a draft | Fixed by this rewrite |
| 2 | Cold start and tab switching had no number, and neither change was in 1.22.0 | Closed since: cold start measured and does not pay; the tab fix is on main (`879beecc`) with a phone baseline before it and the after still to take |
| 3 | Home's first scroll has no usable number, because the runner has no feed | Needs a device, not CI |
| 4 | Lint debt is measured but not delivered; the shipped build keeps the 140-error baseline | #127 and #133 open |
| 5 | Karaoke's fallback still fails: if the stem model cannot be fetched, karaoke sits at "getting ready" | #128 open; the asset is now on the release, which narrows it |
| 6 | The TV phone remote is broken today; its buttons and search return nothing | #146 closed as a regression, pre-existing, not fixed by 1.22.0 |
| 7 | Stability has no runtime result, and four early merge commits have no workflow run of their own | The first is waiting on real reports; the second is recorded under Phase 1 |
| 8 | Some suite counts in this file could not be reproduced from the tree | Said plainly under Phase 1 |
| 9 | The dependency upgrades are not in 1.22.0; main is ahead of what users have | By design: they go out with the next release and their own notes |
| 10 | Product superiority is a plan: seven ranked gaps, nothing built, nothing measured on a device | Needs Khaled's decision on what "superior" means |
| 11 | The only instrument that can prove a perf change on CI was still open, so no perf claim could be proven until it landed | Closed since: #139 is on main (`1695087d`) |

One item carried separately, because it is a device check and not a CI one:
**Coil 3.4.0 sits on top of #113's 20% image-cache heap cap** on low-memory
devices. The cap is still in place (`Tune13Application.kt`, `maxSizePercent`),
unit tests and lint pass on the upgrade, and nothing in CI can prove how the cap
behaves on a low-memory phone with 3.4.0's caches. That check happens on a real
device before the next release.

---

## The rule that holds for every phase

Nothing in this file is claimed without the artifact behind it: a commit, a
test that fails without the change, or a number with the conditions it was taken
under. When a claim has none of those, this file says so. That is the whole
point of keeping it.
