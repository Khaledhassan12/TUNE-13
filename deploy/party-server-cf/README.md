# The party server, ready to switch on

A Cloudflare Worker that speaks TUNE-13's Listen Together protocol exactly. The
Go server in `backend/` is the contract; this is a port of it, not a redesign.

It is deployed and live: **https://tune13-party.khaledhassan12.workers.dev**.
That address is the app's built-in default party server (`app/build.gradle.kts`),
so a build with no `LISTEN_TOGETHER_SERVER` override talks to this Worker.
Production deploys run through Cloudflare Workers Builds from this directory on
every push to `main`: each push to `main` carries a `Workers Builds: tune13-party`
check, and the one on `f4b0b5f2`, the current `main`, succeeded.

What it answers right now:

```bash
curl https://tune13-party.khaledhassan12.workers.dev/healthz
# {"ok":true,"serverMs":1798...,"counter":"ok"}

curl https://tune13-party.khaledhassan12.workers.dev/api/time
# {"serverMs":1798...}
```

`counter` is the service object the per-address limits depend on: `ok` means it
answered, `unreachable` means parties are still being served but nothing is
counting code guesses (see `src/index.ts`).

---

# The day you switch

Four steps. The first one you do once, ever.

## 1. How it deploys

Production is the `tune13-party` Worker, built by Cloudflare Workers Builds from
this directory on every push to `main`. Nothing to run by hand: merge to `main`,
and the push carries a `Workers Builds: tune13-party` check that installs,
builds and deploys it. The build's settings live in the Cloudflare dashboard
(Workers and Pages, `tune13-party`, Settings, Build), not in this repository.

A fork, or a deploy from your own machine, is the same three commands. You need
a Cloudflare account and Node.js; the free account takes **no card**.

```bash
cd deploy/party-server-cf
npm install
npx wrangler login      # opens a browser, one click, free plan
npx wrangler deploy
```

The last line prints the address, something like:

```
https://tune13-party.your-subdomain.workers.dev
```

That address is the whole result. Write it down or copy it.

## 2. Point the app at it (one value, one place)

The value is `LISTEN_TOGETHER_SERVER`. Leave it unset and the build uses the
built-in default, which is the production Worker above; set it only to point a
device or a build somewhere else. Two ways, both one action:

**a. No rebuild, on the phone in front of you.** Open Tune 13, go to Listen
Together, tap the **Party server** card, paste the address, save. That device is
on the new server immediately. Repeat on each device. This is the fastest thing
to do at midnight.

**b. For a build everybody gets.** GitHub, this repository, Settings, Secrets
and variables, Actions, `LISTEN_TOGETHER_SERVER`, Update. Then Actions, the
`debug-apk` workflow, Run workflow. The new APK defaults to the new server and
installs over the old one. Takes about ten minutes of CI.

You do not need both. (b) covers every device at once; (a) needs no build at all.

If you would rather keep the address in the repository than in a secret, run:

```bash
./deploy/party-server-cf/switch/switch-server.sh --status
./deploy/party-server-cf/switch/switch-server.sh --bake https://tune13-party.you.workers.dev
```

`--bake` writes the fallback in `app/build.gradle.kts` and `tv/build.gradle.kts`
and shows you the diff. `--revert` puts all of it back. `--status` prints every
place an address is named and what each says right now.

## 3. Check it worked (60 seconds)

```bash
curl https://tune13-party.you.workers.dev/healthz
# {"ok":true,"serverMs":1797...}

curl https://tune13-party.you.workers.dev/api/time
# {"serverMs":1797...}
```

Then, in the app: create a party, join it from a second device, press play on
one. The other should follow within a second and stay in step. The member list
should show both devices.

## 4. If it goes wrong

Nothing is destroyed by pointing the app at a new server: parties are
ephemeral and the old server is untouched. Put the address back (the same
Party server card, or `--revert`) and the app returns to upstream.

---

# What the switch actually touches

The app names a server in **one** decision, `LISTEN_TOGETHER_SERVER`, which is
read in one place (`app/build.gradle.kts`, `tv/build.gradle.kts`) and consumed in
one place (`ListenTogether.defaultServer`). It is a default, not a pin: the
address typed into the app's own Party server field wins over it and persists.

| Where | What it is | What the switch costs |
|---|---|---|
| GitHub secret `LISTEN_TOGETHER_SERVER` | what CI writes into `local.properties` for every build | one field, then re-run the workflow |
| `local.properties` (gitignored) | the same value for a local build | one line, or `switch-server.sh --app URL` |
| `app/build.gradle.kts:53`, `tv/build.gradle.kts:52` | the fallback when neither of the above is set | one line each, or `--bake` |
| the app's Party server field | per-device override, persists | type it, done |
| `Presence.kt:122` `ENDPOINT` | the open-app counter, **a separate hardcoded constant** | one line, or `--presence`. Cosmetic only |

