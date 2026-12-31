#!/usr/bin/env node
/**
 * The limiter's table, rather than the limit it enforces.
 *
 * [rate-limit.mjs] and [rate-limit-concurrent.mjs] prove the allowance is
 * counted and that it is counted once. Neither says anything about the row
 * after its window has passed: the counters live in `rate_window`, one row per
 * address, and a row is only ever touched again when the same address comes
 * back. An address that asks once and never returns leaves its row behind, and
 * nothing in the server removes it, so the table grows with every address the
 * server has ever seen.
 *
 * Three things are checked here, each with the server started by this script on
 * its own port and its own persistence directory, so the object's SQLite can be
 * read between phases:
 *
 *   [1] a row whose window has passed is removed by the next request, and a row
 *       that is still inside its window is not;
 *   [2] the table never holds more live rows than RATE_LIMIT_MAX_ENTRIES, and
 *       the addresses that are in it keep their allowance while the table is
 *       full;
 *   [3] the allowance is still exactly the allowance under a simultaneous
 *       burst with the cap in the same statement, so bounding the table did not
 *       hand back the read-modify-write that allow() was changed to remove.
 *
 * What "the check must fail before the change" looked like: with the server as
 * it was, phase [1] found all nine rows still present after the eight aged ones
 * had left their window, and phase [2] found twelve rows with the cap set to
 * five. Both are reported, not silently skipped, so a run against an unfixed
 * tree fails loudly.
 *
 * Run it on its own; it starts and stops the server itself:
 *
 *   node test/rate-window-table.mjs
 */
import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { DatabaseSync } from 'node:sqlite';
import http from 'node:http';
import net from 'node:net';
import { mkdtempSync, readdirSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';

const HERE = path.dirname(new URL(import.meta.url).pathname);
const PKG_DIR = path.resolve(HERE, '..');
const JOIN_LIMIT = 20;
const PREVIEW_LIMIT = 12;
const WINDOW_MS = 60_000;

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok });
  console.log(`  ${ok ? 'PASS' : 'FAIL'}  ${name}${detail === undefined ? '' : `\n          ${detail}`}`);
}

const agent = new http.Agent({ keepAlive: true, maxSockets: 256 });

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

