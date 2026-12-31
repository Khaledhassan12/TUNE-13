import { CrashStore } from "./store";
import { hashAddress, readCapped, validate } from "./validate";

export { CrashStore };

interface Env {
  STORE: DurableObjectNamespace;
  MAX_BODY_BYTES?: string;
  MIN_STACK_BYTES?: string;
  RATE_PER_MINUTE?: string;
  MAX_REPORTS_PER_DAY?: string;
  RATE_MAX_ENTRIES?: string;
  RETENTION_DAYS?: string;
  MAX_REPORTS?: string;
  /** A secret, set with `wrangler secret put READ_TOKEN`. Unset means no reads. */
  READ_TOKEN?: string;
}

/**
 * A var read as a number. `floor` is what the value may not go below: 1 for
 * every limit that a zero would switch off, and 0 for RETENTION_DAYS, where
 * zero is a real answer ("keep nothing older than the next write") and is how
 * the sweep is tested without waiting a day.
 */
function number(value: string | undefined, fallback: number, floor = 1): number {
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed >= floor ? parsed : fallback;
}

function answer(body: unknown, status: number, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", ...headers },
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";

    // The one unauthenticated read: it says the intake is up, nothing else.
    if (path === "/health") return answer({ ok: true }, 200);

    if (path === "/crash") {
      if (request.method !== "POST") return answer({ error: "method not allowed" }, 405, { allow: "POST" });
      return ingest(request, env);
    }

    if (path === "/reports" || path.startsWith("/reports/")) {
      if (request.method !== "GET") return answer({ error: "method not allowed" }, 405, { allow: "GET" });
      return read(request, env, url, path);
    }

    return answer({ error: "not found" }, 404);
  },
};

/**
 * A crash report, from a phone, with nothing to prove.
 *
 * The app cannot hold a secret - an APK is a public file - so this route is
 * open, and the three limits are what stand in for authentication: a body cap,
 * an allowance per address, and a ceiling for the day. What it costs to be
 * wrong is bounded on purpose, and every bound is a var.
 */
async function ingest(request: Request, env: Env): Promise<Response> {
  const maxBytes = number(env.MAX_BODY_BYTES, 65536);
  const declared = Number(request.headers.get("content-length") ?? "0");
  if (declared > maxBytes) return answer({ error: "too large" }, 413);

  const type = (request.headers.get("content-type") ?? "").toLowerCase();
  if (!type.startsWith("application/json")) return answer({ error: "expected json" }, 400);

  const body = await readCapped(request, maxBytes);
  if (body === null) return answer({ error: "too large" }, 413);

  let raw: unknown;
  try {
    raw = JSON.parse(body);
  } catch {
    return answer({ error: "bad json" }, 400);
  }

  const report = validate(raw, number(env.MIN_STACK_BYTES, 20));
  if (typeof report === "string") return answer({ error: report }, 400);

  const address = await hashAddress(request.headers.get("cf-connecting-ip") ?? "unknown");
  const stub = env.STORE.get(env.STORE.idFromName("crash-reports"));
  return stub.fetch("https://store/ingest", {
    method: "POST",
    body: JSON.stringify({
      report,
      address,
      limits: {
        ratePerMinute: number(env.RATE_PER_MINUTE, 10),
        maxPerDay: number(env.MAX_REPORTS_PER_DAY, 2000),
        rateMaxEntries: number(env.RATE_MAX_ENTRIES, 10000),
        retentionDays: number(env.RETENTION_DAYS, 30, 0),
        maxReports: number(env.MAX_REPORTS, 20000),
      },
    }),
  });
}

/**
 * Reading reports back, for the one person who should.
 *
 * The token is a secret in the Worker's own environment. With none set the
 * route answers 503 rather than falling open, so a fresh deploy keeps its
 * reports private until the token is put there on purpose.
 */
async function read(request: Request, env: Env, url: URL, path: string): Promise<Response> {
  const expected = env.READ_TOKEN;
  if (!expected) return answer({ error: "reads are not configured" }, 503);
  const header = request.headers.get("authorization") ?? "";
  const given = header.toLowerCase().startsWith("bearer ") ? header.slice(7).trim() : "";
  if (!constantTimeEqual(given, expected)) return answer({ error: "unauthorized" }, 401);

  const stub = env.STORE.get(env.STORE.idFromName("crash-reports"));
  if (path === "/reports") {
    // ?group=cause is the view that answers "what is actually breaking": one row
    // per cause with its count, its versions and the device classes it arrives
    // from. Without it the same route answers the raw list, newest first.
    const grouped = url.searchParams.get("group") === "cause";
    const target = new URL(grouped ? "https://store/groups" : "https://store/list");
    target.searchParams.set("since", url.searchParams.get("since") ?? "0");
    target.searchParams.set("limit", url.searchParams.get("limit") ?? "50");
    return stub.fetch(target.toString());
  }
  const id = path.slice("/reports/".length);
  const target = new URL("https://store/report");
  target.searchParams.set("id", decodeURIComponent(id));
  return stub.fetch(target.toString());
}

function constantTimeEqual(a: string, b: string): boolean {
  const left = new TextEncoder().encode(a);
  const right = new TextEncoder().encode(b);
  let difference = left.length ^ right.length;
  const length = Math.max(left.length, right.length);
  for (let index = 0; index < length; index += 1) {
    difference |= (left[index] ?? 0) ^ (right[index] ?? 0);
  }
  return difference === 0;
}