That last one is the one exception to "one place". It is not part of the party
protocol: it posts an install heartbeat to `/api/presence` and feeds
`/api/stats/live` and the README badge. If you switch the party server and leave
it alone, parties work perfectly and the "listening now" number keeps counting
on the upstream server. Change it only if you want the count here too.

No app logic changes. No App Link filter, extension origin or manifest entry is
involved, because the app's invites travel as `tune13://party/CODE?server=...`
and that scheme already matches any host.

One honest caveat about invites: a link shared from the new server looks like
`https://tune13-party.you.workers.dev/invite/CODE`. Android will not open that
straight into the app, because the manifest only verifies `khaledhassan12.github.io`.
The page opens in the browser and jumps to the app through `tune13://` on its
own, one extra tap. Fixing that means adding a domain to the manifest, which is
an app change and out of scope here.

---

# What is proven, and how

`test/two-client.mjs` drives a real server over real HTTP and real WebSockets:
client A creates a party, client B joins it, and every frame either side
receives is printed. 42 checks, all passing:

```
[1] GET /healthz 200, GET /api/time within 5ms of the client clock
[2] A creates: 201, code, token, you, party; A is host; socket accepted with
    the Authorization header; welcome received
[3] B joins: 200; B's welcome lists both; A gets a members frame with both
    connected; a rejoin with B's own token reclaims B's slot; a device id alone
    gets 401 rejoin_denied
[4] B sends "sync" and gets a state frame whose playback fields are exactly the
    Go server's 14; A's setQueue reaches both as a queue frame first, then a
    state carrying queueSeq and no queue contents; play is echoed to the sender
    and both devices get the same anchor, 350ms ahead of now
[5] ping echoes clientMs untouched; hostOnlyControl rides the members frame; a
    listener's pause is refused with error host_only; every control broadcasts
    an activity line naming who did it
[6] an unprompted state frame arrives on the heartbeat
[7] a browser offering tune13.v1 + tune13.token.<token> is accepted and the
    server answers with the protocol name only
[8] setMaxMembers 2; a third join is 409 party_full; kick delivers
    bye{reason:"kicked"}; leave delivers bye{reason:"left"} and the slot returns
[9] snapshot with a bearer token; 401 without; 401 bad_token with a wrong one;
    preview without a token; 404 for an unknown code; presence 200 + counted in
    /api/stats/live; 422 invalid_platform; 403 for a browser with no Origin;
    the invite page with this server's deep link; 404 for an unknown invite
[10] two parties a minute per address, then 429 create_rate_limited
```

CI runs all of it. The `Party server · Worker` job in
`.github/workflows/check.yml` runs `npm run typecheck` and then `test/ci.sh`,
which is these commands: one server per suite, on its own port and its own
persistence directory, with the same two overrides below.

To reproduce it yourself:

```bash
cd deploy/party-server-cf
npm install
rm -rf .wrangler/state          # the create ceiling is two a minute per address
npx wrangler dev --port 8787 \
  --var STATE_HEARTBEAT_MS:4000 \
  --var ALLOWED_ORIGINS:https://party.example.test
# in another terminal
node test/two-client.mjs http://127.0.0.1:8787
```

The `STATE_HEARTBEAT_MS` override only makes the proof quick. The
`ALLOWED_ORIGINS` one replaces the configured list with the test's own origin so
the browser handshake can be exercised; the file's own value is the pair the web
player actually runs on, and neither override is needed in production.

The per-address limits have their own two scripts, and they want a server whose
state has just been cleared (`rm -rf .wrangler/state`):

```bash
PARTY_BASE_URL=http://127.0.0.1:8787 npm run test:rate-limit
```

`rate-limit.mjs` walks the join and preview allowances one request at a time.
`rate-limit-concurrent.mjs` fires three times each allowance at once from a
fresh address and requires exactly the allowance to be answered, which is what
holds the counter's read and its write together (see `Service.allow`).

`rate-window-table.mjs` checks the table those two leave behind, and starts and
stops its own server because it reads the object's SQLite between phases: a row
outlives its window until the next request sweeps it, a row still inside its
window survives the sweep, the table never holds more live rows than
`RATE_LIMIT_MAX_ENTRIES`, an address already in the table keeps its allowance
while the table is full, the counter still cannot overshoot a simultaneous
burst, and a table written before the sweep existed is upgraded with its counts
intact. It needs no arguments:

```bash
node test/rate-window-table.mjs
```

A real transcript, from that command (trimmed to the interesting frames):

