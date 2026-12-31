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
  (the startup buffer).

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

**Not started.** First step is a written threat list, then fixes in order of
reach.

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
