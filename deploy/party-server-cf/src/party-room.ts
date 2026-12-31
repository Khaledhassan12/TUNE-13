/**
 * One Durable Object per party: the port of backend/party/party.go plus the
 * socket loop in backend/main.go.
 *
 * State lives in SQLite-backed storage so a hibernated object comes back with
 * the room intact, and the WebSockets are hibernatable, so an idle room costs
 * nothing between frames.
 */
import { safeArtworkUrl } from './artwork-hosts';
import { nowMs } from './clock';
import { normalise } from './codes';
import { isAllowedOrigin, readConfig, type Config, type Env } from './config';
import { PlaybackState, trackFromWire, type PlaybackSnapshot } from './playback';
import { Action, CONTROL_ACTIONS, Frame, validateJoinRequest, type JoinRequest, type Track } from './protocol';

type Member = {
  memberId: string;
  userId: string;
  deviceId: string;
  displayName: string;
  avatarUrl: string | null;
  token: string;
  isHost: boolean;
  connected: boolean;
  joinedAtMs: number;
  lastSeenMs: number;
  // Rate-limit credit. Deliberately not persisted: losing it on hibernation
  // only hands a member a fresh allowance, and persisting it would mean a
  // storage write on every ping.
  controlBudget: number;
  controlBudgetAtMs: number;
  frameBudget: number;
  frameBudgetAtMs: number;
};

type StoredParty = {
  code: string;
  createdAtMs: number;
  touchedAtMs: number;
  emptySinceMs: number | null;
  maxMembers: number;
  hostOnlyControl: boolean;
  members: Member[];
  playback: PlaybackSnapshot;
};

type SocketAttachment = { memberId: string };
type JoinOutcome = { ok: true; member: Member } | { ok: false; status: number; code: string; message: string };

function json(status: number, body: unknown, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json', ...headers },
  });
}

function jsonError(status: number, code: string, message: string): Response {
  return json(status, { error: code, message });
}

function plain(status: number, text: string): Response {
  return new Response(text + '\n', { status, headers: { 'content-type': 'text/plain; charset=utf-8' } });
}

type BodyResult = { ok: true; value: unknown } | { ok: false; response: Response };

/** Mirrors decodeJSONBody: one object, size-capped, 413 or 422 as the Go server answers. */
async function readJsonBody(request: Request, maxBytes: number): Promise<BodyResult> {
  const buf = await request.arrayBuffer();
  if (buf.byteLength > maxBytes) {
    return { ok: false, response: jsonError(413, 'request_too_large', 'Request body is too large.') };
  }
  const text = new TextDecoder().decode(buf);
  if (text.trim() === '') {
    return { ok: false, response: jsonError(422, 'invalid_json', 'Malformed JSON body.') };
  }
  try {
    return { ok: true, value: JSON.parse(text) };
  } catch {
    return { ok: false, response: jsonError(422, 'invalid_json', 'Malformed JSON body.') };
  }
}

function randomHex(bytes: number): string {
  const b = new Uint8Array(bytes);
  crypto.getRandomValues(b);
  return [...b].map((x) => x.toString(16).padStart(2, '0')).join('');
}

function parseBearerToken(request: Request): string {
  const auth = request.headers.get('Authorization');
  if (!auth) return '';
  const idx = auth.indexOf(' ');
  if (idx === -1) return '';
  if (auth.slice(0, idx).toLowerCase() !== 'bearer') return '';
  return auth.slice(idx + 1).trim();
}

