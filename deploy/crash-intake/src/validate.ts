/**
 * What the intake accepts, field by field.
 *
 * This is the mirror of the phone's own allow-list
 * (app/src/main/java/khaled/hassan/tune13/data/crash/CrashReport.kt,
 * `CrashFields.all`). The phone builds its JSON from that list; this file
 * builds the row from the same nine names. Anything else in the body is
 * dropped before it is stored, so a future client that sends more - or a
 * stranger posting at the route - cannot widen what is kept.
 */

export interface Report {
  stack: string;
  kind: string;
  deviceClass: string;
  breadcrumbs: string[];
  screen: string;
  appVersion: string;
  versionCode: number;
  device: string;
  osVersion: string;
  locale: string;
  occurredAt: string;
  /**
   * How full the phone's heap was, and what it was doing.
   *
   * The phone has sent these since 1.22.0 and this file used to drop them, which
   * is why every report up to 1 January reads `unknown` for its device class and
   * cannot say whether the heap was nearly full. A report that cannot say that
   * cannot answer the only question worth asking of it - whether the app is
   * holding too much - so the numbers are kept.
   *
   * -1 means the phone did not say, never zero.
   */
  memoryClassMb: number;
  freeMemoryMb: number;
  heapUsedMb: number;
  foreground: boolean;
  sessionAgeMs: number;
  /**
   * The process that died, for a report Android recorded for us (`kind` stop or
   * anr). These describe the dead process rather than the one writing the
   * report, which is why they are their own fields and not `heapUsedMb`: an
   * eviction is only explainable by what the killed process was holding.
   *
   * -1 on a live crash or a jank sample, where nothing died.
   */
  exitPssMb: number;
  exitRssMb: number;
  exitImportance: number;
}

/** What a report may call itself. Anything else is read as a crash. */
const KINDS = ["crash", "anr", "stop", "jank"];

/** The phone's own answer about itself, or "unknown" when it could not say. */
const DEVICE_CLASSES = ["low", "mid", "high", "unknown"];

const MAX = {
  stack: 32768,
  screen: 120,
  appVersion: 40,
  device: 120,
  osVersion: 80,
  locale: 20,
  occurredAt: 40,
  crumbs: 20,
  crumb: 500,
};

function text(value: unknown, max: number, fallback: string): string {
  return typeof value === "string" ? value.slice(0, max) : fallback;
}

/**
 * A whole number, or the fallback when the body did not carry one.
 *
 * Clamped rather than trusted: a body can say any number it likes, and a heap
 * class of 9e15 in the store would be read as a real phone. The bounds are
 * wider than any phone and narrower than nonsense.
 */
function whole(value: unknown, fallback: number, min = -1, max = 1_000_000): number {
  if (typeof value !== "number" || !Number.isFinite(value)) return fallback;
  return Math.min(Math.max(Math.trunc(value), min), max);
}

/**
 * Returns the report, or the error word to answer with. The word is the whole
 * body of the refusal: a caller that gets it wrong is told what was wrong with
 * its own request and nothing about the store behind it.
 */
export function validate(raw: unknown, minStackBytes: number): Report | string {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) return "expected an object";
  const body = raw as Record<string, unknown>;

  const stack = body.stack;
  if (typeof stack !== "string" || stack.length < minStackBytes) return "no stack";
  if (stack.length > MAX.stack) return "stack too long";

  const breadcrumbs: string[] = [];
  if (Array.isArray(body.breadcrumbs)) {
    for (const crumb of body.breadcrumbs.slice(-MAX.crumbs)) {
      if (typeof crumb === "string") breadcrumbs.push(crumb.slice(0, MAX.crumb));
    }
  }

  const versionCode =
    typeof body.versionCode === "number" && Number.isFinite(body.versionCode)
      ? Math.trunc(body.versionCode)
      : 0;

  return {
    stack,
    kind: KINDS.includes(body.kind as string) ? (body.kind as string) : "crash",
    deviceClass: DEVICE_CLASSES.includes(body.deviceClass as string) ? (body.deviceClass as string) : "unknown",
    breadcrumbs,
    screen: text(body.screen, MAX.screen, "unknown"),
    appVersion: text(body.appVersion, MAX.appVersion, "unknown"),
    versionCode,
    device: text(body.device, MAX.device, "unknown"),
    osVersion: text(body.osVersion, MAX.osVersion, "unknown"),
    locale: text(body.locale, MAX.locale, "unknown"),
    occurredAt: text(body.occurredAt, MAX.occurredAt, ""),
    memoryClassMb: whole(body.memoryClassMb, -1),
    freeMemoryMb: whole(body.freeMemoryMb, -1),
    heapUsedMb: whole(body.heapUsedMb, -1),
    foreground: body.foreground === true,
    sessionAgeMs: whole(body.sessionAgeMs, -1, -1, 86_400_000),
    exitPssMb: whole(body.exitPssMb, -1),
    exitRssMb: whole(body.exitRssMb, -1),
    exitImportance: whole(body.exitImportance, -1, -1, 1000),
  };
}

/** Read at most `max` bytes of a body, and say so when there is more. */
export async function readCapped(request: Request, max: number): Promise<string | null> {
  const reader = request.body?.getReader();
  if (!reader) return "";
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    if (!value) continue;
    total += value.byteLength;
    if (total > max) {
      await reader.cancel();
      return null;
    }
    chunks.push(value);
  }
  const all = new Uint8Array(total);
  let at = 0;
  for (const chunk of chunks) {
    all.set(chunk, at);
    at += chunk.byteLength;
  }
  return new TextDecoder().decode(all);
}

/**
 * The address, as a short hash.
 *
 * The rate limit needs to tell one caller from another; the store does not
 * need to know where anyone was. Eight bytes of SHA-256 is enough to count a
 * flood and useless for finding a person.
 */
export async function hashAddress(address: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(address));
  return [...new Uint8Array(digest).slice(0, 8)]
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}
