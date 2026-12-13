/**
 * Frame types, control actions and the join payload.
 * Mirrors backend/protocol/protocol.go. Nothing here is invented: every name
 * is the one the Go server puts on the wire and the app parses.
 */
export const Frame = {
  // server -> client
  Welcome: 'welcome',
  State: 'state',
  Queue: 'queue',
  Members: 'members',
  Pong: 'pong',
  Error: 'error',
  Bye: 'bye',
  Activity: 'activity',
  // client -> server
  Ping: 'ping',
  Control: 'control',
  Sync: 'sync',
  SyncQueue: 'syncQueue',
  Report: 'report',
} as const;

export const Action = {
  Play: 'play',
  Pause: 'pause',
  Seek: 'seek',
  SetTrack: 'setTrack',
  SetQueue: 'setQueue',
  QueueAdd: 'queueAdd',
  QueueRemove: 'queueRemove',
  QueueClear: 'queueClear',
  QueueMove: 'queueMove',
  Next: 'next',
  Previous: 'previous',
  Kick: 'kick',
  SetMaxMembers: 'setMaxMembers',
  SetAutoplay: 'setAutoplay',
  SetHostOnlyControl: 'setHostOnlyControl',
} as const;

/**
 * The actions `hostOnlyControl` restricts to the host. Membership actions are
 * deliberately absent: kick and setMaxMembers are already host-only, and
 * setHostOnlyControl has to stay reachable by the host to be turned back off.
 */
export const CONTROL_ACTIONS: ReadonlySet<string> = new Set([
  Action.Play,
  Action.Pause,
  Action.Seek,
  Action.SetTrack,
  Action.SetQueue,
  Action.QueueAdd,
  Action.QueueRemove,
  Action.QueueClear,
  Action.QueueMove,
  Action.Next,
  Action.Previous,
  Action.SetAutoplay,
]);

export type Track = {
  videoId: string;
  title: string;
  artist: string;
  thumbnailUrl?: string;
  durationMs?: number;
  fromAutoplay: boolean;
};

export type JoinRequest = {
  userId: string;
  deviceId: string;
  displayName: string;
  avatarUrl?: string | null;
  maxMembers?: number | null;
  autoplayEnabled?: boolean | null;
};

export type ValidationResult =
  | { ok: true; value: JoinRequest }
  | { ok: false; message: string };

/** Byte length, as Go's len() counts it. */
function byteLength(s: string): number {
  return new TextEncoder().encode(s).length;
}

/**
 * Mirrors JoinRequest.Validate, including its error strings, so a rejected
 * join reads the same on a client that logs the message.
 */
export function validateJoinRequest(raw: unknown): ValidationResult {
  if (raw === null || typeof raw !== 'object' || Array.isArray(raw)) {
    return { ok: false, message: 'userId must be between 1 and 128 characters' };
  }
  const body = raw as Record<string, unknown>;

  const userId = typeof body.userId === 'string' ? body.userId.trim() : '';
  if (userId.length === 0 || byteLength(userId) > 128) {
    return { ok: false, message: 'userId must be between 1 and 128 characters' };
  }

  const deviceId = typeof body.deviceId === 'string' ? body.deviceId.trim() : '';
  if (deviceId.length === 0 || byteLength(deviceId) > 128) {
    return { ok: false, message: 'deviceId must be between 1 and 128 characters' };
  }

  const displayName = typeof body.displayName === 'string' ? body.displayName.trim() : '';
  if (displayName.length === 0 || byteLength(displayName) > 80) {
    return { ok: false, message: 'displayName must be between 1 and 80 characters' };
  }

  let avatarUrl: string | null = null;
  if (typeof body.avatarUrl === 'string') {
    const trimmed = body.avatarUrl.trim();
    if (trimmed.length === 0) {
      avatarUrl = null;
    } else if (byteLength(trimmed) > 1000) {
      return { ok: false, message: 'avatarUrl must not exceed 1000 characters' };
    } else if (!trimmed.startsWith('http://') && !trimmed.startsWith('https://')) {
      return { ok: false, message: 'avatarUrl must be an http(s) URL' };
    } else {
      avatarUrl = trimmed;
    }
  }

  let maxMembers: number | null = null;
  if (typeof body.maxMembers === 'number' && Number.isFinite(body.maxMembers)) {
    if (body.maxMembers < 2 || body.maxMembers > 10) {
      return { ok: false, message: 'maxMembers must be between 2 and 10' };
    }
    maxMembers = Math.trunc(body.maxMembers);
  }

  let autoplayEnabled: boolean | null = null;
  if (typeof body.autoplayEnabled === 'boolean') autoplayEnabled = body.autoplayEnabled;

  return {
    ok: true,
    value: { userId, deviceId, displayName, avatarUrl, maxMembers, autoplayEnabled },
  };
}
