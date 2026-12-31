#!/usr/bin/env node
/**
 * The party server's public surface, tested from the outside.
 *
 * A party code is a shared secret, not a trust boundary: everyone in a party
 * has it, and anyone with it can be in the party. So nothing one member sends
 * may be able to make another member's phone do something that member did not
 * choose. Two fields broke that rule and are checked here:
 *
 *   [1] `avatarUrl` on a join, and `thumbnailUrl` on a track. Both are strings
 *       the server passed straight to the other clients, which load them into
 *       their image loader (ListenTogetherScreen.kt:1300, RemoteArtwork.kt:34).
 *       A member could therefore set their avatar to `http://10.0.0.5:8080/x.png`
 *       and every other member's device would fetch it: that reveals each of
 *       their public addresses to whoever set it, and probes their home network
 *       from their own phone.
 *
 *   [2] The invite page carries no Referrer-Policy, and its one outbound link
 *       is to github.com. The page's own URL is the party code, so every invite
 *       open handed the code to GitHub in a Referer header.
 *
 * The fix keeps a legitimate artwork URL and drops anything else, and adds the
 * two headers. What is asserted here is that both halves hold: the hostile
 * values are gone and the real ones survive, because a fix that simply dropped
 * every image would pass a test that only looked for the hostile case.
 *
 * One more thing is checked, because it is the same question about what the
 * server keeps: the per-address limiter used the client address itself as its
 * row key. The crash intake hashes that address instead, so this checks the
 * party server does too, by reading its SQLite with the server stopped.
 *
 * It starts and stops its own server, so it needs no arguments:
 *
 *   node test/party-surface.mjs
 */
import { spawn } from 'node:child_process';
import { DatabaseSync } from 'node:sqlite';
import http from 'node:http';
import net from 'node:net';
import { createHash } from 'node:crypto';
import { mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import WebSocket from 'ws';

const HERE = path.dirname(new URL(import.meta.url).pathname);
const PKG_DIR = path.resolve(HERE, '..');

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok });
  console.log(`  ${ok ? 'PASS' : 'FAIL'}  ${name}${detail === undefined ? '' : `\n          ${detail}`}`);
}

const agent = new http.Agent({ keepAlive: true, maxSockets: 64 });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** The addresses this run uses. Distinct, so one suite cannot spend another's allowance. */
let ipCounter = 0;
const HOSTILE_IP = '203.0.113.77';
function address() {
  ipCounter += 1;
  return `198.51.100.${ipCounter}`;
}

// ---------------------------------------------------------------- the server --

function freePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const { port } = srv.address();
      srv.close(() => resolve(port));
    });
  });
}

async function startServer(persistDir) {
  const port = await freePort();
  const args = ['wrangler', 'dev', '--port', String(port), '--persist-to', persistDir, '--log-level', 'warn'];
  const proc = spawn('npx', args, {
    cwd: PKG_DIR,
    detached: true,
    stdio: ['ignore', 'pipe', 'pipe'],
    env: { ...process.env, WRANGLER_SEND_METRICS: 'false', CI: '1' },
  });
  let log = '';
  proc.stdout.on('data', (c) => { log += c; });
  proc.stderr.on('data', (c) => { log += c; });

  const base = `http://127.0.0.1:${port}`;
  const deadline = Date.now() + 90_000;
  for (;;) {
    if (Date.now() > deadline) {
      await stopServer(proc);
      throw new Error(`server did not answer /healthz on ${base}\n${log.slice(-2000)}`);
    }
    try {
      const res = await fetch(`${base}/healthz`);
      if (res.ok) break;
    } catch { /* not up yet */ }
    await sleep(250);
  }
  return { base, proc };
}

async function stopServer(proc) {
  if (!proc || proc.exitCode !== null) return;
  const exited = new Promise((resolve) => proc.once('exit', resolve));
  try { process.kill(-proc.pid, 'SIGTERM'); } catch { /* already gone */ }
  const timer = setTimeout(() => {
    try { process.kill(-proc.pid, 'SIGKILL'); } catch { /* already gone */ }
  }, 10_000);
  await exited;
  clearTimeout(timer);
  await sleep(300);
}

