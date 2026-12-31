/**
 * The one service-wide Durable Object: everything the Go server kept in
 * process-wide memory that does not belong to a single room.
 *
 * - the per-IP create, join and preview limiters
 * - the service-wide party count (MAX_PARTIES)
 * - the open-app presence counter behind /api/presence and /api/stats/live
 *
 * Every caller treats this as best-effort: if it fails, creates are allowed
 * rather than refused, because a backup party server that cannot be reached
 * because its bookkeeper is down is worse than one that is briefly over its
 * own soft limits.
 */
import { hashAddress } from './address';
import { nowMs } from './clock';
import { readConfig, type Config, type Env } from './config';

type PartyEntry = { createdAtMs: number; members: number };
type PresenceEntry = { lastMs: number; platform: string };

/**
 * How often the per-address table is swept.
 *
 * One window: a row whose window has passed is worth no more than an absent
 * one, so nothing is lost by leaving it for up to a window. The Go limiter
 * sweeps about once a second; here every DELETE is a row written on a billed
 * object, so the sweep runs on the request path at most once a window, and the
 * ceiling below is what bounds the table in between.
 */
const SWEEP_INTERVAL_MS = 60_000;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } });
}

export class Service implements DurableObject {
  private ctx: DurableObjectState;
  private env: Env;
  private cfg: Config;
  private lastSweepMs = 0;

