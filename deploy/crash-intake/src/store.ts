import type { Report } from "./validate";

/**
 * One Durable Object holds every report.
 *
 * Why one object rather than a database: a crash report arrives a handful of
 * times a day, and one SQLite-backed object needs nothing created by hand - no
 * database id, no namespace id, no bucket - so the deploy stays a push to main.
 * The cost of that choice is that writes queue behind each other, which at this
 * volume is invisible.
 *
 * Everything that must be true of the store lives here: the per-address
 * allowance, the daily ceiling, the retention sweep and the row cap. The
 * Worker in index.ts decides what a request is allowed to say; this object
 * decides what is kept.
 */

export interface Limits {
  ratePerMinute: number;
  maxPerDay: number;
  rateMaxEntries: number;
  retentionDays: number;
  maxReports: number;
}

interface RateRow {
  count: number;
  window: number;
}

const MINUTE = 60_000;
const DAY = 86_400_000;

export class CrashStore {
  private readonly sql: SqlStorage;

  constructor(state: DurableObjectState) {
    this.sql = state.storage.sql;
    this.sql.exec(`CREATE TABLE IF NOT EXISTS reports (
      id TEXT PRIMARY KEY,
      received_at INTEGER NOT NULL,
      occurred_at TEXT NOT NULL,
      app_version TEXT NOT NULL,
      version_code INTEGER NOT NULL,
      device TEXT NOT NULL,
      os_version TEXT NOT NULL,
      locale TEXT NOT NULL,
      screen TEXT NOT NULL,
      stack TEXT NOT NULL,
      breadcrumbs TEXT NOT NULL,
      address TEXT NOT NULL
    )`);
    this.sql.exec(`CREATE INDEX IF NOT EXISTS reports_received ON reports (received_at)`);
    this.sql.exec(`CREATE TABLE IF NOT EXISTS allowance (
      bucket TEXT PRIMARY KEY,
      window INTEGER NOT NULL,
      count INTEGER NOT NULL
    )`);
  }

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === "/ingest") return this.ingest(request);
    if (url.pathname === "/list") return this.list(url);
    if (url.pathname === "/report") return this.one(url);
    return answer({ error: "not found" }, 404);
  }

  private async ingest(request: Request): Promise<Response> {
    const body = (await request.json()) as {
      report: Report;
      address: string;
      limits: Limits;
    };
    const { report, address, limits } = body;
    const now = Date.now();

    const allowance = this.allowance("address:" + address, now, limits.ratePerMinute, limits.rateMaxEntries);
    if (allowance !== null) return allowance;
    const daily = this.allowance("day", now, limits.maxPerDay, limits.rateMaxEntries, DAY);
    if (daily !== null) return daily;

    const id = `${new Date(now).toISOString()}-${crypto.randomUUID()}`;
    this.sql.exec(
      `INSERT INTO reports (id, received_at, occurred_at, app_version, version_code, device, os_version, locale, screen, stack, breadcrumbs, address)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      id,
      now,
      report.occurredAt,
      report.appVersion,
      report.versionCode,
      report.device,
      report.osVersion,
      report.locale,
      report.screen,
      report.stack,
      JSON.stringify(report.breadcrumbs),
      address,
    );

    this.sweep(now, limits);
    return answer({ ok: true, id }, 200);
  }

  /**
   * Counts one use of a bucket. Returns a refusal when the bucket is spent,
   * and null when the request may go ahead.
   *
   * The read and the write are one exec each inside a single-threaded object,
   * so two requests that arrive together cannot both see the same count - the
   * overshoot the party server's limiter had to work for comes free here.
   */
  private allowance(bucket: string, now: number, limit: number, maxEntries: number, span = MINUTE): Response | null {
    const window = Math.floor(now / span);
    const rows = this.sql.exec(`SELECT count, window FROM allowance WHERE bucket = ?`, bucket).toArray() as unknown as RateRow[];
    const row = rows[0];
    if (!row) {
      const live = this.sql.exec(`SELECT count(*) AS n FROM allowance`).toArray()[0] as unknown as { n: number };
      if (live.n >= maxEntries) return answer({ error: "rate limited" }, 429, { "retry-after": "60" });
      this.sql.exec(`INSERT INTO allowance (bucket, window, count) VALUES (?, ?, 1)`, bucket, window);
      return null;
    }
    if (row.window !== window) {
      this.sql.exec(`UPDATE allowance SET window = ?, count = 1 WHERE bucket = ?`, window, bucket);
      return null;
    }
    if (row.count >= limit) {
      const left = Math.ceil((span - (now % span)) / 1000);
      return answer({ error: "rate limited" }, 429, { "retry-after": String(left) });
    }
    this.sql.exec(`UPDATE allowance SET count = count + 1 WHERE bucket = ?`, bucket);
    return null;
  }

  /** Retention and the row cap: run on every write, cheap because indexed. */
  private sweep(now: number, limits: Limits): void {
    const cutoff = now - limits.retentionDays * DAY;
    this.sql.exec(`DELETE FROM reports WHERE received_at < ?`, cutoff);
    const counted = this.sql.exec(`SELECT count(*) AS n FROM reports`).toArray()[0] as unknown as { n: number };
    if (counted.n > limits.maxReports) {
      const excess = counted.n - limits.maxReports;
      this.sql.exec(
        `DELETE FROM reports WHERE id IN (SELECT id FROM reports ORDER BY received_at ASC LIMIT ?)`,
        excess,
      );
    }
    // A spent allowance row is dead weight: drop the ones whose window has
    // passed, so the table stays inside RATE_MAX_ENTRIES without a timer.
    this.sql.exec(`DELETE FROM allowance WHERE window < ?`, Math.floor(now / MINUTE) - 2);
  }

  private list(url: URL): Response {
    const since = Number(url.searchParams.get("since") ?? "0") || 0;
    const limit = Math.min(Math.max(Number(url.searchParams.get("limit") ?? "50") || 50, 1), 200);
    const rows = this.sql
      .exec(
        `SELECT id, received_at, occurred_at, app_version, version_code, device, os_version, screen,
                substr(stack, 1, 200) AS stack_head, length(stack) AS stack_length
         FROM reports WHERE received_at >= ? ORDER BY received_at DESC LIMIT ?`,
        since,
        limit,
      )
      .toArray();
    return answer({ count: rows.length, reports: rows }, 200);
  }

  private one(url: URL): Response {
    const id = url.searchParams.get("id") ?? "";
    const rows = this.sql.exec(`SELECT * FROM reports WHERE id = ?`, id).toArray();
    if (rows.length === 0) return answer({ error: "not found" }, 404);
    return answer({ report: rows[0] }, 200);
  }
}

function answer(body: unknown, status: number, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", ...headers },
  });
}
