#!/usr/bin/env node
/**
 * The per-address limits under concurrency, rather than one request at a time.
 *
 * [rate-limit.mjs] walks the same two gates in sequence: twenty joins, then a
 * refusal. That proves the arithmetic but not the thing the arithmetic depends
 * on, because a counter that is read and then written in two separate
 * operations is only correct while nothing else touches the row in between. A
 * guessing script does not send its joins one at a time; it sends them all at
 * once, which is exactly when a read-modify-write would overshoot.
 *
 * So this fires every request in a burst and counts what came back against the
 * configured allowance. It is deliberately blunt: a burst of three times the
 * limit, on a fresh address, has to be answered exactly `limit` times.
 *
 * What it caught: the counter used to read its row, decide, and write the count
 * back, which is two storage calls with a decision between them. Durable Objects
 * are single-threaded, but a request can still be interleaved at an await, and
 * eight genuinely simultaneous joins were measured reading the same count of 1
 * and spending it between them. Service.allow() now decides and increments in a
 * single SQL statement, and this script is what holds that down.
 *
 * Simultaneity matters: a pooled client sends only a handful at a time and the
 * object then serialises them by accident, which is how the old code passed a
 * 60-request burst. Every request here opens its own socket for that reason.
 *
 * Run the server first, with a clear local state so the counters start at zero:
 *
 *   rm -rf .wrangler/state
 *   npx wrangler dev --port 8787
 *   node test/rate-limit-concurrent.mjs http://127.0.0.1:8787
 *
 * The allowances are the ones in config.ts; a server started with different
 * knobs passes them on the command line:
 *
 *   node test/rate-limit-concurrent.mjs <base> <join> <preview>
 *
 * Each burst uses an address of its own (198.51.100.0/24, reserved for
 * documentation), so the run does not depend on what an earlier one spent.
 */
import http from 'node:http';

const BASE = (process.argv[2] || process.env.PARTY_BASE_URL || 'http://127.0.0.1:8787').replace(/\/$/, '');

/**
 * A pool wide enough that every request of a burst is on the wire at once.
 *
 * `fetch` pools its connections, so a burst of sixty reaches the server as a
 * handful of simultaneous requests and the object serialises them by accident.
 * That is the one thing this script must not let happen: it is measuring what
 * happens when they really do arrive together.
 */
const agent = new http.Agent({ keepAlive: true, maxSockets: 256 });

const JOIN_LIMIT = Number.parseInt(process.argv[3] ?? '20', 10);
const PREVIEW_LIMIT = Number.parseInt(process.argv[4] ?? '12', 10);

/** How many times the allowance each burst asks for. Three is enough to overshoot visibly. */
const BURST_FACTOR = 3;
const BURST_FLOOR = 40;

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok });
  console.log(`  ${ok ? 'PASS' : 'FAIL'}  ${name}${detail === undefined ? '' : `\n          ${detail}`}`);
}

/** A documentation-reserved address, so this run's counters are its own. */
// This script's own slice of 198.51.100.0/24, handed out one address at a
// time: `npm run test:rate-limit` runs all three scripts against one server,
// the create ceiling is per address, and a random draw inside a script can
// hand two phases the same address - which spends one phase's allowance on
// the other and fails a check for a reason that is not in the code.
let nextAddress = 61;
function address() {
  return `198.51.100.${nextAddress++}`;
}

function identity(name) {
  const suffix = Math.random().toString(16).slice(2, 10);
  return { userId: `user-${suffix}`, deviceId: `dev-${suffix}`, displayName: name };
}

function request(method, path, body, ip) {
  const url = new URL(BASE + path);
  const payload = body === undefined ? null : JSON.stringify(body);
  return new Promise((resolve, reject) => {
    const req = http.request(
      {
        hostname: url.hostname,
        port: url.port || 80,
        path: url.pathname + url.search,
        method,
        agent,
        headers: {
          ...(payload === null
            ? {}
            : { 'content-type': 'application/json', 'content-length': Buffer.byteLength(payload) }),
          ...(ip ? { 'CF-Connecting-IP': ip } : {}),
        },
      },
      (res) => {
        let text = '';
        res.setEncoding('utf8');
        res.on('data', (chunk) => { text += chunk; });
        res.on('end', () => {
          let json = null;
          try { json = JSON.parse(text); } catch { /* non-JSON body */ }
          resolve({ status: res.statusCode, json, text, headers: res.headers });
        });
      },
    );
    req.on('error', reject);
    if (payload !== null) req.write(payload);
    req.end();
  });
}