function serviceDbPath(persistDir) {
  const dir = path.join(persistDir, 'v3', 'do', 'tune13-party-Service');
  const files = readdirSync(dir).filter((f) => f.endsWith('.sqlite') && !f.startsWith('metadata'));
  if (files.length !== 1) throw new Error(`expected one Service database in ${dir}, found ${files.join(', ')}`);
  return path.join(dir, files[0]);
}

// --------------------------------------------------------------- the requests --

function request(base, method, urlPath, body, ip, extraHeaders = {}) {
  const url = new URL(base + urlPath);
  const payload = body === undefined ? null : JSON.stringify(body);
  return new Promise((resolve, reject) => {
    const req = http.request(
      {
        hostname: url.hostname,
        port: url.port,
        path: url.pathname + url.search,
        method,
        agent,
        headers: {
          ...(payload === null
            ? {}
            : { 'content-type': 'application/json', 'content-length': Buffer.byteLength(payload) }),
          ...(ip ? { 'CF-Connecting-IP': ip } : {}),
          ...extraHeaders,
        },
      },
      (res) => {
        let text = '';
        res.setEncoding('utf8');
        res.on('data', (c) => { text += c; });
        res.on('end', () => {
          let json = null;
          try { json = JSON.parse(text); } catch { /* html or plain text */ }
          resolve({ status: res.statusCode, json, text, headers: res.headers });
        });
      },
    );
    req.on('error', reject);
    if (payload !== null) req.write(payload);
    req.end();
  });
}

const post = (base, p, body, ip) => request(base, 'POST', p, body, ip);
const get = (base, p, ip) => request(base, 'GET', p, undefined, ip);

function identity(name, extra = {}) {
  const suffix = Math.random().toString(16).slice(2, 10);
  return { userId: `user-${suffix}`, deviceId: `dev-${suffix}`, displayName: name, ...extra };
}

/** The artwork hosts the app itself loads from, which must survive. */
const REAL_ARTWORK = 'https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg';
const REAL_AVATAR = 'https://lh3.googleusercontent.com/a/AAcHTtdExample=s96-c';

/** Values a member could send to make somebody else's phone fetch a URL of their choosing. */
const HOSTILE = {
  plainHttp: 'http://10.0.0.5:8080/x.png',
  suffixTrick: 'https://i.ytimg.com.evil.example/x.png',
  trackingPixel: 'https://tracker.example/pixel.gif',
};

class Client {
  constructor(name, base) {
    this.name = name;
    this.base = base;
    this.frames = [];
  }

