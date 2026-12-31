#!/usr/bin/env node
/**
 * The per-address limit on the invite landing page, and the short cache in
 * front of its misses.
 *
 * `GET /invite/{code}` answers the same question as the preview — is there a
 * party behind this code — and answers more of it: the page carries the member
 * count and the title and artist of what is playing. It was the one door onto
 * the code space with no counter on it, so a script could walk 31^6 codes at
 * Cloudflare's speed and every hit told it what somebody was listening to.
 *
 * Two things hold it down, and both are checked here: the same per-address
 * bucket the preview has, and a short cache so repeated misses on one code do
 * not each become a Durable Object request.
 *
 * Run the server first, with a clear local state so the counters start at zero:
 *
 *   rm -rf .wrangler/state
 *   npx wrangler dev --port 8787
 *   node test/invite-rate-limit.mjs http://127.0.0.1:8787
 *
 * The allowance is INVITE_RATE_PER_MINUTE in config.ts; a server started with a
 * different value passes it on the command line:
 *
 *   node test/invite-rate-limit.mjs <base> <invite>
 */
const BASE = (process.argv[2] || process.env.PARTY_BASE_URL || 'http://127.0.0.1:8787').replace(/\/$/, '');

// The default in config.ts.
const INVITE_LIMIT = Number.parseInt(process.argv[3] ?? '20', 10);

// The header the Worker sets on a not-found page it answered from its own
// cache. Absent means the room was asked.
const CACHE_HEADER = 'x-tune13-invite-cache';

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok });
  console.log(`  ${ok ? 'PASS' : 'FAIL'}  ${name}${detail === undefined ? '' : `\n          ${detail}`}`);
}

async function post(path, body, ip) {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', ...(ip ? { 'CF-Connecting-IP': ip } : {}) },
    body: JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* non-JSON body */ }
  return { status: res.status, json, text, headers: res.headers };
}

async function get(path, ip) {
  const res = await fetch(`${BASE}${path}`, { headers: ip ? { 'CF-Connecting-IP': ip } : {} });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* non-JSON body */ }
  return { status: res.status, json, text, headers: res.headers };
}

function identity(name) {
  const suffix = Math.random().toString(16).slice(2, 10);
  return { userId: `user-${suffix}`, deviceId: `dev-${suffix}`, displayName: name };
}

/**
 * An address of this run's own, from the range reserved for documentation:
 * the invite page and its cache, 198.51.100.169-253.
 *
 * The slice is this script's alone because `npm run test:rate-limit` runs the
 * three scripts one after another against one server, and the create ceiling
 * (two parties a minute) is per address and survives a restart. Two scripts
 * drawing from the same pool occasionally landed on the same address and one
 * of them was refused a party it had every right to create.
 */
// This script's own slice of 198.51.100.0/24: `npm run test:rate-limit` runs
// all three scripts against one server, and the create ceiling is per address,
// so two scripts drawing from one pool can refuse each other a party.
function address() {
  return `198.51.100.${169 + Math.floor(Math.random() * 85)}`;
}

const ALPHABET = '0123456789ABCDEFGHJKMNPQRSTUVWXYZ';

/** A well-formed code that no party is behind. */
function unknownCode() {
  let out = '';
  for (let i = 0; i < 6; i++) out += ALPHABET[Math.floor(Math.random() * ALPHABET.length)];
  return out;
}

async function main() {
  console.log(`TUNE-13 party server — the invite landing page`);
  console.log(`server ${BASE}, invite ${INVITE_LIMIT}/min\n`);

  const health = await get('/healthz');
  check('GET /healthz -> 200 {ok:true}', health.status === 200 && health.json?.ok === true, JSON.stringify(health.json));

  const created = await post('/api/parties', identity('Host'), address());
  check('a party exists to open an invite for', created.status === 201 && typeof created.json?.code === 'string',
    `status=${created.status}`);
  const code = created.json?.code;
  if (!code) {
    console.log('\nSTOPPED: no party, so there is nothing to invite anyone to.');
    process.exit(1);
  }

  console.log('\n[1] A real invite link, opened once');
  const guest = address();
  const invite = await get(`/invite/${code}`, guest);
  check('one open from one address is answered with the page', invite.status === 200, `status=${invite.status}`);
  check('the page names the party it invites to', invite.text.includes(code),
    `bytes=${invite.text.length}`);
  check('the page is not a refusal', !invite.text.includes('Party Not Found') && invite.status !== 429,
    `status=${invite.status}`);

  console.log('\n[2] The allowance');
  const guesser = address();
  const miss = unknownCode();
  let refusedAt = 0;
  let refusal = null;
  for (let i = 1; i <= INVITE_LIMIT + 2; i++) {
    const res = await get(`/invite/${miss}`, guesser);
    if (res.status === 429) { refusedAt = i; refusal = res; break; }
  }
  check(`the first ${INVITE_LIMIT} invite lookups from one address are answered`,
    refusedAt === INVITE_LIMIT + 1 || refusedAt === 0, `refused at attempt ${refusedAt || 'never'}`);
  check(`invite lookup ${INVITE_LIMIT + 1} is refused with 429 invite_rate_limited`,
    refusal !== null && refusal.status === 429 && refusal.text.includes('Too many invite lookups'),
    refusal ? `${refusal.status} ${refusal.headers.get('retry-after') ?? 'no retry-after'}` : 'never refused');
  check('the refusal tells the caller when to come back',
    refusal !== null && Number.parseInt(refusal.headers.get('retry-after') ?? '', 10) > 0,
    refusal ? `retry-after=${refusal.headers.get('retry-after')}` : 'never refused');

  console.log('\n[3] A repeated miss does not reach the room again');
  const missAddress = address();
  // A code of its own: the allowance above spent twenty lookups on [miss], and
  // the first of them is what put that code in the cache. Asking about it here
  // would be answered from the cache and would prove nothing about a cold miss.
  const coldCode = unknownCode();
  const cold = await get(`/invite/${coldCode}`, missAddress);
  check('a code that does not exist gets the "party not found" page with 404', cold.status === 404,
    `status=${cold.status}`);
  check('the first miss was answered by the room, not from a cache',
    cold.headers.get(CACHE_HEADER) === null, `${CACHE_HEADER}=${cold.headers.get(CACHE_HEADER)}`);
  const warm = await get(`/invite/${coldCode}`, missAddress);
  check('the second miss on the same code is served from the cache',
    warm.status === 404 && warm.headers.get(CACHE_HEADER) === 'hit',
    `status=${warm.status} ${CACHE_HEADER}=${warm.headers.get(CACHE_HEADER)}`);
  check('the cached answer is the same page, not a different one', warm.text === cold.text,
    `cold=${cold.text.length} bytes warm=${warm.text.length} bytes`);
  const other = await get(`/invite/${unknownCode()}`, missAddress);
  check('a different code is not answered from the cache', other.headers.get(CACHE_HEADER) === null,
    `status=${other.status} ${CACHE_HEADER}=${other.headers.get(CACHE_HEADER)}`);

  console.log('\n[4] The invite bucket is its own');
  const preview = await get(`/api/parties/${code}/preview`, guesser);
  check('spending the invite allowance does not refuse a preview from the same address',
    preview.status !== 429, `${preview.status} ${preview.text.trim().slice(0, 80)}`);

  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} passed`);
  if (failed.length) {
    console.log(`FAILED: ${failed.map((r) => r.name).join(' | ')}`);
    process.exit(1);
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
