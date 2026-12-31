#!/usr/bin/env node
/**
 * The per-address limits on joining and on previewing a party.
 *
 * Both endpoints answer "is there a party behind this code", and a
 * six-character code over 31 symbols is 887 million combinations — only a
 * barrier if trying them costs something. Neither was limited: the join is what
 * a guessing script drives, and the preview is the cheaper one to drive, since
 * it needs no token and no device slot.
 *
 * Run the server first, with a clear local state so the counters start at zero:
 *
 *   rm -rf .wrangler/state
 *   npx wrangler dev --port 8787
 *   node test/rate-limit.mjs http://127.0.0.1:8787
 *
 * `npm run test:rate-limit` runs this and rate-limit-concurrent.mjs one after
 * the other; both read the server from PARTY_BASE_URL when no argument is given,
 * so `PARTY_BASE_URL=http://127.0.0.1:8787 npm run test:rate-limit` drives both.
 *
 * The allowances are the ones in config.ts; set JOIN_RATE_PER_MINUTE /
 * PREVIEW_RATE_PER_MINUTE on the server if you change them here.
 */
const BASE = (process.argv[2] || process.env.PARTY_BASE_URL || 'http://127.0.0.1:8787').replace(/\/$/, '');

// The defaults in config.ts. A run against a server started with different
// knobs should pass them on the command line: node test/rate-limit.mjs <base> <join> <preview>
const JOIN_LIMIT = Number.parseInt(process.argv[3] ?? '20', 10);
const PREVIEW_LIMIT = Number.parseInt(process.argv[4] ?? '12', 10);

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
  return { status: res.status, json, text };
}

async function get(path, ip) {
  const res = await fetch(`${BASE}${path}`, { headers: ip ? { 'CF-Connecting-IP': ip } : {} });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* non-JSON body */ }
  return { status: res.status, json, text };
}

function identity(name) {
  const suffix = Math.random().toString(16).slice(2, 10);
  return { userId: `user-${suffix}`, deviceId: `dev-${suffix}`, displayName: name };
}

/**
 * An address of this run's own, from the range reserved for documentation.
 *
 * Cloudflare sets CF-Connecting-IP itself, so this is a local-server trick:
 * `wrangler dev` passes the header through, which lets a run start from a clean
 * allowance without clearing the server's state first. Every request in a walk
 * has to share it, or the walk is measuring several addresses.
 */
// This script's own slice of 198.51.100.0/24, handed out one address at a
// time: `npm run test:rate-limit` runs all three scripts against one server,
// the create ceiling is per address, and a random draw inside a script can
// hand two phases the same address - which spends one phase's allowance on
// the other and fails a check for a reason that is not in the code.
let nextAddress = 1;
function address() {
  return `198.51.100.${nextAddress++}`;
}

async function firstRefusal(path, limit, attempt) {
  for (let i = 1; i <= limit + 1; i++) {
    const res = await attempt(path, i);
    if (res.status === 429) return { at: i, res };
  }
  return { at: 0, res: null };
}

async function main() {
  console.log(`TUNE-13 party server — per-address limits`);
  console.log(`server ${BASE}, join ${JOIN_LIMIT}/min, preview ${PREVIEW_LIMIT}/min\n`);

  const health = await get('/healthz');
  check('GET /healthz -> 200 {ok:true}', health.status === 200 && health.json?.ok === true, JSON.stringify(health.json));

  const created = await post('/api/parties', identity('Host'), address());
  check('a party exists to try the codes against', created.status === 201 && typeof created.json?.code === 'string',
    `status=${created.status}`);
  const code = created.json?.code;
  if (!code) {
    console.log('\nSTOPPED: no party, so there is nothing to join or preview.');
    process.exit(1);
  }

  console.log('\n[1] Joining');
  const joinAddress = address();
  const join = await firstRefusal(`/api/parties/${code}/join`, JOIN_LIMIT,
    (path, i) => post(path, identity(`Guest-${i}`), joinAddress));
  check(`the first ${JOIN_LIMIT} joins from one address are answered`,
    join.at === JOIN_LIMIT + 1 || join.at === 0,
    `refused at attempt ${join.at || 'never'}`);
  check(`join ${JOIN_LIMIT + 1} is refused with 429 join_rate_limited`,
    join.res !== null && join.res.status === 429 && join.res.json?.error === 'join_rate_limited',
    join.res ? `${join.res.status} ${join.res.text.trim()}` : 'never refused');

  console.log('\n[2] Previewing');
  const previewAddress = address();
  const preview = await firstRefusal(`/api/parties/${code}/preview`, PREVIEW_LIMIT,
    (path) => get(path, previewAddress));
  check(`the first ${PREVIEW_LIMIT} previews from one address are answered`,
    preview.at === PREVIEW_LIMIT + 1 || preview.at === 0,
    `refused at attempt ${preview.at || 'never'}`);
  check(`preview ${PREVIEW_LIMIT + 1} is refused with 429 preview_rate_limited`,
    preview.res !== null && preview.res.status === 429 && preview.res.json?.error === 'preview_rate_limited',
    preview.res ? `${preview.res.status} ${preview.res.text.trim()}` : 'never refused');

  console.log('\n[3] The two counters are separate');
  check('the preview allowance is the smaller one',
    PREVIEW_LIMIT < JOIN_LIMIT, `join ${JOIN_LIMIT}, preview ${PREVIEW_LIMIT}`);
  const joinAfterPreviews = await post(`/api/parties/${code}/join`, identity('Guest-after'), joinAddress);
  check('spending the preview allowance does not change what a join is told',
    joinAfterPreviews.status === 429 && joinAfterPreviews.json?.error === 'join_rate_limited',
    `${joinAfterPreviews.status} ${joinAfterPreviews.text.trim()}`);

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
