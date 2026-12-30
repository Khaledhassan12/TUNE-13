/**
 * Environment knobs, with the same names and the same defaults as
 * backend/config/config.go. Every one is optional.
 */
export interface Env {
  PARTY_ROOM: DurableObjectNamespace;
  SERVICE: DurableObjectNamespace;

  MAX_MEMBERS?: string;
  STATE_HEARTBEAT_MS?: string;
  PLAY_LEAD_MS?: string;
  MAX_UPCOMING_QUEUE?: string;
  MAX_QUEUE_LENGTH?: string;
  DISCONNECT_GRACE_MS?: string;
  EMPTY_PARTY_TTL_MS?: string;
  PARTY_MAX_AGE_MS?: string;
  CONTROL_RATE_PER_SECOND?: string;
  FRAME_RATE_PER_SECOND?: string;
  MAX_PARTIES?: string;
  CREATE_RATE_PER_MINUTE?: string;
  JOIN_RATE_PER_MINUTE?: string;
  PREVIEW_RATE_PER_MINUTE?: string;
  INVITE_RATE_PER_MINUTE?: string;
  RATE_LIMIT_MAX_ENTRIES?: string;
  REQUEST_MAX_BYTES?: string;
  WEBSOCKET_MAX_BYTES?: string;
  CONNECTION_IDLE_MS?: string;
  ALLOWED_ORIGINS?: string;
  PRESENCE_INTERVAL_SEC?: string;
  PRESENCE_GRACE_SEC?: string;
  PRESENCE_MAX_ENTRIES?: string;
  PRESENCE_PINGS_PER_MINUTE?: string;
  PRESENCE_RATE_LIMIT_MAX_IPS?: string;
}

export type Config = {
  maxMembers: number;
  stateHeartbeatMs: number;
  playLeadMs: number;
  maxUpcomingQueue: number;
  maxQueueLength: number;
  disconnectGraceMs: number;
  emptyPartyTtlMs: number;
  partyMaxAgeMs: number;
  controlRatePerSecond: number;
  frameRatePerSecond: number;
  maxParties: number;
  createRatePerMinute: number;
  joinRatePerMinute: number;
  previewRatePerMinute: number;
  inviteRatePerMinute: number;
  rateLimitMaxEntries: number;
  requestMaxBytes: number;
  websocketMaxBytes: number;
  connectionIdleMs: number;
  allowedOrigins: string[];
  presenceIntervalSec: number;
  presenceGraceSec: number;
  presenceMaxEntries: number;
  presencePingsPerMinute: number;
  presenceRateLimitMaxIps: number;
};

function num(env: Record<string, unknown>, key: string, fallback: number): number {
  const raw = env[key];
  if (typeof raw !== 'string' || raw.trim() === '') return fallback;
  const parsed = Number.parseInt(raw.trim(), 10);
  return Number.isFinite(parsed) ? parsed : fallback;
}

function csv(env: Record<string, unknown>, key: string, fallback: string): string[] {
  const raw = typeof env[key] === 'string' && (env[key] as string) !== '' ? (env[key] as string) : fallback;
  if (raw === '') return [];
  return raw
    .split(',')
    .map((s) => s.trim())
    .filter((s) => s !== '');
}

export function readConfig(env: Env): Config {
  const e = env as unknown as Record<string, unknown>;
  const maxUpcomingQueue = num(e, 'MAX_UPCOMING_QUEUE', 25);
  return {
    maxMembers: num(e, 'MAX_MEMBERS', 5),
    // 15s, not the Go default of 5s. On Workers a 5-second alarm keeps the
    // Durable Object from ever going idle for the 10 seconds hibernation
    // needs, so the room is billed for every second it is open. 15s lets it
    // hibernate between beats. Nothing in the app depends on the cadence: the
    // state frame is a re-statement, and clock sync is the client's own
    // ping/pong. Set STATE_HEARTBEAT_MS=5000 for byte-identical behaviour.
    stateHeartbeatMs: num(e, 'STATE_HEARTBEAT_MS', 15000),
    playLeadMs: num(e, 'PLAY_LEAD_MS', 350),
    maxUpcomingQueue,
    maxQueueLength: num(e, 'MAX_QUEUE_LENGTH', 1 + maxUpcomingQueue),
    disconnectGraceMs: num(e, 'DISCONNECT_GRACE_MS', 45000),
    emptyPartyTtlMs: num(e, 'EMPTY_PARTY_TTL_MS', 120000),
    partyMaxAgeMs: num(e, 'PARTY_MAX_AGE_MS', 12 * 60 * 60 * 1000),
    controlRatePerSecond: num(e, 'CONTROL_RATE_PER_SECOND', 25),
    frameRatePerSecond: num(e, 'FRAME_RATE_PER_SECOND', 30),
    maxParties: num(e, 'MAX_PARTIES', 50),
    createRatePerMinute: num(e, 'CREATE_RATE_PER_MINUTE', 2),
    // The two endpoints that answer "is there a party behind this code". The
    // join is what a guessing script drives; the preview is the cheaper one to
    // drive, since it needs no token and no device slot, so it gets less room.
    joinRatePerMinute: num(e, 'JOIN_RATE_PER_MINUTE', 20),
    previewRatePerMinute: num(e, 'PREVIEW_RATE_PER_MINUTE', 12),
    // The third way to ask whether a code exists: the invite landing page. It
    // answers the preview's question and adds the song, so it belongs behind a
    // counter of the same shape. 20 rather than the preview's 12 because this
    // is the page a shared link actually opens: a person opens it once, but
    // several people in one house or behind one carrier NAT open the same link
    // from one address, and a real invite must not be refused.
    inviteRatePerMinute: num(e, 'INVITE_RATE_PER_MINUTE', 20),
    // The ceiling on live rows in the per-address table. An address that would
    // need a row past it is refused rather than added: see Service.allow.
    rateLimitMaxEntries: num(e, 'RATE_LIMIT_MAX_ENTRIES', 10000),
    requestMaxBytes: num(e, 'REQUEST_MAX_BYTES', 16 * 1024),
    websocketMaxBytes: num(e, 'WEBSOCKET_MAX_BYTES', 16 * 1024),
    connectionIdleMs: num(e, 'CONNECTION_IDLE_MS', 15 * 60 * 1000),
    allowedOrigins: csv(e, 'ALLOWED_ORIGINS', ''),
    presenceIntervalSec: num(e, 'PRESENCE_INTERVAL_SEC', 300),
    presenceGraceSec: num(e, 'PRESENCE_GRACE_SEC', 90),
    presenceMaxEntries: num(e, 'PRESENCE_MAX_ENTRIES', 200000),
    presencePingsPerMinute: num(e, 'PRESENCE_PINGS_PER_MINUTE', 20),
    presenceRateLimitMaxIps: num(e, 'PRESENCE_RATE_LIMIT_MAX_IPS', 100000),
  };
}

/** No wildcard, by design: native clients send no Origin and stay supported. */
export function isAllowedOrigin(origin: string, cfg: Config): boolean {
  return cfg.allowedOrigins.includes(origin);
}