/** Starts `wrangler dev` on its own port and persistence dir, and waits for /healthz. */
async function startServer(persistDir, vars = {}) {
  const port = await freePort();
  const args = ['wrangler', 'dev', '--port', String(port), '--persist-to', persistDir, '--log-level', 'warn'];
  for (const [k, v] of Object.entries(vars)) args.push('--var', `${k}:${v}`);
  const proc = spawn('npx', args, {
    cwd: PKG_DIR,
    detached: true, // so the whole group, workerd included, can be stopped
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
      stopServer(proc);
      throw new Error(`server did not answer /healthz on ${base}\n${log.slice(-2000)}`);
    }
    try {
      const res = await fetch(`${base}/healthz`);
      if (res.ok) break;
    } catch { /* not up yet */ }
    await new Promise((r) => setTimeout(r, 250));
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
  // workerd writes its WAL on the way out; give the file a moment to settle.
  await new Promise((r) => setTimeout(r, 300));
}

/** The Service object's SQLite file, inside the persistence directory. */
function serviceDbPath(persistDir) {
  const dir = path.join(persistDir, 'v3', 'do', 'tune13-party-Service');
  const files = readdirSync(dir).filter((f) => f.endsWith('.sqlite') && !f.startsWith('metadata'));
  if (files.length !== 1) throw new Error(`expected one Service database in ${dir}, found ${files.join(', ')}`);
  return path.join(dir, files[0]);
}

/** Every row of rate_window, read with the server stopped. */
function readRows(persistDir) {
  const db = new DatabaseSync(serviceDbPath(persistDir));
  try {
    // The per-row window is part of the change this script checks for. A tree
    // without it still has rows to count, and counting them is how the missing
    // cleanup shows, so the column is read when it is there and assumed to be
    // the one window every caller uses when it is not.
    const columns = db.prepare(`SELECT name FROM pragma_table_info('rate_window')`).all().map((c) => c.name);
    const window = columns.includes('window_ms') ? 'window_ms' : `${WINDOW_MS} AS window_ms`;
    return db.prepare(`SELECT key, started_ms, count, ${window} FROM rate_window ORDER BY key`).all();
  } finally {
    db.close();
  }
}

/** Ages every stored row by [byMs], so a window can be left without waiting for it. */
function ageRows(persistDir, byMs) {
  const db = new DatabaseSync(serviceDbPath(persistDir));
  try {
    const before = db.prepare('SELECT COUNT(*) AS n FROM rate_window').get().n;
    db.prepare('UPDATE rate_window SET started_ms = started_ms - ?').run(byMs);
    return before;
  } finally {
    db.close();
  }
}

// --------------------------------------------------------------- the requests --

function request(base, method, urlPath, body, ip) {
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
        },
      },
      (res) => {
        let text = '';
        res.setEncoding('utf8');
        res.on('data', (c) => { text += c; });
        res.on('end', () => {
          let json = null;
          try { json = JSON.parse(text); } catch { /* non-JSON body */ }
          resolve({ status: res.statusCode, json, text });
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

function identity(name) {
  const suffix = Math.random().toString(16).slice(2, 10);
  return { userId: `user-${suffix}`, deviceId: `dev-${suffix}`, displayName: name };
}

/**
 * The row key the server writes for an address.
 *
 * The table is keyed by a hash of the address rather than the address itself
 * (src/address.ts), so a check that wants to find one particular caller's row
 * has to compute the same key. Eight bytes of SHA-256, hex - the same shape the
 * crash intake uses.
 */
function keyFor(prefix, ip) {
  return `${prefix}:${createHash('sha256').update(ip, 'utf8').digest('hex').slice(0, 16)}`;
}

let ipCounter = 0;
function address() {
  ipCounter++;
  return `198.51.100.${ipCounter}`;
}

async function burst(count, attempt) {
  const responses = await Promise.all(Array.from({ length: count }, (_, i) => attempt(i)));
  return {
    allowed: responses.filter((r) => r.status !== 429).length,
    limited: responses.filter((r) => r.status === 429).length,
    responses,
  };
}

// ------------------------------------------------------------------- phases --

async function main() {
  console.log('TUNE-13 party server — the rate_window table itself\n');

  const scratch = mkdtempSync(path.join(tmpdir(), 'tune13-rate-window-'));
  const dirs = {
    window: path.join(scratch, 'window'),
    cap: path.join(scratch, 'cap'),
    burst: path.join(scratch, 'burst'),
    ceiling: path.join(scratch, 'ceiling'),
  };

  try {
    // [1] A row outlives its window, and the next request has to remove it.
    console.log('[1] Rows whose window has passed');
    {
      const first = await startServer(dirs.window);
      const aged = Array.from({ length: 8 }, () => address());
      for (const ip of aged) {
        const res = await post(first.base, '/api/parties', identity('Host'), ip);
        check(`POST /api/parties from ${ip} -> 201`, res.status === 201, `status=${res.status}`);
      }
      await stopServer(first.proc);

      const stored = readRows(dirs.window);
      check('each address that asked has a row of its own', stored.length === 8,
        `${stored.length} rows: ${stored.map((r) => r.key).join(', ')}`);

      // The eight rows are moved a window into the past; nothing else changes.
      const agedCount = ageRows(dirs.window, WINDOW_MS + 5_000);
      check('the eight rows were aged past their window', agedCount === 8, `${agedCount} rows aged`);

      const second = await startServer(dirs.window);
      const freshIp = address();
      const fresh = await get(second.base, '/api/parties/AAAAAA/preview', freshIp);
      check('one request from a new address is answered', fresh.status !== 429, `status=${fresh.status}`);
      await stopServer(second.proc);

      const after = readRows(dirs.window);
      check('the aged rows are gone and only the new address remains', after.length === 1,
        after.length === 1
          ? `1 row: ${after[0].key}`
          : `${after.length} rows, ${after.length - 1} of them out of their window: ` +
            after.filter((r) => Date.now() - r.started_ms > WINDOW_MS).map((r) => r.key).join(', '));
      check('the row that remains is the address that just asked', after.length === 1 && after[0].key === keyFor('pl', freshIp),
        `expected ${keyFor('pl', freshIp)}, found ${after.map((r) => r.key).join(', ')}`);
    }

    // [2] A real ceiling on stored rows, and the addresses inside it keep their allowance.
    console.log('\n[2] The ceiling on stored rows (RATE_LIMIT_MAX_ENTRIES=5)');
    {
      const CAP = 5;
      const server = await startServer(dirs.cap, { RATE_LIMIT_MAX_ENTRIES: String(CAP) });

      // The address that gets in first spends its whole allowance before the
      // table fills, so its row is live and must stay live while it fills.
      const incumbent = address();
      const spent = await burst(JOIN_LIMIT + 5, () =>
        post(server.base, '/api/parties/AAAAAA/join', identity('Guest'), incumbent));
      check(`the first address spends exactly ${JOIN_LIMIT} joins`, spent.allowed === JOIN_LIMIT,
        `answered ${spent.allowed}, refused ${spent.limited}`);

      const addresses = Array.from({ length: 12 }, () => address());
      for (const ip of addresses) await post(server.base, '/api/parties', identity('Host'), ip);

      const again = await post(server.base, '/api/parties/AAAAAA/join', identity('Guest'), incumbent);
      check('the address already in the table is still held to its allowance when the table is full',
        again.status === 429, `status=${again.status}`);

      await stopServer(server.proc);
      const rows = readRows(dirs.cap);
      check(`the table holds at most ${CAP} rows`, rows.length <= CAP,
        rows.length <= CAP ? `${rows.length} rows` : `${rows.length} rows — the ceiling is not applied`);
      check('the rows kept are the ones that arrived first, the live one among them',
        rows.length === CAP && rows.some((r) => r.key === keyFor('jl', incumbent)),
        `expected ${keyFor('jl', incumbent)} among ${rows.map((r) => r.key).join(', ')}`);
    }

    // [3] The allowance is still exactly the allowance with the ceiling in the statement.
    console.log('\n[3] The counter under a simultaneous burst');
    {
      const server = await startServer(dirs.burst);
      const created = await post(server.base, '/api/parties', identity('Host'), address());
      const code = created.json?.code;
      check('a party exists to join', created.status === 201 && typeof code === 'string', `status=${created.status}`);
      if (!code) throw new Error('no party, so the join gate cannot be exercised');

      const joinIp = address();
      const joins = await burst(JOIN_LIMIT * 3, (i) =>
        post(server.base, `/api/parties/${code}/join`, identity(`Guest-${i}`), joinIp));
      check(`exactly ${JOIN_LIMIT} of ${JOIN_LIMIT * 3} simultaneous joins are answered`,
        joins.allowed === JOIN_LIMIT,
        `answered ${joins.allowed}, refused ${joins.limited}` +
          (joins.allowed > JOIN_LIMIT ? ` — overshot by ${joins.allowed - JOIN_LIMIT}` : ''));
      await stopServer(server.proc);
    }

    // [4] With the ceiling reached, a new address is refused and the counter it
    //     sits beside is untouched — and a restart does not reset either.
    console.log('\n[4] The ceiling reached, and a restart');
    {
      const server = await startServer(dirs.ceiling, { RATE_LIMIT_MAX_ENTRIES: '1' });
      const incumbent = address();
      const spent = await burst(JOIN_LIMIT, () => post(server.base, '/api/parties/AAAAAA/join', identity('Guest'), incumbent));
      check(`the only address in the table spends exactly ${JOIN_LIMIT} joins`, spent.allowed === JOIN_LIMIT,
        `answered ${spent.allowed}, refused ${spent.limited}`);

      const newcomer = address();
      const blocked = await burst(5, () => post(server.base, '/api/parties/AAAAAA/join', identity('Guest'), newcomer));
      check('an address that does not fit in the table is refused, not stored', blocked.allowed === 0,
        `answered ${blocked.allowed}, refused ${blocked.limited}`);

      const incumbentAgain = await post(server.base, '/api/parties/AAAAAA/join', identity('Guest'), incumbent);
      check('the address that is in the table is still refused past its allowance', incumbentAgain.status === 429,
        `status=${incumbentAgain.status}`);
      await stopServer(server.proc);

      const rows = readRows(dirs.ceiling);
      check('the table still holds one row', rows.length === 1, `${rows.length} rows: ${rows.map((r) => r.key).join(', ')}`);

      // A restart is a fresh instance, which sweeps before it decides anything.
      // The incumbent's window is still open, so its count has to survive.
      const restarted = await startServer(dirs.ceiling, { RATE_LIMIT_MAX_ENTRIES: '1' });
      const afterRestart = await post(restarted.base, '/api/parties/AAAAAA/join', identity('Guest'), incumbent);
      check('a row still inside its window survives the sweep', afterRestart.status === 429,
        `status=${afterRestart.status}`);
      await stopServer(restarted.proc);
    }
    // [5] A table written before window_ms existed is upgraded in place.
    //     This change ships to a table that already has rows in it, so the
    //     upgrade has to keep their counts, not start them over.
    console.log('\n[5] A table written before window_ms existed');
    {
      const db = new DatabaseSync(serviceDbPath(dirs.window));
      try {
        db.exec('ALTER TABLE rate_window DROP COLUMN window_ms');
        db.prepare('UPDATE rate_window SET count = 7').run();
      } finally {
        db.close();
      }

      const server = await startServer(dirs.window);
      const sameAddress = await get(server.base, '/api/parties/AAAAAA/preview', '198.51.100.9');
      check('a request against the old table is answered, not refused', sameAddress.status !== 429,
        `status=${sameAddress.status}`);
      await stopServer(server.proc);

      const rows = readRows(dirs.window);
      check('the column is back and the row kept its count',
        rows.length === 1 && rows[0].count === 8 && rows[0].window_ms === WINDOW_MS,
        rows.map((r) => `${r.key} count=${r.count} window_ms=${r.window_ms}`).join(', '));
    }
  } finally {
    agent.destroy();
    rmSync(scratch, { recursive: true, force: true });
  }

  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} passed`);
  if (failed.length) {
    console.log(`FAILED: ${failed.map((r) => r.name).join(' | ')}`);
    process.exit(1);
  }
}

main().catch((err) => {
  console.error(err);
  agent.destroy();
  process.exit(1);
});
