import { fingerprint } from "./fingerprint";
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
    // Columns added after reports were already being stored: SQLite will not add
    // one twice, so a failure here means it is already there.
    for (const statement of [
      `ALTER TABLE reports ADD COLUMN fingerprint TEXT NOT NULL DEFAULT ''`,
      `ALTER TABLE reports ADD COLUMN device_class TEXT NOT NULL DEFAULT 'unknown'`,
      // What the phone already sends and this store used to throw away. -1 is
      // "it did not say", so a report from an older build reads as unknown
      // rather than as an empty heap.
      `ALTER TABLE reports ADD COLUMN memory_class_mb INTEGER NOT NULL DEFAULT -1`,
      `ALTER TABLE reports ADD COLUMN free_memory_mb INTEGER NOT NULL DEFAULT -1`,
      `ALTER TABLE reports ADD COLUMN heap_used_mb INTEGER NOT NULL DEFAULT -1`,
      `ALTER TABLE reports ADD COLUMN foreground INTEGER NOT NULL DEFAULT 0`,
      `ALTER TABLE reports ADD COLUMN session_age_ms INTEGER NOT NULL DEFAULT -1`,
      // The process that died, on a report Android recorded for us.
      `ALTER TABLE reports ADD COLUMN exit_pss_mb INTEGER NOT NULL DEFAULT -1`,
      `ALTER TABLE reports ADD COLUMN exit_rss_mb INTEGER NOT NULL DEFAULT -1`,
      `ALTER TABLE reports ADD COLUMN exit_importance INTEGER NOT NULL DEFAULT -1`,
    ]) {
      try {
        this.sql.exec(statement);
      } catch {
        // Already present.
      }
    }
    // One row per cause, kept apart from the reports on purpose: the reports are
    // swept after RETENTION_DAYS, and a count that resets every month cannot say
    // whether a bug is getting better or worse.
    this.sql.exec(`CREATE TABLE IF NOT EXISTS causes (
      fingerprint TEXT PRIMARY KEY,
      kind TEXT NOT NULL,
      count INTEGER NOT NULL,
      first_seen INTEGER NOT NULL,
      last_seen INTEGER NOT NULL,
      versions TEXT NOT NULL,
      device_classes TEXT NOT NULL,
      representative TEXT NOT NULL
    )`);
    this.sql.exec(`CREATE INDEX IF NOT EXISTS causes_count ON causes (count DESC)`);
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
    if (url.pathname === "/groups") return this.groups(url);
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
    const cause = fingerprint(report.kind, report.stack);
    this.sql.exec(
      `INSERT INTO reports (id, received_at, occurred_at, app_version, version_code, device, os_version, locale, screen, stack, breadcrumbs, address, fingerprint, device_class,
                            memory_class_mb, free_memory_mb, heap_used_mb, foreground, session_age_ms, exit_pss_mb, exit_rss_mb, exit_importance)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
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
      cause,
      report.deviceClass,
      report.memoryClassMb,
      report.freeMemoryMb,
      report.heapUsedMb,
      report.foreground ? 1 : 0,
      report.sessionAgeMs,
      report.exitPssMb,
      report.exitRssMb,
      report.exitImportance,
    );
    this.countCause(cause, report, now);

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

  /**
   * One report added to its cause.
   *
   * The counts, the versions and the device classes live here rather than being
   * worked out on every read, because the read is what a person waits for and
   * this happens once per report. The first stack seen is kept as the group's
   * representative: the later ones are the same bug with different line numbers.
   */
  private countCause(cause: string, report: Report, now: number): void {
    const rows = this.sql
      .exec(`SELECT versions, device_classes, count FROM causes WHERE fingerprint = ?`, cause)
      .toArray() as unknown as { versions: string; device_classes: string; count: number }[];
    const row = rows[0];
    if (!row) {
      this.sql.exec(
        `INSERT INTO causes (fingerprint, kind, count, first_seen, last_seen, versions, device_classes, representative)
         VALUES (?, ?, 1, ?, ?, ?, ?, ?)`,
        cause,
        report.kind,
        now,
        now,
        JSON.stringify({ [report.appVersion]: 1 }),
        JSON.stringify({ [report.deviceClass]: 1 }),
        report.stack.slice(0, 400),
      );
      return;
    }
    const versions = bump(row.versions, report.appVersion);
    const devices = bump(row.device_classes, report.deviceClass);
    this.sql.exec(
      `UPDATE causes SET count = ?, last_seen = ?, versions = ?, device_classes = ? WHERE fingerprint = ?`,
      row.count + 1,
      now,
      versions,
      devices,
      cause,
    );
  }

  /**
   * The grouped read: one row per cause, biggest first.
   *
   * This is the view that answers "what is actually breaking", which a list of
   * raw reports cannot: a cause that only ever arrives from low-RAM phones and
   * one that arrives from everywhere look identical in a list and completely
   * different here.
   */
  private groups(url: URL): Response {
    const limit = Math.min(Math.max(Number(url.searchParams.get("limit") ?? "50") || 50, 1), 200);
    const since = Number(url.searchParams.get("since") ?? "0") || 0;
    const rows = this.sql
      .exec(
        `SELECT fingerprint, kind, count, first_seen, last_seen, versions, device_classes, representative
         FROM causes WHERE last_seen >= ? ORDER BY count DESC LIMIT ?`,
        since,
        limit,
      )
      .toArray() as unknown as {
        fingerprint: string;
        kind: string;
        count: number;
        first_seen: number;
        last_seen: number;
        versions: string;
        device_classes: string;
        representative: string;
      }[];
    const groups = rows.map((row) => ({
      cause: row.fingerprint,
      kind: row.kind,
      count: row.count,
      firstSeen: new Date(row.first_seen).toISOString(),
      lastSeen: new Date(row.last_seen).toISOString(),
      versions: safeParse(row.versions),
      deviceClasses: safeParse(row.device_classes),
      stack: row.representative,
    }));
    return answer({ count: groups.length, groups }, 200);
  }

  private list(url: URL): Response {
    const since = Number(url.searchParams.get("since") ?? "0") || 0;
    const limit = Math.min(Math.max(Number(url.searchParams.get("limit") ?? "50") || 50, 1), 200);
    const rows = this.sql
      .exec(
        `SELECT id, received_at, occurred_at, app_version, version_code, device, os_version, screen,
                substr(stack, 1, 200) AS stack_head, length(stack) AS stack_length,
                device_class, memory_class_mb, free_memory_mb, heap_used_mb, foreground,
                session_age_ms, exit_pss_mb, exit_rss_mb, exit_importance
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

/** One more of something in a small counted map, newest kept, oldest dropped. */
function bump(json: string, key: string, cap = 20): string {
  const counts = safeParse(json);
  counts[key] = (Number(counts[key]) || 0) + 1;
  const entries = Object.entries(counts).sort((a, b) => Number(b[1]) - Number(a[1]));
  return JSON.stringify(Object.fromEntries(entries.slice(0, cap)));
}

function safeParse(json: string): Record<string, number> {
  try {
    const parsed = JSON.parse(json) as Record<string, number>;
    return typeof parsed === "object" && parsed !== null ? parsed : {};
  } catch {
    return {};
  }
}

function answer(body: unknown, status: number, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", ...headers },
  });
}