  constructor(ctx: DurableObjectState, env: Env) {
    this.ctx = ctx;
    this.env = env;
    this.cfg = readConfig(env);
    // The per-address counters, in a table of their own rather than in the
    // key-value API, because a count has to be decided by one statement: see
    // allow(). Created here so every instance has it before the first request.
    // window_ms is per row so the sweep can tell which rows are still inside
    // their window without knowing which caller wrote them.
    ctx.storage.sql.exec(
      `CREATE TABLE IF NOT EXISTS rate_window (
         key TEXT PRIMARY KEY,
         started_ms INTEGER NOT NULL,
         count INTEGER NOT NULL,
         window_ms INTEGER NOT NULL DEFAULT 60000
       )`,
    );
    // A table created before window_ms existed. Every window in this object is
    // one minute, so the default is the right answer for the rows already in it.
    const columns = ctx.storage.sql
      .exec<{ name: string }>(`SELECT name FROM pragma_table_info('rate_window')`)
      .toArray();
    if (!columns.some((column) => column.name === 'window_ms')) {
      ctx.storage.sql.exec(`ALTER TABLE rate_window ADD COLUMN window_ms INTEGER NOT NULL DEFAULT 60000`);
    }
  }

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    switch (url.pathname) {
      // What /healthz asks to find out whether this object is there at all.
      // Deliberately touches no storage: a health check should not be the
      // reason the counters are read.
      case '/__ping':
        return json({ ok: true });
      case '/__create-check':
        return this.createCheck(request);
      case '/__join-check':
        return this.rateCheck(request, 'jl:', this.cfg.joinRatePerMinute);
      case '/__preview-check':
        return this.rateCheck(request, 'pl:', this.cfg.previewRatePerMinute);
      case '/__invite-check':
        return this.rateCheck(request, 'il:', this.cfg.inviteRatePerMinute);
      case '/__party':
        return this.noteParty(request);
      case '/__presence':
        return this.presence(request);
      case '/__presence-stats':
        return json(await this.presenceStats());
      case '/__parties':
        return json(await this.partyTotals());
      default:
        return json({ error: 'not_found' }, 404);
    }
  }

  // ------------------------------------------------------------ create gate --

  private async createCheck(request: Request): Promise<Response> {
    const body = (await request.json()) as { ip?: string };
    const ip = typeof body.ip === 'string' && body.ip !== '' ? body.ip : 'unknown';

    // Same order as the Go handler: the per-IP ceiling first, then the
    // service-wide room ceiling.
    const allowed = await this.allow(`rl:${await hashAddress(ip)}`, 60_000, this.cfg.createRatePerMinute);
    if (!allowed) return json({ allow: false, reason: 'rate' });

    if (this.cfg.maxParties > 0) {
      const totals = await this.partyTotals();
      if (totals.parties >= this.cfg.maxParties) return json({ allow: false, reason: 'full' });
    }
    return json({ allow: true, reason: '' });
  }

  /**
   * The per-address gate for joining and for previewing a party.
   *
   * Both answer "is there a party behind this code", and a six-character code
   * over 31 symbols is 887 million combinations - only a barrier if trying them
   * costs something. Separate prefixes keep the two counters apart, so a burst
   * of lookups cannot spend the joins of somebody who is actually joining.
   */
  private async rateCheck(request: Request, prefix: string, limit: number): Promise<Response> {
    const body = (await request.json()) as { ip?: string };
    const ip = typeof body.ip === 'string' && body.ip !== '' ? body.ip : 'unknown';
    // The row is keyed by a hash of the address, so the table can count a
    // flood without keeping who was in it: see src/address.ts.
    return json({ allow: await this.allow(`${prefix}${await hashAddress(ip)}`, 60_000, limit) });
  }

  /**
   * Sliding-window counter in one row per key, as ipRateLimiter does.
   *
   * One SQL statement, on purpose. This used to read the row, decide, and then
   * write the count back, which is two storage operations with a decision
   * between them; Durable Objects are single-threaded but a request can still
   * be interleaved at an await, and a burst of eight simultaneous joins was
   * measured spending one count between them. That is a limiter that lets
   * through however many requests happen to arrive together, which is exactly
   * the shape of an attack it is meant to stop.
   *
   * Here the window reset, the increment and the value the caller is judged on
   * all happen inside SQLite in the same statement, so the count a request is
   * allowed against is the count that includes it. test/rate-limit-concurrent.mjs
   * holds this down: it fires three times each allowance at once from one
   * address and requires exactly the allowance to be answered.
   *
   * The same statement also holds the table to RATE_LIMIT_MAX_ENTRIES, because
   * a row is only ever rewritten by the address that owns it: an address that
   * asks once and never returns would otherwise leave its row behind for good
   * and the table would grow with every address the object has ever seen. Two
   * rules, both inside the one statement so neither can be raced:
   *
   * - A row whose window has passed is removed by [sweep], at most once a
   *   window. That cannot change any decision: allow() resets such a row to a
   *   count of one on the next request anyway, so the row is already worth
   *   what an absent row is worth.
   * - A key that is not in the table and would take it past the ceiling is
   *   refused rather than added, and refused is what an address over its
   *   allowance gets too: the same 429, because the address is asking for more
   *   than the table can hold a place for. A key already in the table is
   *   always served, so the ceiling never shortens somebody's live allowance.
   *   The Go limiter answers the same way at its own maxKeys.
   */
  private async allow(key: string, windowMs: number, limit: number): Promise<boolean> {
    if (limit <= 0) return true;
    const now = nowMs();
    this.sweep(now);
    // Zero or less means no ceiling, which is a ceiling no table can reach.
    const cap = this.cfg.rateLimitMaxEntries > 0 ? this.cfg.rateLimitMaxEntries : Number.MAX_SAFE_INTEGER;
    const rows = this.ctx.storage.sql
      .exec<{ count: number }>(
        `INSERT INTO rate_window (key, started_ms, count, window_ms)
         SELECT ?, ?, 1, ?
         WHERE EXISTS (SELECT 1 FROM rate_window WHERE key = ?)
            OR (SELECT COUNT(*) FROM rate_window WHERE ? - started_ms < window_ms) < ?
         ON CONFLICT(key) DO UPDATE SET
           count = CASE WHEN ? - rate_window.started_ms >= rate_window.window_ms THEN 1 ELSE rate_window.count + 1 END,
           started_ms = CASE WHEN ? - rate_window.started_ms >= rate_window.window_ms THEN ? ELSE rate_window.started_ms END
         RETURNING count`,
        key,
        now,
        windowMs,
        key,
        now,
        cap,
        now,
        now,
        now,
      )
      .toArray();
    // No row came back: the table is at its ceiling and this address is not in
    // it. Nothing was written, which is the point.
    if (rows.length === 0) return false;
    return rows[0].count <= limit;
  }

  /**
   * Removes the rows whose window has passed, at most once a window.
   *
   * The condition is the same arithmetic allow() resets a row on, so a row is
   * only ever removed once it would have been reset to one anyway. lastSweepMs
   * lives on the instance: a fresh one sweeps on its first request, which is
   * also the first moment it could have written a row.
   */
  private sweep(now: number): void {
    if (this.lastSweepMs !== 0 && now - this.lastSweepMs < SWEEP_INTERVAL_MS) return;
    this.lastSweepMs = now;
    this.ctx.storage.sql.exec(`DELETE FROM rate_window WHERE ? - started_ms >= window_ms`, now);
  }

  // ---------------------------------------------------------- party bookkeeping --

  private async noteParty(request: Request): Promise<Response> {
    const body = (await request.json()) as { code?: string; members?: number; createdAtMs?: number };
    const code = typeof body.code === 'string' ? body.code : '';
    if (code === '') return json({ ok: false });
    const members = typeof body.members === 'number' ? body.members : 0;
    if (members <= 0) {
      await this.ctx.storage.delete(`code:${code}`);
      return json({ ok: true });
    }
    const createdAtMs = typeof body.createdAtMs === 'number' && body.createdAtMs > 0 ? body.createdAtMs : nowMs();
    await this.ctx.storage.put(`code:${code}`, { createdAtMs, members } satisfies PartyEntry);
    return json({ ok: true });
  }

  private async partyTotals(): Promise<{ parties: number; members: number }> {
    const all = await this.ctx.storage.list<PartyEntry>({ prefix: 'code:' });
    const now = nowMs();
    let parties = 0;
    let members = 0;
    for (const [key, entry] of all) {
      if (!entry || entry.members <= 0 || now - entry.createdAtMs > this.cfg.partyMaxAgeMs) {
        await this.ctx.storage.delete(key);
        continue;
      }
      parties++;
      members += entry.members;
    }
    return { parties, members };
  }

  // ----------------------------------------------------------------- presence --

  private async presence(request: Request): Promise<Response> {
    const body = (await request.json()) as { id?: string; platform?: string; open?: boolean; ip?: string };
    const id = typeof body.id === 'string' ? body.id : '';
    const platform = typeof body.platform === 'string' ? body.platform : '';
    const ip = typeof body.ip === 'string' && body.ip !== '' ? body.ip : 'unknown';

    const allowed = await this.allow(`prl:${await hashAddress(ip)}`, 60_000, this.cfg.presencePingsPerMinute);
    if (!allowed) return json({ error: 'rate_limited' }, 429);

    if (body.open === true) {
      const existing = await this.ctx.storage.get<PresenceEntry>(`p:${id}`);
      if (!existing) {
        const all = await this.ctx.storage.list<PresenceEntry>({ prefix: 'p:' });
        if (this.cfg.presenceMaxEntries > 0 && all.size >= this.cfg.presenceMaxEntries) {
          // Capped in memory rather than grown without bound, as the Go tracker does.
          return json({ intervalSec: this.cfg.presenceIntervalSec });
        }
      }
      await this.ctx.storage.put(`p:${id}`, { lastMs: nowMs(), platform } satisfies PresenceEntry);
    } else {
      await this.ctx.storage.delete(`p:${id}`);
    }
    return json({ intervalSec: this.cfg.presenceIntervalSec });
  }

  private async presenceStats(): Promise<{
    online: number;
    android: number;
    pc: number;
    browser: number;
    updatedAt: number;
  }> {
    const now = nowMs();
    const cutoff = now - (this.cfg.presenceIntervalSec + this.cfg.presenceGraceSec) * 1000;
    const all = await this.ctx.storage.list<PresenceEntry>({ prefix: 'p:' });
    let android = 0;
    let pc = 0;
    let browser = 0;
    for (const [key, entry] of all) {
      if (!entry || entry.lastMs < cutoff) {
        await this.ctx.storage.delete(key);
        continue;
      }
      if (entry.platform === 'android') android++;
      else if (entry.platform === 'pc') pc++;
      else if (entry.platform === 'browser') browser++;
    }
    return { online: android + pc + browser, android, pc, browser, updatedAt: now };
  }
}