  async connect(code, token) {
    this.ws = new WebSocket(`${this.base.replace(/^http/, 'ws')}/ws/parties/${code}`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    this.ws.on('message', (data) => this.frames.push(JSON.parse(data.toString())));
    await new Promise((resolve, reject) => {
      this.ws.once('open', resolve);
      this.ws.once('error', reject);
    });
    return this;
  }

  mark() { return this.frames.length; }

  async waitFor(type, since = 0, timeout = 5000) {
    const started = Date.now();
    while (Date.now() - started < timeout) {
      const hit = this.frames.slice(since).find((f) => f.type === type);
      if (hit) return hit;
      await sleep(20);
    }
    throw new Error(`${this.name}: timed out waiting for a "${type}" frame`);
  }

  send(frame) { this.ws.send(JSON.stringify(frame)); }
  close() { try { this.ws.close(); } catch { /* already gone */ } }
}

/** The one `<script>` body of a page, exactly as the browser would hand it to a CSP check. */
function inlineScript(html) {
  const match = html.match(/<script>([\s\S]*?)<\/script>/);
  return match === null ? null : match[1];
}

function scriptHash(script) {
  return `sha256-${createHash('sha256').update(script, 'utf8').digest('base64')}`;
}

// --------------------------------------------------------------------- the run --

const persistDir = mkdtempSync(path.join(tmpdir(), 'tune13-surface-'));
let server = null;
let failed = 0;

try {
  server = await startServer(persistDir);
  const base = server.base;
  console.log(`TUNE-13 party server - public surface\nserver ${base}\n`);

  console.log('[1] A member cannot choose a URL another member\'s device fetches');
  const host = identity('Host', { avatarUrl: REAL_AVATAR });
  const created = await post(base, '/api/parties', host, address());
  if (created.status !== 201) throw new Error(`create failed: ${created.status} ${created.text}`);
  const code = created.json.code;
  const tokenA = created.json.token;

  const hostMember = created.json.party.members.find((m) => m.displayName === 'Host');
  check('a legitimate avatar URL is kept, so the feature still works',
    hostMember?.avatarUrl === REAL_AVATAR, `avatarUrl=${hostMember?.avatarUrl}`);

  const a = await new Client('A', base).connect(code, tokenA);
  await a.waitFor('welcome');

  const hostileJoins = [
    ['plain http on a private address', HOSTILE.plainHttp],
    ['a host that only ends in a trusted name', HOSTILE.suffixTrick],
    ['an unrelated tracking host', HOSTILE.trackingPixel],
  ];
  for (const [label, url] of hostileJoins) {
    const guest = identity(`Guest-${label}`, { avatarUrl: url });
    const joined = await post(base, `/api/parties/${code}/join`, guest, address());
    const member = joined.json?.party?.members?.find((m) => m.displayName === guest.displayName);
    check(`a join with ${label} is stored without the URL`,
      joined.status === 200 && !member?.avatarUrl, `sent ${url} -> avatarUrl=${JSON.stringify(member?.avatarUrl)}`);
  }

  const markB = a.mark();
  const hostileQueue = [
    { videoId: 'v1', title: 'Real', artist: 'Real', thumbnailUrl: REAL_ARTWORK, fromAutoplay: false },
    { videoId: 'v2', title: 'Http', artist: 'Http', thumbnailUrl: HOSTILE.plainHttp, fromAutoplay: false },
    { videoId: 'v3', title: 'Suffix', artist: 'Suffix', thumbnailUrl: HOSTILE.suffixTrick, fromAutoplay: false },
    { videoId: 'v4', title: 'None', artist: 'None', fromAutoplay: false },
  ];
  a.send({ type: 'control', action: 'setQueue', queue: hostileQueue, queueIndex: 0 });
  const queue = await a.waitFor('queue', markB);
  const items = queue.queue.items;
  check('a legitimate track artwork survives the queue',
    items[0]?.thumbnailUrl === REAL_ARTWORK, `items[0].thumbnailUrl=${items[0]?.thumbnailUrl}`);
  check('a track artwork of plain http is dropped before it reaches the queue',
    items[1] !== undefined && items[1].thumbnailUrl === undefined, `items[1].thumbnailUrl=${JSON.stringify(items[1]?.thumbnailUrl)}`);
  check('a track artwork on a look-alike host is dropped too',
    items[2] !== undefined && items[2].thumbnailUrl === undefined, `items[2].thumbnailUrl=${JSON.stringify(items[2]?.thumbnailUrl)}`);
  check('a track with no artwork is untouched, which is what the client falls back from',
    items[3] !== undefined && items[3].thumbnailUrl === undefined, `items[3].thumbnailUrl=${JSON.stringify(items[3]?.thumbnailUrl)}`);

  const markTrack = a.mark();
  a.send({
    type: 'control',
    action: 'setTrack',
    track: { videoId: 'v9', title: 'Now playing', artist: 'Now playing', thumbnailUrl: REAL_ARTWORK, fromAutoplay: false },
  });
  const state = await a.waitFor('state', markTrack);
  check('the track that is playing carries the real artwork',
    state.playback.track?.thumbnailUrl === REAL_ARTWORK,
    `playback.track.thumbnailUrl=${state.playback.track?.thumbnailUrl}`);

  const markHostileTrack = a.mark();
  a.send({
    type: 'control',
    action: 'setTrack',
    track: { videoId: 'v10', title: 'Hostile', artist: 'Hostile', thumbnailUrl: HOSTILE.plainHttp, fromAutoplay: false },
  });
  const hostileState = await a.waitFor('state', markHostileTrack);
  check('a track set with a hostile artwork plays without one',
    hostileState.playback.track?.videoId === 'v10' && hostileState.playback.track?.thumbnailUrl === undefined,
    `videoId=${hostileState.playback.track?.videoId} thumbnailUrl=${JSON.stringify(hostileState.playback.track?.thumbnailUrl)}`);

  console.log('\n[2] The invite page does not hand the party code to the site it links to');
  const invite = await get(base, `/invite/${code}`, address());
  const script = inlineScript(invite.text);
  const expectedHash = script === null ? null : scriptHash(script);
  const csp = invite.headers['content-security-policy'] ?? '';
  check('the invite page answers 200', invite.status === 200, `status=${invite.status}`);
  check('it sends Referrer-Policy: no-referrer',
    (invite.headers['referrer-policy'] ?? '') === 'no-referrer',
    `referrer-policy=${JSON.stringify(invite.headers['referrer-policy'])}`);
  check('it sends X-Content-Type-Options: nosniff',
    (invite.headers['x-content-type-options'] ?? '') === 'nosniff',
    `x-content-type-options=${JSON.stringify(invite.headers['x-content-type-options'])}`);
  check('its CSP allows no script but the page\'s own, by hash',
    script !== null && csp.includes(`script-src '${expectedHash}'`),
    `expected script-src '${expectedHash}' in ${JSON.stringify(csp)}`);
  check('its CSP allows no connection and no framing',
    csp.includes("default-src 'none'") && csp.includes("frame-ancestors 'none'") && csp.includes("form-action 'none'"),
    JSON.stringify(csp));

  const miss = await get(base, '/invite/ZZZZZZ', address());
  check('the "party not found" page carries the same two headers',
    miss.status === 404
      && (miss.headers['referrer-policy'] ?? '') === 'no-referrer'
      && (miss.headers['content-security-policy'] ?? '').includes("default-src 'none'"),
    `status=${miss.status} referrer-policy=${JSON.stringify(miss.headers['referrer-policy'])}`);

  console.log('\n[3] The per-address limiter does not keep the address');
  // A preview from one known address, so its row is in the table when the server stops.
  const preview = await get(base, `/api/parties/${code}/preview`, HOSTILE_IP);
  check('the preview from that address was answered', preview.status === 200, `status=${preview.status}`);

  await stopServer(server.proc);
  server = null;

  const db = new DatabaseSync(serviceDbPath(persistDir), { readOnly: true });
  let rows = [];
  try {
    rows = db.prepare('SELECT key FROM rate_window').all();
  } finally {
    db.close();
  }
  const keys = rows.map((r) => r.key);
  check('the limiter wrote rows for the requests it counted', keys.length > 0, `${keys.length} rows`);
  check('no row key contains the client address it counted',
    keys.every((k) => !k.includes(HOSTILE_IP) && !k.includes('198.51.100.') && !k.includes('127.0.0.1')),
    keys.slice(0, 6).join(', '));
  check('every row key is a prefix and a hash, the way the crash intake counts',
    keys.every((k) => /^[a-z]{2,3}:[0-9a-f]{16}$/.test(k)),
    keys.slice(0, 6).join(', '));

  // The stored bytes are what a backup or a stray copy would contain, so they
  // are checked too: a key that is hashed but also written in the clear would
  // pass the two checks above and still be a leak.
  const dbDir = path.dirname(serviceDbPath(persistDir));
  const stored = readdirSync(dbDir).map((f) => readFileSync(path.join(dbDir, f)));
  const storedBytes = stored.reduce((n, b) => n + b.length, 0);
  check('no file the object wrote contains the address',
    stored.every((bytes) => !bytes.includes(Buffer.from(HOSTILE_IP, 'utf8'))),
    `searched ${stored.length} files, ${storedBytes} bytes, for ${HOSTILE_IP}`);
} catch (error) {
  console.error(`\n-- the suite could not finish: ${error?.stack ?? error}`);
  failed = 1;
} finally {
  if (server !== null) await stopServer(server.proc);
  rmSync(persistDir, { recursive: true, force: true });
}

const bad = results.filter((r) => !r.ok).length;
console.log(`\n${results.length - bad}/${results.length} checks passed`);
if (bad > 0 || failed !== 0) {
  console.error(`-- ${bad} check(s) failed`);
  process.exit(1);
}
console.log('-- the party server\'s public surface holds');