```
[2] Client A creates a party
  PASS  POST /api/parties -> 201
          code=70H4Z0 you.memberId=8689f480c131d77b isHost=true
          <- A: welcome you=Khaled-phone members=1
[3] Client B joins the same room
          <- A: members Khaled-phone(host), Friend-tablet
          <- B: welcome you=Friend-tablet members=2
  PASS  A: receives B's presence - a members frame with both devices connected
[4] B asks for the truth, A moves the music
          <- B: state seq=0 queueSeq=0 isPlaying=false positionMs=0
          <- B: queue seq=1 items=3 index=0
          <- A: queue seq=1 items=3 index=0
          <- A: state seq=1 queueSeq=1 isPlaying=true positionMs=1000
  PASS  B: receives the same anchor, scheduled ahead of now
          anchor=1797154017886 (both), anchor-now=350ms
[6] The heartbeat re-states the truth on its own
          <- B: state seq=2 queueSeq=1 isPlaying=true positionMs=0
--- 42/42 checks passed ---
```

---

# What is NOT proven

Read this before trusting it on a busy Friday night.

1. **Nothing in this file was run against production.** Everything above ran
   under `wrangler dev`, which is the same runtime but on one machine, in one
   process, with no network between the Worker and the Durable Object. The
   deployed Worker answering `/healthz` and `/api/time` (see the top of this
   file) is the whole of what has been checked on Cloudflare itself.
2. **Hibernation was never exercised.** Locally the object is never evicted, so
   the storage round trip that restores a room after hibernation (constructor,
   `storage.get`, re-arm the alarm) has never actually run. The code path is
   there and it typechecks; it is not proof.
3. **No proof here ran the app against it.** The address is the app's built-in
   default, the wire format was checked field by field against
   `backend/party/party.go` and against the app's own `PartyModels.kt`, and the
   test above proves the frames exist and carry the right values, but only the
   app can prove the app. Step 3 is that test: create a party on a phone, join
   from a second one, play something.
4. **CPU time on the edge is unmeasured.** The free plan allows 10ms of CPU per
   invocation. A frame handler is a JSON parse and a few object updates, which
   is nowhere near it locally, but "locally" is the only number available here.
5. **The billing estimates below are arithmetic from Cloudflare's published
   limits, not a measured bill.**
6. **Concurrency beyond one room** was not tested. Two rooms at once, or six
   devices, is a code path the test does not walk.
7. **Alarms waking a hibernated object with live sockets** is the one behaviour
   the whole design leans on and the one local development cannot show.
8. **Invite links on a phone** were not tapped. The page and its two deep links
   are byte-checked, not device-checked.

---

# Protocol coverage

Every route and every frame in `backend/README.md`, against this port:

| Go | Here | Notes |
|---|---|---|
| `GET /` | yes | counts come from the service object |
| `GET /healthz` | yes | |
| `GET /api/time` | yes | |
| `POST /api/parties` | yes | same 201 body, same 429/503 errors |
| `POST /api/parties/{code}/join` | yes | same 404/409/422/401 shapes |
| `GET /api/parties/{code}` | yes | |
| `GET /api/parties/{code}/preview` | yes | |
| `POST /api/parties/{code}/leave` | yes | bye to the leaver, members frame to the room |
| `POST /api/presence` | yes | same validation and Origin rule |
| `GET /api/stats/live` | yes | |
| `GET /api/stats/live/badge.svg` | yes | same geometry |
| `GET /invite/{code}` | yes | same page, same intent/deep links, plus a per-address limit (difference 9) |
| `GET /ws/parties/{code}` | yes | header token and subprotocol token, Origin gate |

Client to server: `ping`, `sync`, `syncQueue`, `report`, and `control` with all
fifteen actions (`play`, `pause`, `seek`, `setTrack`, `setQueue`, `queueAdd`,
`queueRemove`, `queueClear`, `queueMove`, `next`, `previous`, `setMaxMembers`,
`setAutoplay`, `setHostOnlyControl`, `kick`).

Server to client: `welcome`, `pong`, `state`, `queue`, `members`, `error`,
`bye`, `activity`, with the same field names, the same nulls and the same
ordering rules (queue frame before the state that points into it, state echoed
to the controller, `seq` never reused).

The sync rule itself is ported line for line: position plus the server time that
position was true at, the 350ms play lead, `PositionAt` clamping at the track
duration, the monotonic clock, the queue split from the state, `queueSeq`
self-healing, the nearest-copy index resolution, and the AutoPlay de-duplication.

## Deliberate differences

