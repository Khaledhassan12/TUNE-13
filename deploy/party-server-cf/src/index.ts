/**
 * The Worker in front of everything: routing, CORS, the endpoints that need no
 * room (time, health, presence, stats, the invite page), and the hand-off of
 * every party call to that party's own Durable Object.
 *
 * The route table and the error shapes are the ones in backend/main.go.
 */
import { nowMs } from './clock';
import { CODE_LENGTH, newCode, normalise } from './codes';
import { isAllowedOrigin, readConfig, type Config, type Env } from './config';
import { INVITE_SCRIPT, renderInvite, renderInviteRateLimited } from './invite';

export { PartyRoom } from './party-room';
export { Service } from './service';

const SERVICE_NAME = 'tune13-listen-together';

function json(status: number, body: unknown, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json', ...headers },
  });
}

function jsonError(status: number, code: string, message: string): Response {
  return json(status, { error: code, message });
}

/**
 * Set on the response of a request that the per-address gate allowed without
 * having asked the counter, because the counter object could not be reached.
 * Absent means the counter answered, so its absence is meaningful too.
 *
 * This is the trace the fail-open in [allowedToTry] leaves for the caller: the
 * listener's app ignores a header it does not know, a script watching its own
 * responses sees the limit it thought it was spending was not being counted,
 * and a check that expects the limiter to be doing its job can fail on it.
 */
const COUNTER_HEADER = 'x-tune13-counter';
const COUNTER_UNREACHABLE = 'unreachable';

/**
 * Set on a "party not found" page that was answered from [inviteMisses]
 * instead of by asking the room again.
 *
 * Same reason as [COUNTER_HEADER]: a cache is only worth having if a check can
 * tell a cached answer from a fresh one. Absent means the room was asked.
 */
const INVITE_CACHE_HEADER = 'x-tune13-invite-cache';

/**
 * [res] with [headers] set, whether or not [res]'s own headers can be changed.
 *
 * A response that came back from a Durable Object has immutable headers, so
 * setting one on it throws and the request answers 500 instead. Every party
 * response this Worker passes on is one of those, which is why the copy is made
 * here rather than at each call site. An upgrade is left alone: it cannot be
 * copied, and it has no headers to add.
 */
function withHeaders(res: Response, headers: Record<string, string>): Response {
  if (res.status === 101) return res;
  const copy = new Response(res.body, res);
  for (const [name, value] of Object.entries(headers)) copy.headers.set(name, value);
  return copy;
}

function partyStub(env: Env, code: string): DurableObjectStub {
  return env.PARTY_ROOM.get(env.PARTY_ROOM.idFromName(code));
}

function serviceStub(env: Env): DurableObjectStub {
  return env.SERVICE.get(env.SERVICE.idFromName('service'));
}

/**
 * Every call to the service object is best-effort. A bookkeeper that is
 * unreachable must not stop a party being created on a server whose whole job
 * is to be there when the other one is not.
 *
 * Null means the object could not be reached or answered with an error, and
 * what that costs is left to each caller, because the answers differ: the join
 * and preview gate allows the request (see [allowedToTry], which says why and
 * what it lets through), the party totals answer zero, and a presence ping is
 * given the interval it expects. It is logged rather than dropped, so a
 * bookkeeper that has been down for an hour shows in the Worker's logs instead
 * of only in the counters that quietly stopped counting.
 */