const post = (path, body, ip) => request('POST', path, body, ip);
const get = (path, ip) => request('GET', path, undefined, ip);

/**
 * Sends `count` requests at once and reports how many the limiter let through.
 *
 * Everything that is not a 429 was answered by the room behind the gate, which
 * is what "the limiter allowed it" looks like from outside: a join can still be
 * refused by the room itself for being full, and that is a different refusal.
 */
async function burst(count, attempt) {
  const responses = await Promise.all(Array.from({ length: count }, (_, i) => attempt(i)));
  const allowed = responses.filter((r) => r.status !== 429).length;
  const limited = responses.filter((r) => r.status === 429).length;
  return { allowed, limited, responses };
}

async function main() {
  console.log('TUNE-13 party server — per-address limits under concurrency');
  console.log(`server ${BASE}, join ${JOIN_LIMIT}/min, preview ${PREVIEW_LIMIT}/min, ` +
    `bursts of ${Math.max(JOIN_LIMIT * BURST_FACTOR, BURST_FLOOR)}\n`);

  const health = await get('/healthz', address());
  check('GET /healthz -> 200 {ok:true}', health.status === 200 && health.json?.ok === true,
    JSON.stringify(health.json));

  const created = await post('/api/parties', identity('Host'), address());
  const code = created.json?.code;
  check('a party exists to try the codes against',
    created.status === 201 && typeof code === 'string', `status=${created.status}`);
  if (!code) {
    console.log('\nSTOPPED: no party, so there is nothing to join or preview.');
    process.exit(1);
  }

  console.log('\n[1] Joining, all at once');
  const joinCount = Math.max(JOIN_LIMIT * BURST_FACTOR, BURST_FLOOR);
  const joinIp = address();
  const joins = await burst(joinCount, (i) => post(`/api/parties/${code}/join`, identity(`Guest-${i}`), joinIp));
  check(`exactly ${JOIN_LIMIT} of ${joinCount} simultaneous joins are answered`,
    joins.allowed === JOIN_LIMIT,
    `answered ${joins.allowed}, refused ${joins.limited}` +
      (joins.allowed > JOIN_LIMIT ? ` — the limiter overshot by ${joins.allowed - JOIN_LIMIT}` : ''));
  check('every other join is refused with 429 join_rate_limited',
    joins.limited === joinCount - JOIN_LIMIT &&
      joins.responses.filter((r) => r.status === 429).every((r) => r.json?.error === 'join_rate_limited'),
    `${joins.limited} of ${joinCount} refused`);

  console.log('\n[2] Previewing, all at once');
  const previewCount = Math.max(PREVIEW_LIMIT * BURST_FACTOR, BURST_FLOOR);
  const previewIp = address();
  const previews = await burst(previewCount, () => get(`/api/parties/${code}/preview`, previewIp));
  check(`exactly ${PREVIEW_LIMIT} of ${previewCount} simultaneous previews are answered`,
    previews.allowed === PREVIEW_LIMIT,
    `answered ${previews.allowed}, refused ${previews.limited}` +
      (previews.allowed > PREVIEW_LIMIT
        ? ` — the limiter overshot by ${previews.allowed - PREVIEW_LIMIT}`
        : ''));
  check('every other preview is refused with 429 preview_rate_limited',
    previews.limited === previewCount - PREVIEW_LIMIT &&
      previews.responses.filter((r) => r.status === 429).every((r) => r.json?.error === 'preview_rate_limited'),
    `${previews.limited} of ${previewCount} refused`);

  console.log('\n[3] Creating, all at once');
  // CREATE_RATE_PER_MINUTE is two, and the burst is a separate address from the
  // party created above, so this allowance is untouched when it starts.
  const createLimit = 2;
  const createIp = address();
  const creates = await burst(createLimit * 5, (i) => post('/api/parties', identity(`Host-${i}`), createIp));
  check(`exactly ${createLimit} of ${createLimit * 5} simultaneous creates are answered`,
    creates.allowed === createLimit,
    `answered ${creates.allowed}, refused ${creates.limited}` +
      (creates.allowed > createLimit ? ` — the limiter overshot by ${creates.allowed - createLimit}` : ''));

  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} passed`);
  if (failed.length) {
    console.log(`FAILED: ${failed.map((r) => r.name).join(' | ')}`);
    process.exit(1);
  }
}

main()
  .then(() => agent.destroy())
  .catch((err) => {
    console.error(err);
    agent.destroy();
    process.exit(1);
  });