/** Constant-time compare, as the Go server uses subtle.ConstantTimeCompare. */
function tokenMatches(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

const SOCKET_PROTOCOL = 'tune13.v1';
const SOCKET_PROTOCOL_LEGACY = 'bitchord.v1';
const SOCKET_TOKEN_PREFIX = 'tune13.token.';
const SOCKET_TOKEN_PREFIX_LEGACY = 'bitchord.token.';

export class PartyRoom implements DurableObject {
  private ctx: DurableObjectState;
  private env: Env;
  private cfg: Config;

  private code = '';
  private createdAtMs = 0;
  private touchedAtMs = 0;
  private emptySinceMs: number | null = null;
  private maxMembers = 5;
  private hostOnlyControl = false;
  private members = new Map<string, Member>();
  private playback: PlaybackState;

  constructor(ctx: DurableObjectState, env: Env) {
    this.ctx = ctx;
    this.env = env;
    this.cfg = readConfig(env);
    this.playback = new PlaybackState(this.cfg);
    this.ctx.blockConcurrencyWhile(async () => {
      const stored = await this.ctx.storage.get<StoredParty>('party');
      if (stored) this.restore(stored);
    });
  }

  private restore(s: StoredParty): void {
    this.code = s.code;
    this.createdAtMs = s.createdAtMs;
    this.touchedAtMs = s.touchedAtMs;
    this.emptySinceMs = s.emptySinceMs ?? null;
    this.maxMembers = s.maxMembers;
    this.hostOnlyControl = s.hostOnlyControl === true;
    const now = nowMs();
    this.members = new Map(
      (s.members ?? []).map((m) => [
        m.memberId,
        {
          ...m,
          controlBudget: this.cfg.controlRatePerSecond,
          controlBudgetAtMs: now,
          frameBudget: this.cfg.frameRatePerSecond,
          frameBudgetAtMs: now,
        },
      ]),
    );
    this.playback = PlaybackState.fromSnapshot(s.playback ?? null, this.cfg);
  }

  private snapshot(): StoredParty {
    return {
      code: this.code,
      createdAtMs: this.createdAtMs,
      touchedAtMs: this.touchedAtMs,
      emptySinceMs: this.emptySinceMs,
      maxMembers: this.maxMembers,
      hostOnlyControl: this.hostOnlyControl,
      members: [...this.members.values()],
      playback: this.playback.toSnapshot(),
    };
  }

  private async persist(): Promise<void> {
    await this.ctx.storage.put('party', this.snapshot());
  }

  /** Best-effort member count for the service-wide figures. Never blocks a response. */
  private noteMembers(): void {
    if (this.code === '') return;
    const stub = this.env.SERVICE.get(this.env.SERVICE.idFromName('service'));
    this.ctx.waitUntil(
      stub
        .fetch('https://service/__party', {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ code: this.code, members: this.members.size, createdAtMs: this.createdAtMs }),
        })
        .then(() => undefined)
        .catch(() => undefined),
    );
  }

  /**
   * Every call reaches this object with the code already in the path, so a
   * request that is an upgrade can be forwarded untouched and the object never
   * has to trust a header to know which room it is.
   */
  async fetch(request: Request): Promise<Response> {
    const path = new URL(request.url).pathname;
    const method = request.method;

    const createMatch = path.match(/^\/__create\/([^/]+)$/);
    if (method === 'POST' && createMatch) return this.handleCreate(request, normalise(createMatch[1]));

    if (method === 'GET' && path === '/__invite-info') {
      if (this.code === '') return json(200, { exists: false, memberCount: 0, songTitle: '', songArtist: '' });
      return json(200, {
        exists: true,
        memberCount: this.members.size,
        songTitle: this.playback.track?.title ?? '',
        songArtist: this.playback.track?.artist ?? '',
      });
    }

    const wsMatch = path.match(/^\/ws\/parties\/([^/]+)$/);
    if (method === 'GET' && wsMatch) return this.handleSocket(request, normalise(wsMatch[1]));

    const joinMatch = path.match(/^\/api\/parties\/([^/]+)\/join$/);
    if (method === 'POST' && joinMatch) return this.handleJoin(request, normalise(joinMatch[1]));

    const leaveMatch = path.match(/^\/api\/parties\/([^/]+)\/leave$/);
    if (method === 'POST' && leaveMatch) return this.handleLeave(request, normalise(leaveMatch[1]));

    const previewMatch = path.match(/^\/api\/parties\/([^/]+)\/preview$/);
    if (method === 'GET' && previewMatch) return this.handlePreview(request, normalise(previewMatch[1]));

    const getMatch = path.match(/^\/api\/parties\/([^/]+)$/);
    if (method === 'GET' && getMatch) return this.handleGet(request, normalise(getMatch[1]));

    return plain(404, 'not found');
  }

  // ------------------------------------------------------------------- REST --

  private async handleCreate(request: Request, code: string): Promise<Response> {
    if (this.code !== '') {
      // The Worker picked a code that is already live; it retries with another.
      return json(409, { error: 'code_taken', message: 'That code is already in use.' }, { 'x-party-taken': '1' });
    }

    const body = await readJsonBody(request, this.cfg.requestMaxBytes);
    if (!body.ok) return body.response;
    const validated = validateJoinRequest(body.value);
    if (!validated.ok) return jsonError(422, 'validation_error', validated.message);
    const req = validated.value;

    const now = nowMs();
    this.code = code;
    this.createdAtMs = now;
    this.touchedAtMs = now;
    this.emptySinceMs = now;
    this.maxMembers = req.maxMembers ?? this.cfg.maxMembers;
    if (this.maxMembers < 2 || this.maxMembers > 10) this.maxMembers = 5;
    this.hostOnlyControl = false;
    this.members = new Map();
    this.playback = new PlaybackState(this.cfg);
    // Present in the creation response, because waiting for the first socket
    // control can lose the setting before that socket exists.
    if (req.autoplayEnabled !== null && req.autoplayEnabled !== undefined) {
      this.playback.autoplayEnabled = req.autoplayEnabled;
    }

    const joined = this.join(req, '');
    if (!joined.ok) {
      this.code = '';
      return jsonError(joined.status, joined.code, joined.message);
    }
    await this.persist();
    this.noteMembers();

    return json(201, {
      code: this.code,
      token: joined.member.token,
      you: this.memberWire(joined.member),
      party: this.partyWire(),
    });
  }

  private async handleJoin(request: Request, code: string): Promise<Response> {
    const body = await readJsonBody(request, this.cfg.requestMaxBytes);
    if (!body.ok) return body.response;
    const validated = validateJoinRequest(body.value);
    if (!validated.ok) return jsonError(422, 'validation_error', validated.message);

    if (this.code === '' || this.code !== code) return jsonError(404, 'no_such_party', 'No party with that code.');

    // The credential travels in the Authorization header: a device id alone
    // does not reclaim a membership.
    const joined = this.join(validated.value, parseBearerToken(request));
    if (!joined.ok) return jsonError(joined.status, joined.code, joined.message);

    await this.persist();
    this.noteMembers();

    return json(200, {
      code: this.code,
      token: joined.member.token,
      you: this.memberWire(joined.member),
      party: this.partyWire(),
    });
  }

  private async handleGet(request: Request, code: string): Promise<Response> {
    const token = parseBearerToken(request);
    if (token === '') return jsonError(401, 'unauthorized', 'Missing bearer token.');
    if (this.code === '' || this.code !== code) return jsonError(404, 'no_such_party', 'No party with that code.');
    if (!this.authenticate(token)) return jsonError(401, 'bad_token', 'This device is not a member of that party.');
    return json(200, this.partyWire());
  }

  /** Who is in a party, without a token and without joining it. */
  private async handlePreview(request: Request, code: string): Promise<Response> {
    if (this.code === '' || this.code !== code) return jsonError(404, 'no_such_party', 'No party with that code.');
    const ordered = [...this.members.values()].sort((a, b) => a.joinedAtMs - b.joinedAtMs);
    let hostName = '';
    const members = ordered.map((m) => {
      if (m.isHost) hostName = m.displayName;
      return { displayName: m.displayName, avatarUrl: m.avatarUrl, isHost: m.isHost };
    });
    return json(200, {
      code: this.code,
      hostName,
      memberCount: this.members.size,
      maxMembers: this.maxMembers,
      isFull: this.members.size >= this.maxMembers,
      members,
    });
  }

  private async handleLeave(request: Request, code: string): Promise<Response> {
    const token = parseBearerToken(request);
    if (token === '') return jsonError(401, 'unauthorized', 'Missing bearer token.');
    if (this.code === '' || this.code !== code) return jsonError(404, 'no_such_party', 'No party with that code.');
    const member = this.authenticate(token);
    if (!member) return jsonError(401, 'bad_token', 'This device is not a member of that party.');

    const memberId = member.memberId;
    this.remove(memberId);
    await this.persist();
    this.noteMembers();

    this.sendTo(memberId, { type: Frame.Bye, reason: 'left' });
    this.closeMember(memberId);
    this.broadcast(this.membersFrame());

    return json(200, { ok: true });
  }

  // -------------------------------------------------------------- WebSocket --

  private async handleSocket(request: Request, code: string): Promise<Response> {
    // Same rule as the Go upgrader: a browser must come from a named origin,
    // and a native client sends no Origin at all.
    const origin = request.headers.get('Origin');
    if (origin !== null && !isAllowedOrigin(origin, this.cfg)) return plain(403, 'origin not allowed');

    const token = this.socketToken(request);
    if (token === '') return plain(401, 'missing token');
    if (this.code === '' || this.code !== code) return plain(404, 'no such party');
    const member = this.authenticate(token);
    if (!member) return plain(401, 'bad token');

    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];

    server.serializeAttachment({ memberId: member.memberId } satisfies SocketAttachment);
    this.ctx.acceptWebSocket(server, [member.memberId]);

    this.markConnected(member, true);
    await this.persist();

    // One live socket per member, as hub.Attach enforces: a device that
    // reconnects replaces its old connection rather than leaving a ghost.
    for (const other of this.ctx.getWebSockets(member.memberId)) {
      if (other !== server) this.safeClose(other, 1000, 'replaced');
    }

    this.send(server, {
      type: Frame.Welcome,
      you: this.memberWire(member),
      party: this.partyWire(),
      serverMs: nowMs(),
    });
    this.broadcast(this.membersFrame());
    await this.scheduleAlarm();

    // Browsers cannot set an Authorization header on a handshake, so they offer
    // the token as a subprotocol instead; the server answers with the protocol
    // name alone, never the token. Native clients send no subprotocol.
    const chosen = this.offeredProtocol(request);
    const headers: Record<string, string> = {};
    if (chosen !== '') headers['Sec-WebSocket-Protocol'] = chosen;

    return new Response(null, { status: 101, webSocket: client, headers } as ResponseInit);
  }

  private socketToken(request: Request): string {
    const bearer = parseBearerToken(request);
    if (bearer !== '') return bearer;
    const header = request.headers.get('Sec-WebSocket-Protocol') ?? '';
    for (const raw of header.split(',')) {
      const proto = raw.trim();
      for (const prefix of [SOCKET_TOKEN_PREFIX, SOCKET_TOKEN_PREFIX_LEGACY]) {
        if (proto.startsWith(prefix)) return proto.slice(prefix.length);
      }
    }
    return '';
  }

  private offeredProtocol(request: Request): string {
    const header = request.headers.get('Sec-WebSocket-Protocol') ?? '';
    const offered = header.split(',').map((p) => p.trim()).filter((p) => p !== '');
    if (offered.includes(SOCKET_PROTOCOL)) return SOCKET_PROTOCOL;
    if (offered.includes(SOCKET_PROTOCOL_LEGACY)) return SOCKET_PROTOCOL_LEGACY;
    return '';
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    if (typeof message !== 'string') return;
    let frame: Record<string, unknown>;
    try {
      const parsed = JSON.parse(message);
      if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) return;
      frame = parsed as Record<string, unknown>;
    } catch {
      return;
    }

    const kind = typeof frame.type === 'string' ? frame.type : '';
    if (kind === '') return;

    const att = ws.deserializeAttachment() as SocketAttachment | null;
    const member = att ? this.members.get(att.memberId) : undefined;
    if (!member) {
      this.send(ws, { type: Frame.Error, error: 'bad_token', message: 'This device is not a member of that party.' });
      this.safeClose(ws, 1000, 'gone');
      return;
    }

    if (!this.spendFrameBudget(member)) {
      this.send(ws, { type: Frame.Error, error: 'rate_limited', message: 'Too many messages at once.' });
      return;
    }
    member.lastSeenMs = nowMs();

    switch (kind) {
      case Frame.Ping:
        this.send(ws, { type: Frame.Pong, clientMs: frame.clientMs ?? null, serverMs: nowMs() });
        return;

      case Frame.Sync:
        this.send(ws, this.stateFrame());
        return;

      case Frame.SyncQueue:
        this.send(ws, this.queueFrame());
        return;

      case Frame.Report:
        // Monitoring only, exactly as on the Go server: a party is never
        // averaged towards a straggler on a bad connection.
        return;

      case Frame.Control: {
        if (!this.spendControlBudget(member)) {
          this.send(ws, { type: Frame.Error, error: 'rate_limited', message: 'Too many controls at once.' });
          return;
        }
        const queueBefore = this.playback.queueSeq;
        const action = typeof frame.action === 'string' ? frame.action : '';
        const result = this.applyControl(member, action, frame);
        if (result.ok) {
          this.touchedAtMs = nowMs();
          // A queue change goes out before the state that points into it.
          if (this.playback.queueSeq !== queueBefore) this.broadcast(this.queueFrame());
          this.broadcast(this.stateFrame());
          if (action === Action.Kick || action === Action.SetMaxMembers || action === Action.SetHostOnlyControl) {
            this.broadcast(this.membersFrame());
          }
          this.broadcast(this.activityFrame(member, action, frame));
          await this.persist();
          if (action === Action.Kick) this.noteMembers();
        } else if (result.code !== '') {
          this.send(ws, { type: Frame.Error, error: result.code, message: result.message });
        }
        return;
      }

      default:
        return;
    }
  }

  async webSocketClose(ws: WebSocket, code: number, reason: string, wasClean: boolean): Promise<void> {
    const att = ws.deserializeAttachment() as SocketAttachment | null;
    const member = att ? this.members.get(att.memberId) : undefined;
    const stillConnected = member
      ? this.ctx.getWebSockets(member.memberId).filter((s) => s !== ws).length > 0
      : false;
    if (member && !stillConnected) {
      // A dropped socket is not a departure: the membership survives the grace
      // period, which is what makes a tunnel or a screen-off invisible.
      member.connected = false;
      member.lastSeenMs = nowMs();
      this.touchedAtMs = nowMs();
      this.refreshEmptiness();
      await this.persist();
      this.broadcast(this.membersFrame());
    }
    if (code >= 1000 && code < 5000 && ![1004, 1005, 1006, 1015].includes(code)) {
      this.safeClose(ws, code, reason);
    } else {
      this.safeClose(ws);
    }
    await this.scheduleAlarm();
  }

  async webSocketError(ws: WebSocket): Promise<void> {
    this.safeClose(ws);
  }

  // ------------------------------------------------------------------ alarm --

  async alarm(): Promise<void> {
    const now = nowMs();

    // 1. Re-state the truth to everyone connected.
    if (this.ctx.getWebSockets().length > 0) this.broadcast(this.stateFrame());

    // 2. Sweep members whose grace ran out.
    const gone: Member[] = [];
    for (const m of this.members.values()) {
      if (!m.connected && now - m.lastSeenMs > this.cfg.disconnectGraceMs) gone.push(m);
    }
    if (gone.length > 0) {
      for (const m of gone) this.remove(m.memberId);
      await this.persist();
      this.noteMembers();
      this.broadcast(this.membersFrame());
    }

    // 3. Drop the party when its life is over.
    if (this.isExpired(now)) {
      for (const ws of this.ctx.getWebSockets()) this.safeClose(ws, 1000, 'expired');
      const code = this.code;
      await this.ctx.storage.deleteAll();
      this.code = '';
      this.createdAtMs = 0;
      this.members = new Map();
      this.emptySinceMs = null;
      this.playback = new PlaybackState(this.cfg);
      this.noteExpired(code);
      return;
    }

    await this.scheduleAlarm();
  }

  private isExpired(now: number): boolean {
    if (this.code === '') return false;
    if (now - this.createdAtMs > this.cfg.partyMaxAgeMs) return true;
    if (this.emptySinceMs !== null) return now - this.emptySinceMs > this.cfg.emptyPartyTtlMs;
    return false;
  }

  private noteExpired(code: string): void {
    if (code === '') return;
    const stub = this.env.SERVICE.get(this.env.SERVICE.idFromName('service'));
    this.ctx.waitUntil(
      stub
        .fetch('https://service/__party', {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ code, members: 0, createdAtMs: 0 }),
        })
        .then(() => undefined)
        .catch(() => undefined),
    );
  }

  /**
   * One alarm covers both jobs: the heartbeat while anybody is connected, and
   * the next deadline after that. Nothing else keeps a timer, which is what
   * lets the object hibernate between beats.
   */
  private async scheduleAlarm(): Promise<void> {
    if (this.code === '') return;
    const now = nowMs();
    let next: number;
    if (this.ctx.getWebSockets().length > 0) {
      next = now + this.cfg.stateHeartbeatMs;
    } else {
      next = Number.POSITIVE_INFINITY;
      for (const m of this.members.values()) {
        if (!m.connected) next = Math.min(next, m.lastSeenMs + this.cfg.disconnectGraceMs);
      }
      if (this.emptySinceMs !== null) next = Math.min(next, this.emptySinceMs + this.cfg.emptyPartyTtlMs);
      next = Math.min(next, this.createdAtMs + this.cfg.partyMaxAgeMs);
      if (!Number.isFinite(next)) return;
      if (next < now + 1000) next = now + 1000;
    }
    const current = await this.ctx.storage.getAlarm();
    if (current === null || Math.abs(current - next) > 500) await this.ctx.storage.setAlarm(next);
  }

  // ------------------------------------------------------------- membership --

  /** Mirrors Party.Join, including its two refusal shapes. */
  private join(req: JoinRequest, rejoinToken: string): JoinOutcome {
    const now = nowMs();
    for (const m of this.members.values()) {
      if (m.deviceId === req.deviceId) {
        if (!tokenMatches(m.token, rejoinToken)) {
          // Nothing is mutated on this path: a wrong credential must leave the
          // membership exactly as it was.
          return {
            ok: false,
            status: 401,
            code: 'rejoin_denied',
            message: 'This device is already in that party. Rejoin from the app it was joined from.',
          };
        }
        m.displayName = req.displayName;
        // Same rule as a track's artwork: a member brings a URL that every
        // other member's phone will fetch, so only one the server trusts is kept.
        m.avatarUrl = safeArtworkUrl(req.avatarUrl) ?? null;
        m.userId = req.userId;
        m.lastSeenMs = now;
        this.touchedAtMs = now;
        return { ok: true, member: m };
      }
    }

    if (this.members.size >= this.maxMembers) {
      return {
        ok: false,
        status: 409,
        code: 'party_full',
        message: `This party is full (${this.maxMembers} devices).`,
      };
    }

    const member: Member = {
      memberId: randomHex(8),
      userId: req.userId,
      deviceId: req.deviceId,
      displayName: req.displayName,
      avatarUrl: safeArtworkUrl(req.avatarUrl) ?? null,
      token: randomHex(24),
      isHost: this.members.size === 0,
      connected: false,
      joinedAtMs: now,
      lastSeenMs: now,
      controlBudget: this.cfg.controlRatePerSecond,
      controlBudgetAtMs: now,
      frameBudget: this.cfg.frameRatePerSecond,
      frameBudgetAtMs: now,
    };
    this.members.set(member.memberId, member);
    this.touchedAtMs = now;
    return { ok: true, member };
  }

  private authenticate(token: string): Member | null {
    for (const m of this.members.values()) {
      if (tokenMatches(m.token, token)) return m;
    }
    return null;
  }

  private remove(memberId: string): Member | null {
    const m = this.members.get(memberId);
    if (!m) return null;
    this.members.delete(memberId);
    if (m.isHost && this.members.size > 0) {
      // The Go server promotes whichever member its map yields first; taking
      // the earliest to join is the same rule with a stable answer.
      const next = [...this.members.values()].sort((a, b) => a.joinedAtMs - b.joinedAtMs)[0];
      next.isHost = true;
    }
    this.touchedAtMs = nowMs();
    this.refreshEmptiness();
    return m;
  }

  private markConnected(member: Member, connected: boolean): void {
    member.connected = connected;
    member.lastSeenMs = nowMs();
    this.touchedAtMs = nowMs();
    this.refreshEmptiness();
  }

  private refreshEmptiness(): void {
    let anyConnected = false;
    for (const m of this.members.values()) {
      if (m.connected) {
        anyConnected = true;
        break;
      }
    }
    if (anyConnected) this.emptySinceMs = null;
    else if (this.emptySinceMs === null) this.emptySinceMs = nowMs();
  }

  private mayControl(member: Member): boolean {
    return !this.hostOnlyControl || member.isHost;
  }

  private spendControlBudget(member: Member): boolean {
    const now = nowMs();
    let elapsedS = (now - member.controlBudgetAtMs) / 1000;
    if (elapsedS < 0) elapsedS = 0;
    member.controlBudget += elapsedS * this.cfg.controlRatePerSecond;
    if (member.controlBudget > this.cfg.controlRatePerSecond) member.controlBudget = this.cfg.controlRatePerSecond;
    member.controlBudgetAtMs = now;
    if (member.controlBudget < 1) return false;
    member.controlBudget -= 1;
    return true;
  }

  private spendFrameBudget(member: Member): boolean {
    const now = nowMs();
    let elapsedS = (now - member.frameBudgetAtMs) / 1000;
    if (elapsedS < 0) elapsedS = 0;
    member.frameBudget += elapsedS * this.cfg.frameRatePerSecond;
    if (member.frameBudget > this.cfg.frameRatePerSecond) member.frameBudget = this.cfg.frameRatePerSecond;
    member.frameBudgetAtMs = now;
    if (member.frameBudget < 1) return false;
    member.frameBudget -= 1;
    return true;
  }

  // ---------------------------------------------------------------- controls --

  private applyControl(
    member: Member,
    action: string,
    frame: Record<string, unknown>,
  ): { ok: true } | { ok: false; code: string; message: string } {
    // Enforced here rather than left to the clients: an app that hides its own
    // next button is a courtesy, this is what actually stops a listener.
    if (CONTROL_ACTIONS.has(action) && !this.mayControl(member)) {
      return { ok: false, code: 'host_only', message: 'Only the host can control the music in this party.' };
    }

    const posPtr = typeof frame.positionMs === 'number' && Number.isFinite(frame.positionMs)
      ? Math.trunc(frame.positionMs)
      : null;
    const memberId = member.memberId;

    switch (action) {
      case Action.Play:
        this.playback.play(memberId, posPtr);
        return { ok: true };

      case Action.Pause:
        this.playback.pause(memberId, posPtr);
        return { ok: true };

      case Action.Seek:
        if (posPtr === null) return { ok: false, code: 'missing_position', message: 'seek requires positionMs' };
        this.playback.seek(memberId, posPtr);
        return { ok: true };

      case Action.SetTrack: {
        const track = trackFromWire(frame.track);
        if (!track) return { ok: false, code: 'invalid_track', message: 'Track must include videoId' };
        const pos = posPtr ?? 0;
        const isPlaying = typeof frame.isPlaying === 'boolean' ? frame.isPlaying : true;
        const qIndex = typeof frame.queueIndex === 'number' && Number.isFinite(frame.queueIndex)
          ? Math.trunc(frame.queueIndex)
          : null;
        this.playback.setTrack(memberId, track, pos, isPlaying, qIndex, member.displayName);
        return { ok: true };
      }

      case Action.SetQueue: {
        const itemsRaw = Array.isArray(frame.queue) ? frame.queue : [];
        const tracks: Track[] = [];
        for (const item of itemsRaw) {
          const t = trackFromWire(item);
          if (t) tracks.push(t);
        }
        const qIdx = typeof frame.queueIndex === 'number' && Number.isFinite(frame.queueIndex)
          ? Math.trunc(frame.queueIndex)
          : -1;
        this.playback.setQueue(memberId, tracks, qIdx);
        return { ok: true };
      }

      case Action.QueueAdd: {
        const tracksToAdd: Track[] = [];
        const single = trackFromWire(frame.track);
        if (single) {
          tracksToAdd.push(single);
        } else if (Array.isArray(frame.tracks)) {
          for (const item of frame.tracks) {
            const t = trackFromWire(item);
            if (t) tracksToAdd.push(t);
          }
        }
        const playNext = frame.playNext === true;
        const [ok, reason] = this.playback.addUpcoming(memberId, tracksToAdd, playNext);
        if (!ok) {
          if (reason === 'queue_full') {
            return {
              ok: false,
              code: 'queue_full',
              message: `Queue is full (maximum ${this.cfg.maxUpcomingQueue} upcoming songs).`,
            };
          }
          return { ok: false, code: reason, message: 'Could not add track to queue.' };
        }
        return { ok: true };
      }

      case Action.QueueRemove: {
        let videoId = typeof frame.videoId === 'string' ? frame.videoId : '';
        if (videoId === '' && typeof frame.index === 'number' && Number.isFinite(frame.index)) {
          const idx = Math.trunc(frame.index);
          if (idx >= 0 && idx < this.playback.queue.length) videoId = this.playback.queue[idx].videoId;
        }
        if (videoId === '') {
          return { ok: false, code: 'missing_track', message: 'queueRemove requires videoId or index' };
        }
        if (!this.playback.removeUpcoming(memberId, videoId)) {
          return { ok: false, code: 'not_found', message: 'Track is not in the upcoming queue' };
        }
        return { ok: true };
      }

      case Action.QueueClear:
        if (!this.playback.clearUpcoming(memberId)) {
          return { ok: false, code: 'no_upcoming', message: 'No upcoming tracks to clear' };
        }
        return { ok: true };

      case Action.QueueMove: {
        const hasFrom = typeof frame.fromIndex === 'number' && Number.isFinite(frame.fromIndex);
        const hasTo = typeof frame.toIndex === 'number' && Number.isFinite(frame.toIndex);
        if (!hasFrom || !hasTo) {
          return { ok: false, code: 'missing_indices', message: 'queueMove requires fromIndex and toIndex' };
        }
        const videoId = typeof frame.videoId === 'string' ? frame.videoId : '';
        const moved = this.playback.moveUpcoming(
          memberId,
          Math.trunc(frame.fromIndex as number),
          Math.trunc(frame.toIndex as number),
          videoId,
        );
        if (!moved) return { ok: false, code: 'invalid_move', message: 'Invalid queue move indices' };
        return { ok: true };
      }

      case Action.Next:
        if (!this.playback.step(memberId, 1, member.displayName)) {
          return { ok: false, code: 'end_of_queue', message: 'Already at the end of the queue.' };
        }
        return { ok: true };

      case Action.Previous:
        if (!this.playback.step(memberId, -1, member.displayName)) {
          return { ok: false, code: 'start_of_queue', message: 'Already at the beginning of the queue.' };
        }
        return { ok: true };

      case Action.SetMaxMembers: {
        if (typeof frame.maxMembers !== 'number' || !Number.isFinite(frame.maxMembers)) {
          return { ok: false, code: 'invalid_capacity', message: 'Choose a party size between 2 and 10.' };
        }
        if (!member.isHost) {
          return { ok: false, code: 'host_only', message: 'Only the host can change the party size.' };
        }
        const value = Math.trunc(frame.maxMembers);
        if (value < 2 || value > 10) {
          return { ok: false, code: 'invalid_capacity', message: 'Party size must be between 2 and 10.' };
        }
        if (value < this.members.size) {
          return {
            ok: false,
            code: 'party_too_small',
            message: 'Party size cannot be smaller than the current member count.',
          };
        }
        this.maxMembers = value;
        this.touchedAtMs = nowMs();
        return { ok: true };
      }

      case Action.SetAutoplay: {
        if (typeof frame.enabled !== 'boolean') {
          return { ok: false, code: 'invalid_autoplay', message: 'AutoPlay must be enabled or disabled.' };
        }
        this.playback.setAutoplay(memberId, frame.enabled);
        return { ok: true };
      }

      case Action.SetHostOnlyControl: {
        if (typeof frame.enabled !== 'boolean') {
          return {
            ok: false,
            code: 'invalid_control_policy',
            message: 'Host-only control must be enabled or disabled.',
          };
        }
        if (!member.isHost) {
          return { ok: false, code: 'host_only', message: 'Only the host can change who controls the music.' };
        }
        this.hostOnlyControl = frame.enabled;
        this.touchedAtMs = nowMs();
        return { ok: true };
      }

      case Action.Kick: {
        const targetId = typeof frame.memberId === 'string' ? frame.memberId : '';
        if (!member.isHost) return { ok: false, code: 'host_only', message: 'Only the host can remove listeners.' };
        if (targetId === '' || targetId === memberId) {
          return { ok: false, code: 'invalid_member', message: 'Choose another listener to remove.' };
        }
        if (this.remove(targetId) === null) {
          return { ok: false, code: 'not_found', message: 'That listener is no longer in this party.' };
        }
        this.sendTo(targetId, {
          type: Frame.Bye,
          reason: 'kicked',
          message: 'The host removed you from this party.',
        });
        this.closeMember(targetId);
        return { ok: true };
      }

      default:
        return { ok: false, code: 'unknown_action', message: `Unknown control action '${action}'` };
    }
  }

  // ------------------------------------------------------------------ frames --

  private stateFrame(): Record<string, unknown> {
    const now = nowMs();
    return { type: Frame.State, playback: this.playback.toWire(now), serverMs: now };
  }

  private queueFrame(): Record<string, unknown> {
    return { type: Frame.Queue, queue: this.playback.queueToWire(), serverMs: nowMs() };
  }

  private membersFrame(): Record<string, unknown> {
    return {
      type: Frame.Members,
      members: [...this.members.values()].map((m) => this.memberWire(m)),
      maxMembers: this.maxMembers,
      hostOnlyControl: this.hostOnlyControl,
      serverMs: nowMs(),
    };
  }

  private activityFrame(member: Member, action: string, frame: Record<string, unknown>): Record<string, unknown> {
    const titleOf = (raw: unknown): string => {
      if (raw === null || typeof raw !== 'object') return '';
      const t = (raw as Record<string, unknown>).title;
      return typeof t === 'string' ? t : '';
    };
    let detail = action;
    switch (action) {
      case Action.SetTrack: {
        const title = titleOf(frame.track);
        if (title !== '') detail = `Changed the song to "${title}"`;
        break;
      }
      case Action.QueueAdd: {
        const tracks = Array.isArray(frame.tracks) ? frame.tracks : [];
        if (tracks.length > 0) {
          const title = titleOf(tracks[0]);
          if (title !== '') {
            detail =
              tracks.length === 1
                ? `Added "${title}" to the queue`
                : `Added "${title}" and ${tracks.length - 1} more to the queue`;
          }
        }
        break;
      }
      case Action.SetQueue: {
        const tracks = Array.isArray(frame.queue) ? frame.queue : [];
        detail = `Replaced the queue with ${tracks.length} tracks`;
        break;
      }
      case Action.QueueRemove: detail = 'Removed a track from the queue'; break;
      case Action.QueueClear: detail = 'Cleared upcoming tracks'; break;
      case Action.QueueMove: detail = 'Reordered the upcoming queue'; break;
      case Action.Next: detail = 'Skipped to the next song'; break;
      case Action.Previous: detail = 'Went back to the previous song'; break;
      case Action.Play: detail = 'Started playback'; break;
      case Action.Pause: detail = 'Paused playback'; break;
      case Action.Seek: detail = 'Changed the playback position'; break;
      case Action.Kick: detail = 'Removed a listener from the party'; break;
      case Action.SetMaxMembers: detail = 'Changed the party size'; break;
      case Action.SetAutoplay: detail = 'Changed AutoPlay'; break;
      default: break;
    }
    return { type: Frame.Activity, action, by: member.displayName, detail, atMs: nowMs() };
  }

  private memberWire(m: Member): Record<string, unknown> {
    return {
      memberId: m.memberId,
      userId: m.userId,
      displayName: m.displayName,
      avatarUrl: m.avatarUrl,
      isHost: m.isHost,
      connected: m.connected,
      joinedAtMs: m.joinedAtMs,
      lastSeenMs: m.lastSeenMs,
    };
  }

  /** The full snapshot: what welcome carries and GET /api/parties/{code} returns. */
  private partyWire(): Record<string, unknown> {
    const now = nowMs();
    const ordered = [...this.members.values()].sort((a, b) => a.joinedAtMs - b.joinedAtMs);
    return {
      code: this.code,
      createdAtMs: this.createdAtMs,
      maxMembers: this.maxMembers,
      hostOnlyControl: this.hostOnlyControl,
      members: ordered.map((m) => this.memberWire(m)),
      playback: this.playback.toWire(now),
      queue: this.playback.queueToWire(),
      serverMs: now,
    };
  }

  // ------------------------------------------------------------------ sockets --

  private send(ws: WebSocket, payload: unknown): void {
    try {
      ws.send(JSON.stringify(payload));
    } catch {
      // A socket that died between the frame being built and sent is already
      // on its way through webSocketClose; nothing to do here.
    }
  }

  private sendTo(memberId: string, payload: unknown): void {
    for (const ws of this.ctx.getWebSockets(memberId)) this.send(ws, payload);
  }

  private broadcast(payload: unknown): void {
    for (const ws of this.ctx.getWebSockets()) this.send(ws, payload);
  }

  private closeMember(memberId: string): void {
    for (const ws of this.ctx.getWebSockets(memberId)) this.safeClose(ws, 1000, 'bye');
  }

  private safeClose(ws: WebSocket, code?: number, reason?: string): void {
    try {
      if (code === undefined) ws.close();
      else ws.close(code, reason);
    } catch {
      // Already closing.
    }
  }
}