async function serviceCall<T>(env: Env, path: string, body: unknown): Promise<T | null> {
  try {
    const res = await serviceStub(env).fetch(`https://service${path}`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (!res.ok) {
      console.warn(`[service] ${path} answered ${res.status}; its caller decides what that costs`);
      return null;
    }
    return (await res.json()) as T;
  } catch (error) {
    console.warn(`[service] ${path} unreachable: ${String(error)}`);
    return null;
  }
}

/**
 * A gate's answer, and whether the counter was actually there to give it.
 *
 * The second half is not decoration: a gate that answered without the counter
 * has allowed something it did not count, and the response says so through
 * [COUNTER_HEADER]. Without it, a fail-open leaves no trace anywhere.
 */
type GateAnswer = { allow: boolean; counterReached: boolean };

/**
 * The per-address gate on joining and on previewing a party.
 *
 * Best-effort, like every call to the service object: if the bookkeeper cannot
 * be reached the request is allowed rather than refused, because a party server
 * that stops accepting joins because its counter is down is worse than one that
 * is briefly over its own soft limits.
 *
 * That is a deliberate decision, taken by the project owner (Khaled Hassan) on
 * 30 December 2026 while reviewing 1.21.3, and it is written out here so it
 * cannot drift into a default nobody decided. It fails open, and it must not
 * fail silently. The five things that decision carries:
 *
 * 1. Why open rather than closed. The failure mode is the counter Durable
 *    Object not answering: evicted and slow to start, a bad deploy of this
 *    Worker, or a Cloudflare incident on that object. Fail-closed would turn
 *    that into "nobody can join or preview a party", on the server whose whole
 *    purpose is to keep working when the other one does not. A backup that
 *    refuses joins because its bookkeeper is down is not a backup.
 * 2. What that window costs. While the counter is unreachable, joins and
 *    previews from any address are unlimited, so a script guessing six-character
 *    codes is answered as fast as the room will answer: a preview is one request
 *    per guess and needs no token. The window lasts exactly as long as the
 *    outage. Against 31^6 (about 887 million) codes, an hour of a few hundred
 *    guesses a second is a fraction of a percent of the space, so the exposure
 *    is a slowdown of the guessing barrier, not a key to it. Creates also lose
 *    the per-address ceiling and the service-wide party ceiling, since both live
 *    in the same object.
 * 3. How it is observed. Three signals, none of them a guess: this function's
 *    own `console.warn` (kept by the Worker's observability setting, visible in
 *    `wrangler tail`), the `x-tune13-counter: unreachable` header on every
 *    response the gate allowed without the counter, and `GET /healthz`, which
 *    now pings the counter and answers `counter: "unreachable"` while it is
 *    down. Before this, the answer was "none": the `catch` returned null and
 *    nothing anywhere recorded that the limiter had stopped counting.
 * 4. What still holds. No per-address limit at all, so say it plainly: nothing
 *    in this Worker limits how fast one address can try codes during the window.
 *    What is left is the room's own rules, which are enforced inside each party
 *    and do not depend on the counter: the five-member ceiling, the control and
 *    frame rate limits per socket, and the fact that a join needs a real code
 *    and a device slot while a preview only reveals a party that exists. Party
 *    codes stay random over the full alphabet, which is what makes the guessing
 *    cost what it is.
 * 5. Owner and date: Khaled Hassan, 30 December 2026, on review of 1.21.3. This
 *    is his decision to revisit, not a maintenance detail: changing it to
 *    fail-closed is a product decision about which failure the server should
 *    prefer, and it should not be made by whoever is next in this file.
 */
async function allowedToTry(env: Env, path: string, request: Request): Promise<GateAnswer> {
  const ip = request.headers.get('CF-Connecting-IP') ?? 'unknown';
  const gate = await serviceCall<{ allow: boolean }>(env, path, { ip });
  if (gate === null) {
    // The counter is down. Allow, for the reasons above, and mark the response.
    return { allow: true, counterReached: false };
  }
  return { allow: gate.allow, counterReached: true };
}

/** The gate's answer, marked on the response when the counter was not there. */
function markCounterUnreached(gate: GateAnswer, res: Response): Response {
  return gate.counterReached ? res : withHeaders(res, { [COUNTER_HEADER]: COUNTER_UNREACHABLE });
}

async function serviceGet<T>(env: Env, path: string): Promise<T | null> {
  try {
    const res = await serviceStub(env).fetch(`https://service${path}`, { method: 'GET' });
    if (!res.ok) return null;
    return (await res.json()) as T;
  } catch {
    return null;
  }
}

const UUID_RE = /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const cfg = readConfig(env);
    const url = new URL(request.url);
    const method = request.method;
    const path = url.pathname;
    const origin = request.headers.get('Origin');

    // ---- CORS, as corsMiddleware does it ----------------------------------
    const cors: Record<string, string> = {};
    if (origin !== null && isAllowedOrigin(origin, cfg)) {
      cors['Access-Control-Allow-Origin'] = origin;
      cors['Vary'] = 'Origin';
      cors['Access-Control-Allow-Methods'] = 'GET, POST, OPTIONS';
      cors['Access-Control-Allow-Headers'] = 'Content-Type, Authorization';
    }
    if (method === 'OPTIONS') {
      if (origin !== null && !isAllowedOrigin(origin, cfg)) {
        return new Response('origin not allowed\n', {
          status: 403,
          headers: { 'content-type': 'text/plain; charset=utf-8' },
        });
      }
      return new Response(null, { status: 204, headers: cors });
    }

    const withCors = (res: Response): Response =>
      Object.keys(cors).length === 0 ? res : withHeaders(res, cors);

    // ---- routes that never touch a room -----------------------------------
    if (method === 'GET' && (path === '/' || path === '')) {
      const totals = (await serviceGet<{ parties: number; members: number }>(env, '/__parties')) ?? {
        parties: 0,
        members: 0,
      };
      return withCors(
        json(200, { service: SERVICE_NAME, members: totals.members, parties: totals.parties, serverMs: nowMs() }),
      );
    }

    if (method === 'GET' && path === '/healthz') {
      // The counter object is this Worker's one dependency, and the one whose
      // absence changes what it enforces (see [allowedToTry]). Reported here,
      // not enforced: the answer stays 200 while the counter is down, because
      // the server is still serving parties, and a monitor that took it out of
      // rotation for this would be removing the backup exactly when it is
      // needed. What a monitor should alert on is this field.
      const counter = await serviceGet<{ ok: boolean }>(env, '/__ping');
      return withCors(
        json(200, {
          ok: true,
          serverMs: nowMs(),
          counter: counter === null ? COUNTER_UNREACHABLE : 'ok',
        }),
      );
    }

    if (method === 'GET' && path === '/api/time') {
      return withCors(json(200, { serverMs: nowMs() }));
    }

    if (method === 'POST' && path === '/api/presence') {
      return withCors(await handlePresence(request, env, cfg, origin));
    }

    if (method === 'GET' && path === '/api/stats/live') {
      const stats =
        (await serviceGet<{ online: number; android: number; pc: number; browser: number; updatedAt: number }>(
          env,
          '/__presence-stats',
        )) ?? { online: 0, android: 0, pc: 0, browser: 0, updatedAt: nowMs() };
      return new Response(JSON.stringify(stats), {
        status: 200,
        headers: {
          'content-type': 'application/json',
          'Access-Control-Allow-Origin': '*',
          'Cache-Control': 'public, max-age=15',
        },
      });
    }

    if (method === 'GET' && path === '/api/stats/live/badge.svg') {
      const stats = (await serviceGet<{ online: number }>(env, '/__presence-stats')) ?? { online: 0 };
      return new Response(badgeSvg(stats.online), {
        status: 200,
        headers: {
          'Access-Control-Allow-Origin': '*',
          'Content-Type': 'image/svg+xml;charset=utf-8',
          'Cache-Control': 'no-cache, no-store, must-revalidate, max-age=0',
        },
      });
    }

    if (method === 'GET' && path.startsWith('/invite/')) {
      return withCors(await handleInvite(path.slice('/invite/'.length), url.origin, env, cfg, request));
    }

    // ---- create: the Worker picks the code, the room accepts it -----------
    if (method === 'POST' && path === '/api/parties') {
      const ip = request.headers.get('CF-Connecting-IP') ?? 'unknown';
      const gate = await serviceCall<{ allow: boolean; reason: string }>(env, '/__create-check', { ip });
      if (gate && !gate.allow) {
        if (gate.reason === 'full') {
          return withCors(
            jsonError(503, 'server_full', 'The party server is busy. Please try again in a few minutes.'),
          );
        }
        return withCors(
          jsonError(
            429,
            'create_rate_limited',
            'You can create up to two parties per minute. Please try again shortly.',
          ),
        );
      }

      const body = await request.text();
      for (let attempt = 0; attempt < 12; attempt++) {
        const code = newCode();
        const res = await partyStub(env, code).fetch(
          new Request(new URL(`/__create/${code}`, url.origin).toString(), {
            method: 'POST',
            headers: { 'content-type': request.headers.get('content-type') ?? 'application/json' },
            body,
          }),
        );
        if (res.status === 409 && res.headers.get('x-party-taken') === '1') continue;
        // A create the gate allowed without the counter is marked like a join.
        const marked = gate === null ? withHeaders(res, { [COUNTER_HEADER]: COUNTER_UNREACHABLE }) : res;
        return withCors(marked);
      }
      return withCors(jsonError(503, 'code_exhausted', 'Could not allocate a party code.'));
    }

    // ---- everything else belongs to one room ------------------------------
    const joinMatch = path.match(/^\/api\/parties\/([^/]+)\/join$/);
    if (method === 'POST' && joinMatch) {
      const gate = await allowedToTry(env, '/__join-check', request);
      const answered = gate.allow
        ? await partyStub(env, normalise(joinMatch[1])).fetch(request)
        : jsonError(429, 'join_rate_limited', 'Too many joins from this address. Please try again shortly.');
      return withCors(markCounterUnreached(gate, answered));
    }

    const leaveMatch = path.match(/^\/api\/parties\/([^/]+)\/leave$/);
    if (method === 'POST' && leaveMatch) {
      return withCors(await partyStub(env, normalise(leaveMatch[1])).fetch(request));
    }

    const previewMatch = path.match(/^\/api\/parties\/([^/]+)\/preview$/);
    if (method === 'GET' && previewMatch) {
      const gate = await allowedToTry(env, '/__preview-check', request);
      const answered = gate.allow
        ? await partyStub(env, normalise(previewMatch[1])).fetch(request)
        : jsonError(
            429,
            'preview_rate_limited',
            'Too many party lookups from this address. Please try again shortly.',
          );
      return withCors(markCounterUnreached(gate, answered));
    }

    const getMatch = path.match(/^\/api\/parties\/([^/]+)$/);
    if (method === 'GET' && getMatch) {
      return withCors(await partyStub(env, normalise(getMatch[1])).fetch(request));
    }

    const wsMatch = path.match(/^\/ws\/parties\/([^/]+)$/);
    if (method === 'GET' && wsMatch) {
      // Forwarded untouched: the upgrade and the handshake headers have to
      // arrive at the object exactly as the client sent them.
      return partyStub(env, normalise(wsMatch[1])).fetch(request);
    }

    return withCors(
      new Response('404 page not found\n', { status: 404, headers: { 'content-type': 'text/plain; charset=utf-8' } }),
    );
  },
};

