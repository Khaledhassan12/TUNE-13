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
import { renderInvite } from './invite';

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
 */
async function serviceCall<T>(env: Env, path: string, body: unknown): Promise<T | null> {
  try {
    const res = await serviceStub(env).fetch(`https://service${path}`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (!res.ok) return null;
    return (await res.json()) as T;
  } catch {
    return null;
  }
}

/**
 * The per-address gate on joining and on previewing a party.
 *
 * Best-effort, like every call to the service object: if the bookkeeper cannot
 * be reached the request is allowed rather than refused, because a party server
 * that stops accepting joins because its counter is down is worse than one that
 * is briefly over its own soft limits.
 */
async function allowedToTry(env: Env, path: string, request: Request): Promise<boolean> {
  const ip = request.headers.get('CF-Connecting-IP') ?? 'unknown';
  const gate = await serviceCall<{ allow: boolean }>(env, path, { ip });
  return gate === null || gate.allow;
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

    const withCors = (res: Response): Response => {
      for (const [k, v] of Object.entries(cors)) res.headers.set(k, v);
      return res;
    };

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
      return withCors(json(200, { ok: true, serverMs: nowMs() }));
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
      return withCors(await handleInvite(path.slice('/invite/'.length), url.origin, env, cfg));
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
        return withCors(res);
      }
      return withCors(jsonError(503, 'code_exhausted', 'Could not allocate a party code.'));
    }

    // ---- everything else belongs to one room ------------------------------
    const joinMatch = path.match(/^\/api\/parties\/([^/]+)\/join$/);
    if (method === 'POST' && joinMatch) {
      if (!(await allowedToTry(env, '/__join-check', request))) {
        return withCors(
          jsonError(429, 'join_rate_limited', 'Too many joins from this address. Please try again shortly.'),
        );
      }
      return withCors(await partyStub(env, normalise(joinMatch[1])).fetch(request));
    }

    const leaveMatch = path.match(/^\/api\/parties\/([^/]+)\/leave$/);
    if (method === 'POST' && leaveMatch) {
      return withCors(await partyStub(env, normalise(leaveMatch[1])).fetch(request));
    }

    const previewMatch = path.match(/^\/api\/parties\/([^/]+)\/preview$/);
    if (method === 'GET' && previewMatch) {
      if (!(await allowedToTry(env, '/__preview-check', request))) {
        return withCors(
          jsonError(429, 'preview_rate_limited', 'Too many party lookups from this address. Please try again shortly.'),
        );
      }
      return withCors(await partyStub(env, normalise(previewMatch[1])).fetch(request));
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

async function handleInvite(rawCode: string, origin: string, env: Env, cfg: Config): Promise<Response> {
  void cfg;
  const code = normalise(rawCode);
  const html = { 'content-type': 'text/html; charset=utf-8' };

  if (code.length !== CODE_LENGTH) {
    return new Response(
      renderInvite({ code: rawCode, origin, active: false, memberCount: 0, songTitle: '', songArtist: '' }),
      { status: 400, headers: html },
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
    return new Response(renderInvite({ code, origin, active: false, memberCount: 0, songTitle: '', songArtist: '' }), {
      status: 404,
      headers: html,
    });
  }

  return new Response(
    renderInvite({
      code,
      origin,
      active: true,
      memberCount: info.memberCount,
      songTitle: info.songTitle,
      songArtist: info.songArtist,
    }),
    { status: 200, headers: html },
  );
}
