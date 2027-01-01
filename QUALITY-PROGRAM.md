# The quality program

Khaled's decision, 31 December 2026: the app gets one release at the end of six
phases, not a series of releases along the way. This file is the live record.
For each phase it says what is done, what is in progress, what remains, and the
measurement behind every claim. It is updated as each phase closes.

The phases, in the order he set them: stability, performance, security,
engineering quality, product superiority, independent verification.

---

## Phase 1 - Stability

**Done.** The app reports what breaks without asking anybody to take a
screenshot, and the faults the audit found are closed.

### Before and after

Measured between 1.21.7 (main at `018e38c`) and this branch.

| What | Before | After |
|---|---|---|
| Fields on a crash report | 9 | 16: adds kind, device class, memory class, free memory, heap in use, foreground, session age. 19 since 1 January: adds the dead process's own PSS, RSS and importance, which is the only record of what an evicted process was holding |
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
  commit, and `CrashFields.all` at 16 entries on 1.22.0; it is 19 on the branch
  `perf/memory-from-reports`, which also teaches the intake to keep the five it
  was dropping.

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
pairing at all until a person opens the sign-in screen again.

What it costs a user: one line of text on the sign-in screen, and typing six
digits if they open the address by hand instead of scanning. Scanning is
unchanged.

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

Not code. The first real reports, once 1.22.0 ships, and the ranked fault list
rebuilt from those reports instead of from the audit.

---

## Phase 2 - Performance

**Approved, not started.** Five slices, in this order. Each one is a measurement,
a change, and the same measurement again; nothing is claimed without a number.

**Slice 1 starts first: Home's first scroll** (#113). The entrance animation reads
its progress in composition, so up to six cards rebuild on every frame of a
260 ms entrance, and the covers are cold on the first touch. It goes first
because it is the first thing a listener feels when the app opens, and because
the change is already written and waiting as a PR.

2. Cold start: eleven stores open one after another on the startup thread.
   Measure ten cold starts to first frame, move what does not have to be there
   off that path, measure again, and prove the app still works when a store is
   deliberately slow.
3. Playback start: the time from a tap to the first audio frame, local and
   streamed. Nothing measures it today, so the harness comes first.
4. Memory during karaoke: two ONNX models are bundled and loaded for beat and
   vocal separation. Measure peak RSS during a separation, load lazily, release
   after, measure again.
5. The gate's own speed: about seven and a half minutes for 2400 tests. Measure
   the slowest tests, split or cache, and show the job's duration before and
   after with the same test count.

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
before/after instrument.

So no perf slice's completion depends on it producing its number. What it does
give is the proof that the emulator config works, which the slices' own tests
now use, and a tripwire for a regression big enough to see through the noise.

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

**Started 31 Dec: the public surface of the two Workers, reviewed and fixed.**

The two Workers are the only part of this product a stranger can reach without
installing anything, so they were reviewed first: every route read in source,
then probed live. `tune13-crash-intake` came out clean (write-only intake with a
nine-field allow-list, hashed addresses, token-gated reads that fail closed when
the secret is unset, 64KB body cap, 10 a minute per address, 30-day retention).
`tune13-party` had two holes, both fixed in #120.

### Before and after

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

- `deploy/party-server-cf/test/party-surface.mjs`, new: **21/21 pass**, and
  **14 of the same 21 fail** against the tree without the fix. The legitimate
  artwork and avatar URLs are asserted to survive, so a fix that dropped every
  image would not pass.
- `test/rate-window-table.mjs` 26/26, `test:rate-limit` 8/8 + 7/7 + 14/14, two
  clients 42/42, `tsc --noEmit` clean.
- `SAFE: 19b4a0a -> origin/fix/party-surface, every file verified against the
  remote tree.` (#120, draft, not merged.)

### What remains in this phase

- The four security slices already running: the canvas bridge, add-on auth, the
  Drive backup scope, and data at rest.
- Retirement, not a fix: the old `tune13-crash` Worker stays as it is until
  1.22.0 has been out long enough that older versions stop reporting to it.
- Not a finding, and left alone: the party server's per-address gate fails open
  when its counter object is unreachable. That is Khaled's decision of 30 Dec,
  written out in `deploy/party-server-cf/src/index.ts` with what the window
  costs and how it is observed.

---

## Phase 4 - Engineering quality

**Not started.** The open lint work (#72) and the audit baseline (#71) are the
starting points; the measure is the gate's own numbers before and after.

---

## Phase 5 - Product superiority

**Not started.** Needs Khaled's decision on what "superior" means against Melo
and the rest. The ranked gap list goes to him first; nothing is built on a guess.

---

## Phase 6 - Independent verification

**Not started.** A fresh pass over the finished branch that assumes every claim
above is wrong, re-checks it against the artifact, and writes down what does not
hold.