/**
 * The open-app heartbeat. Deliberately strict about Origin: the native apps
 * send none, and only a named origin may post from a browser, so no web page
 * can make its visitors post made-up installs from their addresses.
 */
async function handlePresence(
  request: Request,
  env: Env,
  cfg: Config,
  origin: string | null,
): Promise<Response> {
  const ip = request.headers.get('CF-Connecting-IP') ?? 'unknown';
  let body: Record<string, unknown>;
  try {
    body = (await request.json()) as Record<string, unknown>;
  } catch {
    return jsonError(422, 'invalid_json', 'Malformed JSON body.');
  }

  const id = typeof body.id === 'string' ? body.id : '';
  const platform = typeof body.platform === 'string' ? body.platform : '';
  const open = body.open;

  if (!UUID_RE.test(id)) return jsonError(422, 'invalid_id', 'id must be a UUID.');
  if (platform !== 'android' && platform !== 'pc' && platform !== 'browser') {
    return jsonError(422, 'invalid_platform', 'platform must be android, pc or browser.');
  }
  if (typeof open !== 'boolean') return jsonError(422, 'invalid_open', 'open must be true or false.');

  const browserWithOrigin = platform === 'browser' && origin !== null;
  const nativeWithoutOrigin = platform !== 'browser' && origin === null;
  if (!browserWithOrigin && !nativeWithoutOrigin) {
    return jsonError(403, 'origin_not_allowed', 'Presence is only accepted from the apps and the web player.');
  }
  if (origin !== null && !isAllowedOrigin(origin, cfg)) {
    return jsonError(403, 'origin_not_allowed', 'Presence is only accepted from the apps and the web player.');
  }

  const result = await serviceCall<{ intervalSec?: number; error?: string }>(env, '/__presence', {
    id,
    platform,
    open,
    ip,
  });
  if (result === null) {
    // The bookkeeper is unreachable. The app's next ping is five minutes away
    // and nothing here is load-bearing, so answer with the interval it expects.
    return json(200, { intervalSec: cfg.presenceIntervalSec });
  }
  if (result.error === 'rate_limited') {
    return jsonError(429, 'rate_limited', 'Too many presence pings from this address.');
  }
  return json(200, { intervalSec: result.intervalSec ?? cfg.presenceIntervalSec });
}

