# The crash intake

The receiving end of TUNE-13's crash reports: one Cloudflare Worker, one
SQLite-backed Durable Object, a per-address rate limit, a body-size cap and a
stated retention.

The phone side lives in `app/src/main/java/khaled/hassan/tune13/data/crash/`
and posts to `https://tune13-crash.khaledhassan12.workers.dev/crash`
(`CrashReporter.kt`, `ENDPOINT`). This directory is the other half of that
sentence, and until now it had no source in the repository at all.

## State of the live route

The route is up today and answers a real report with `{"ok":true,"id":"…"}`.
Its source is **not** in this repository and could not be read, so what it
enforces is only what could be observed from outside, on 31 Dec 2026:

| Observed | Result |
|---|---|
| `POST /crash` with the app's nine fields | 200 `{"ok":true,"id":"<iso>-<uuid>"}` |
| `POST /crash` with no `stack` | 400 `{"error":"no stack"}` |
| `POST /crash` with a body of 60 KB | 200 |
| `POST /crash` with a body of 70 KB | 413 `{"error":"too large"}` |
| 40 reports in a few seconds from one address | all 200 - **no per-address limit observed** |
| `GET /health` | 200 |
| any read route tried (`/reports`, `/list`, `/stats`, …) | 404 - **no way to read a report back** |
| authentication | none - the route takes anything |

So the live intake has a size cap and nothing else that could be seen: no
limit on how fast anyone posts, and no way to retrieve a report from it. Where
it stores reports and how long it keeps them is unknown and unprovable from
outside.

This directory is deployed as **`tune13-crash-intake`**, beside the live
`tune13-crash` rather than over it: its own Worker, its own Durable Object, its
own `READ_TOKEN`. The live route and everything it already holds are untouched,
so the app can be pointed at either one, and pointing it back costs one line.
The app still posts to `tune13-crash`; the switch happens in a release.

## Deploy

Deploys run from this directory with `npx wrangler deploy`, and the worker
name comes from `wrangler.jsonc`. There is no Workers Builds trigger for this
Worker; the party server deploys through the `Party server · Worker` job in
`.github/workflows/check.yml`, which is a different arrangement. Free plan, no
card.

```bash
cd deploy/crash-intake
npm install
npx wrangler deploy            # prints https://tune13-crash-intake.<subdomain>.workers.dev
npx wrangler secret put READ_TOKEN   # pick a long random string; reads are closed until this exists
```

The name in `wrangler.jsonc` is what decides which Worker is written to.
`tune13-crash` is the live route the app uses today and must not be deployed
over; `tune13-crash-intake` is the new one. Check `/health` after any deploy.

## The limits, and why these numbers

Every one is a var in `wrangler.jsonc`; change it there and deploy.

| Var | Value | Why |
|---|---|---|
| `MAX_BODY_BYTES` | 65536 | A real report is a stack trace, 20 breadcrumbs and five short strings: a few kilobytes. 64 KiB is generous for a stack full of long frames, and small enough that a flood costs little. The live route cuts somewhere between 60 and 70 KB, so this does not shrink what the app can send. |
| `MIN_STACK_BYTES` | 20 | A "stack" of ten characters is not a stack. Matches the live route, which refuses a short one with `no stack`. |
| `RATE_PER_MINUTE` | 10 | Per address, not per device (an address is all a Worker can see). A crash loop on one phone writes a handful of reports a minute, and a carrier NAT can put several people behind one address, so the allowance is well above a real loop and far below a flood. |
| `MAX_REPORTS_PER_DAY` | 2000 | A ceiling for the whole intake, so a distributed flood cannot burn the free plan's 100,000 requests a day and take the intake down for everyone. Real usage is a handful a day; 2000 is the point where the intake stops being a crash log and starts being an attack. |
| `RETENTION_DAYS` | 30 | How long a report is kept. Long enough to diagnose something reported late or to see a pattern over a month, short enough that the store stays small without anyone tending it. Nothing is kept indefinitely. |
| `MAX_REPORTS` | 20000 | The hard cap on rows. At ~10 KB a report this is about 200 MB, well inside the free plan's 5 GB, and it is what actually bounds storage whatever the rate limits let through. The oldest go first. |
| `RATE_MAX_ENTRIES` | 10000 | The most addresses the allowance table holds at once. Rows whose window has passed are deleted on the write path, so the table only grows to the number of addresses posting in a minute or two. |