1. **`STATE_HEARTBEAT_MS` defaults to 15000, not 5000.** On Workers a 5 second
   alarm means the object never idles for the 10 seconds hibernation needs, so
   it is billed for every second a room is open: one always-on room would eat
   most of the free daily duration by itself. At 15s it hibernates between
   beats and costs nothing while quiet. Nothing in the app depends on the
   cadence. Set `"STATE_HEARTBEAT_MS": "5000"` in `wrangler.jsonc` if you want
   the Go behaviour exactly, and accept the duration cost.
2. **Host promotion picks the earliest to join.** Go promotes whichever member
   its map yields first, which is arbitrary. Same rule, stable answer.
3. **`JAM_TRUST_PROXY` and `X-Forwarded-For` do not exist here.** Cloudflare
   sets `CF-Connecting-IP` and a client cannot forge it, so the rate limiter
   reads that instead.
4. **`JAM_PUBLIC_ORIGIN` does not exist here.** The Worker uses the request's
   own origin, which on Cloudflare is the public one.
5. **The service-wide party cap is approximate.** Cloudflare cannot list Durable
   Objects, so the service object keeps a row per code it issued and counts the
   ones younger than the 12 hour ceiling. A room that dies early keeps its slot
   until then. At the default of 50 it will never matter for a handful of
   friends.
6. **`JAM_RATE_LIMIT_MAX_ENTRIES` is enforced, and the table is swept.** A row
   whose window has passed is removed, at most once a window, on the request
   path; rows still inside their window are never removed. At the ceiling, an
   address that would need a new row is refused with the same 429 an address
   over its allowance gets, and an address already in the table keeps its
   allowance. Go sweeps about once a second because its table is in memory;
   here every delete is a row written on a billed object, so the sweep is a
   window apart and the ceiling bounds the table in between.
7. **`JAM_CONNECTION_IDLE_MS` is not enforced.** The runtime closes dead sockets
   itself and the object hibernates rather than counting idle time.
8. **`report` frames are accepted and ignored, with no drift log line.** The Go
   server logs drift over 1500ms. The behaviour that matters, never averaging a
   party towards a straggler, is identical.
9. **The invite page is rate limited, and its misses are cached for a minute.**
   `GET /invite/{code}` answers whether a code exists, how many are in the party
   and what is playing, which is the preview's question plus the song, so it
   carries the same kind of per-address bucket (`INVITE_RATE_PER_MINUTE`, 20 a
   minute, its own bucket so it cannot spend a preview's allowance) and a 60
   second cache in front of its not-found answers. The Go server has neither;
   the door is there too, and it is reported rather than changed here.

Nothing the app can observe differs. The app reads `welcome`, `pong`, `state`,
`queue`, `members`, `error`, `bye`, `activity` and the REST bodies; every field
it reads is present with the same name and type.

---

# What it costs on the free plan

Cloudflare Workers Free, no card: 100,000 requests a day, 10ms of CPU per
request, 13,000 GB-s of Durable Object duration a day, SQLite-backed objects
only, and WebSocket Hibernation.

A device in a party sends about ten frames a minute: a ping every 15s, a report
every 10s. Cloudflare bills incoming WebSocket messages at 20 to 1, so a
five-device room that stays open for two hours costs roughly **300 billed
requests**. The 15 second heartbeat adds one alarm every 15 seconds while anyone
is connected, which is 5,760 a day for a room that never goes quiet.

In plain terms: normal use, a few friends listening for a couple of hours a day,
sits far inside the free plan. What would not fit is many rooms held open
around the clock, which is the same thing the Go server was sized for (50 rooms,
250 sockets) and the same thing this free tier cannot do. If that day comes, the
fix is the Workers Paid plan, and nothing in this code changes.

The one part of the protocol that is genuinely awkward on the free plan is the
5 second heartbeat, which is why it defaults to 15s here. Everything else fits.

---

# Files

```
wrangler.jsonc        Worker + two Durable Object bindings, every knob as a var
src/index.ts          routing, CORS, time, health, presence, stats, invite, create
src/party-room.ts     one Durable Object per party: REST, sockets, alarm, state
src/service.ts        one Durable Object for create limits, party count, presence
src/playback.ts       PlaybackState, ported line for line from party/party.go
src/protocol.ts       frame types, control actions, join validation
src/config.ts         the env knobs, same names and defaults as config/config.go
src/codes.ts          six character codes and charitable normalisation
src/clock.ts          the monotonic clock
src/invite.ts         the invite landing page
test/two-client.mjs   the two-client proof above
test/rate-window-table.mjs  the limiter's table: sweep, ceiling, and the counter
switch/switch-server.sh  point the app here, or put it back
```

`npm run typecheck` runs `tsc --noEmit`. `npm run deploy` is
`wrangler deploy`. No secrets, no tokens, no accounts in this directory.