/** The README badge, drawn with the same geometry as the Go handler. */
function badgeSvg(online: number): string {
  const value = String(online);
  const valueWidth = 8.25 * value.length + 24;
  const width = 124.25 + valueWidth;
  const textX = (124.25 + valueWidth / 2) * 10;
  const valueLength = 82.5 * value.length;
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="28" role="img" aria-label="LISTENING NOW: ${value}"><title>LISTENING NOW: ${value}</title><g shape-rendering="crispEdges"><rect width="124.25" height="28" fill="#0d1117"/><rect x="124.25" width="${valueWidth}" height="28" fill="#fb4f67"/></g><g fill="#fff" text-anchor="middle" font-family="Verdana,Geneva,DejaVu Sans,sans-serif" text-rendering="geometricPrecision" font-size="100"><text transform="scale(.1)" x="621.25" y="175" textLength="1002.5">LISTENING NOW</text><text transform="scale(.1)" x="${textX}" y="175" textLength="${valueLength}" font-weight="bold">${value}</text></g></svg>`;
}

/**
 * The invite landing page. Its deep links carry this server's own origin, so a
 * party joined from an invite lands back on the server that issued it.
 */
type InviteInfo = { exists: boolean; memberCount: number; songTitle: string; songArtist: string };

/**
 * How long a "no party behind this code" answer is reused, and how many of them
 * are kept.
 *
 * The invite page is the cheapest door onto the code space: no token, no device
 * slot, one request per guess. Once it is rate limited, the next thing a script
 * does is spend its allowance on the same code over and over, and every one of
 * those misses would otherwise be a request to a Durable Object that bills for
 * being asked. So the answer is kept for a minute.
 *
 * A minute is short enough to be harmless in the other direction: a code is six
 * random characters out of 887 million, so a code created in the minute after
 * somebody happened to probe it is a collision nobody will hit in practice, and
 * if it did happen the page would only be wrong for the rest of that minute.
 *
 * Bounded on purpose. A map keyed by something a stranger chooses and never
 * emptied is the growth problem the limiter table already has; this one drops
 * expired entries when it is full and then the oldest, so it cannot grow past
 * its cap.
 */
const INVITE_MISS_TTL_MS = 60_000;
const INVITE_MISS_MAX_ENTRIES = 1_000;
const inviteMisses = new Map<string, number>();

function inviteMissCached(code: string, now: number): boolean {
  const until = inviteMisses.get(code);
  if (until === undefined) return false;
  if (until <= now) {
    inviteMisses.delete(code);
    return false;
  }
  return true;
}

function rememberInviteMiss(code: string, now: number): void {
  if (inviteMisses.size >= INVITE_MISS_MAX_ENTRIES) {
    for (const [key, until] of inviteMisses) {
      if (until <= now) inviteMisses.delete(key);
    }
    // Still full of live entries: drop the oldest, which Map hands back in
    // insertion order, so the map never grows past its cap.
    while (inviteMisses.size >= INVITE_MISS_MAX_ENTRIES) {
      const oldest = inviteMisses.keys().next();
      if (oldest.done) break;
      inviteMisses.delete(oldest.value);
    }
  }
  inviteMisses.set(code, now + INVITE_MISS_TTL_MS);
}

/**
 * The headers every invite page carries, whatever its status.
 *
 * Two of them are the point. The page's own URL is the party code, and its one
 * outbound link is to github.com, so without a Referrer-Policy every invite a
 * person opened handed that code to GitHub in a Referer header - to a third
 * party, for a page that never needed to tell anyone where it came from.
 * `no-referrer` stops that.
 *
 * The CSP is what lets the page keep its one inline script and still allow
 * nothing else: the script is a static string (see INVITE_SCRIPT), so its hash
 * is computed from that string here rather than pasted in, and it cannot drift
 * away from what the page actually contains. `default-src 'none'` then means no
 * image, no font, no connection and no frame the page did not declare, which
 * matters on a page whose content includes a song title a stranger chose.
 */
async function inviteHeaders(): Promise<Record<string, string>> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(INVITE_SCRIPT));
  const hash = btoa(String.fromCharCode(...new Uint8Array(digest)));
  return {
    'content-type': 'text/html; charset=utf-8',
    'referrer-policy': 'no-referrer',
    'x-content-type-options': 'nosniff',
    'content-security-policy': [
      "default-src 'none'",
      `script-src 'sha256-${hash}'`,
      "style-src 'unsafe-inline'",
      "base-uri 'none'",
      "form-action 'none'",
      "frame-ancestors 'none'",
    ].join('; '),
  };
}

async function handleInvite(
  rawCode: string,
  origin: string,
  env: Env,
  cfg: Config,
  request: Request,
): Promise<Response> {
  void cfg;
  const code = normalise(rawCode);
  const html = await inviteHeaders();

  if (code.length !== CODE_LENGTH) {
    return new Response(
      renderInvite({ code: rawCode, origin, active: false, memberCount: 0, songTitle: '', songArtist: '' }),
      { status: 400, headers: html },
    );
  }

  // The invite page asks the preview's question and answers more of it: whether
  // the code exists, how many are in the party, and the title and artist of what
  // is playing. It answered all of that with no counter at all, which is the
  // guessing barrier the note on [allowedToTry] assumes somebody has to pay for.
  // Same gate as the preview, its own bucket, so opening an invite and previewing
  // a party cannot spend each other's allowance.
  const gate = await allowedToTry(env, '/__invite-check', request);
  if (!gate.allow) {
    return markCounterUnreached(
      gate,
      new Response(renderInviteRateLimited(), {
        status: 429,
        headers: { ...html, 'retry-after': '60' },
      }),
    );
  }

  const now = nowMs();
  if (inviteMissCached(code, now)) {
    return markCounterUnreached(
      gate,
      withHeaders(
        new Response(
          renderInvite({ code, origin, active: false, memberCount: 0, songTitle: '', songArtist: '' }),
          { status: 404, headers: html },
        ),
        { [INVITE_CACHE_HEADER]: 'hit' },
      ),
    );
  }

  let info: InviteInfo | null = null;
  try {
    const res = await partyStub(env, code).fetch(`https://party/__invite-info`, { method: 'GET' });
    if (res.ok) info = (await res.json()) as InviteInfo;
  } catch {
    info = null;
  }

  if (!info || !info.exists) {
    // Cached only when the room answered. A room that could not be reached is an
    // outage, not an absent party, and turning one into a minute of "this party
    // does not exist" would tell a real guest the wrong thing.
    if (info !== null) rememberInviteMiss(code, now);
    return markCounterUnreached(
      gate,
      new Response(renderInvite({ code, origin, active: false, memberCount: 0, songTitle: '', songArtist: '' }), {
        status: 404,
        headers: html,
      }),
    );
  }

  return markCounterUnreached(
    gate,
    new Response(
      renderInvite({
        code,
        origin,
        active: true,
        memberCount: info.memberCount,
        songTitle: info.songTitle,
        songArtist: info.songArtist,
      }),
      { status: 200, headers: html },
    ),
  );
}