Two limits act together on purpose: the per-address allowance bounds one
caller, and `MAX_REPORTS_PER_DAY` plus `MAX_REPORTS` bound the whole intake. A
single address cannot fill the store, and neither can a thousand.

## What is kept

The nine fields the phone's own allow-list names, and nothing else. The intake
re-validates against the same list (`src/validate.ts` mirrors `CrashFields.all`
in `CrashReport.kt`), so a field added to the app is dropped here until someone
adds it on purpose, and a stranger posting at the route cannot widen the row.

`stack`, `breadcrumbs` (last 20), `screen`, `appVersion`, `versionCode`,
`device`, `osVersion`, `locale`, `occurredAt`.

The caller's address is stored as eight bytes of SHA-256, so a flood can be
counted without the store knowing where anyone was.

## Reading a report

```bash
TOKEN=…   # the READ_TOKEN secret
curl -s -H "Authorization: Bearer $TOKEN" \
  "https://tune13-crash-intake.khaledhassan12.workers.dev/reports?limit=20" | jq
curl -s -H "Authorization: Bearer $TOKEN" \
  "https://tune13-crash-intake.khaledhassan12.workers.dev/reports/<id>" | jq .report.stack
```

`GET /reports` lists newest first with the first 200 characters of each stack;
`GET /reports/<id>` returns the whole report. Without the token both answer 401,
and with no token configured at all they answer 503 rather than falling open.

## What is proven, and how

`test/intake.mjs` drives the Worker over real HTTP through `wrangler dev`, the
same runtime, on one machine. Three phases, each from an empty store:

```
$ node test/intake.mjs shape
[1] Health and routing
  PASS  GET /health is 200
  PASS  GET /crash is 405
  PASS  GET /nope is 404
[2] A real report lands, and can be read back
  PASS  POST /crash is 200
  PASS  the answer carries an id
  PASS  GET /reports is 200 with the token
  PASS  the report is in the list
  PASS  GET /reports/{id} is 200
  PASS  the stack is stored whole
  PASS  the breadcrumbs are stored
  PASS  version and device are stored
  PASS  a field outside the allow-list is not stored
[3] Reads are closed without the token
  PASS  GET /reports without a token is 401
  PASS  GET /reports with a wrong token is 401
[4] What is refused
  PASS  a body with no stack is 400
  PASS  a body over the cap is 413
  PASS  a body that is not JSON is 400
  PASS  a body that is not parseable is 400
--- 18/18 checks passed ---

$ node test/intake.mjs rate
[5] The per-address allowance (10 a minute)
  PASS  the refusal names a wait
  PASS  exactly 10 are answered and the rest refused
--- 2/2 checks passed ---

$ node test/intake.mjs retention          # started with --var RETENTION_DAYS:0
[6] The sweep
  PASS  the first report lands
  PASS  the second report lands
  PASS  the first is gone, the second is there
--- 3/3 checks passed ---
```

To reproduce:

```bash
cd deploy/crash-intake
npm install
rm -rf .wrangler/state
npx wrangler dev --port 8787 --var READ_TOKEN:test-token
# another terminal
node test/intake.mjs shape
```

`RETENTION_DAYS=0` means "keep nothing older than the next write", which is how
the sweep is checked without waiting a month. Each phase wants a fresh
`rm -rf .wrangler/state`, because two of them count from an empty store.

## What is NOT proven

1. **It has never run on Cloudflare.** Everything above ran under
   `wrangler dev`. The runtime is the same, the edge is not.
2. **The live route still runs the old Worker.** This source has not replaced
   it, and nothing in the app has changed.
3. **No APK has posted to this code.** The payload in the test is hand-built
   from `CrashFields.all`; only a real crash on a phone proves the phone.
4. **CPU on the free plan is unmeasured** (10 ms an invocation). A JSON parse,
   one insert and two deletes are nowhere near it locally, but locally is the
   only number available.
5. **The daily ceiling and the row cap were not exercised** beyond their code
   paths: 2000 reports and 20000 rows are not something to manufacture.
6. **Concurrency was not tested.** One object serialises writes, so the
   allowance cannot overshoot, but two phones crashing in the same
   millisecond is a path the test does not walk.

## Files

```
wrangler.jsonc     the Worker, one Durable Object, every limit as a var
src/index.ts       routing, the body cap, the allow-list call, the read token
src/validate.ts    the nine fields, the capped body reader, the address hash
src/store.ts       the Durable Object: allowance, daily ceiling, sweep, reads
test/intake.mjs    the three phases above
```
