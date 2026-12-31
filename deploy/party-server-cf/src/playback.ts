/**
 * PlaybackState: where the party is, and the queue that got it there.
 * A line-for-line port of the playback half of backend/party/party.go.
 *
 * The sync model is the whole design and it is unchanged: the server holds a
 * position and the server time that position was true at, and each device
 * answers "where should I be right now" locally from its own measured offset.
 * Nothing here broadcasts "play now".
 */
import { safeArtworkUrl } from './artwork-hosts';
import { nowMs } from './clock';
import type { Config } from './config';
import type { Track } from './protocol';

export type PlaybackWire = {
  seq: number;
  track: Track | null;
  queueSeq: number;
  queueIndex: number;
  queueLength: number;
  isPlaying: boolean;
  positionMs: number;
  anchorMs: number;
  effectivePositionMs: number;
  updatedBy: string | null;
  startedBy: string | null;
  startedByName: string | null;
  autoplayEnabled: boolean;
  updatedAtMs: number;
};

export type QueueWire = {
  seq: number;
  index: number;
  items: Track[];
};

export type PlaybackSnapshot = {
  track: Track | null;
  queue: Track[];
  queueIndex: number;
  isPlaying: boolean;
  positionMs: number;
  anchorMs: number;
  seq: number;
  queueSeq: number;
  updatedBy: string | null;
  updatedAtMs: number;
  startedBy: string | null;
  startedByName: string | null;
  autoplayEnabled: boolean;
};

/** Mirrors TrackFromWire: truncates, drops empty, and rejects a track with no videoId. */
export function trackFromWire(raw: unknown): Track | null {
  if (raw === null || typeof raw !== 'object' || Array.isArray(raw)) return null;
  const r = raw as Record<string, unknown>;
  let videoId = typeof r.videoId === 'string' ? r.videoId : '';
  if (videoId === '') return null;
  if (videoId.length > 128) videoId = videoId.slice(0, 128);

  let title = typeof r.title === 'string' ? r.title : '';
  if (title.length > 300) title = title.slice(0, 300);

  let artist = typeof r.artist === 'string' ? r.artist : '';
  if (artist.length > 300) artist = artist.slice(0, 300);

  const track: Track = { videoId, title, artist, fromAutoplay: r.fromAutoplay === true };

  // Artwork is the one field a member can put a URL in that other members'
  // phones then fetch, so it is the one field the server does not take on
  // trust: [safeArtworkUrl] keeps it only on a host that serves artwork for a
  // catalogue this app plays from. Dropped here, the clients fall back to the
  // thumbnail the videoId implies (RemoteArtwork.kt:36).
  const artwork = safeArtworkUrl(r.thumbnailUrl);
  if (artwork !== undefined) track.thumbnailUrl = artwork;
  if (typeof r.durationMs === 'number' && r.durationMs > 0) {
    track.durationMs = Math.trunc(r.durationMs);
  }
  return track;
}

/**
 * Finds videoId in the queue closest to `around`: the slot right after it
 * first (the queue moving on), then the one before it (going back), then the
 * nearest copy either way. A queue can hold one track twice, and the first
 * copy from the top is the wrong one as often as not.
 */
function nearestIndexOf(queue: Track[], videoId: string, around: number): number {
  if (around + 1 >= 0 && around + 1 < queue.length && queue[around + 1].videoId === videoId) {
    return around + 1;
  }
  if (around - 1 >= 0 && around - 1 < queue.length && queue[around - 1].videoId === videoId) {
    return around - 1;
  }
  let best = -1;
  let bestDistance = 0;
  for (let i = 0; i < queue.length; i++) {
    if (queue[i].videoId !== videoId) continue;
    let distance = i - around;
    if (distance < 0) distance = -distance * 2 + 1;
    if (best === -1 || distance < bestDistance) {
      best = i;
      bestDistance = distance;
    }
  }
  return best;
}

/**
 * Drops AutoPlay suggestions already waiting after the current track, or
 * repeated within the batch. Hand-queued tracks are never filtered.
 */
function withoutQueuedAutoplay(queue: Track[], queueIndex: number, tracks: Track[]): Track[] {
  const waiting = new Set<string>();
  for (let i = queueIndex + 1; i < queue.length; i++) {
    if (i >= 0) waiting.add(queue[i].videoId);
  }
  const out: Track[] = [];
  for (const t of tracks) {
    if (!t) continue;
    if (t.fromAutoplay) {
      if (waiting.has(t.videoId)) continue;
      waiting.add(t.videoId);
    }
    out.push(t);
  }
  return out;
}

export class PlaybackState {
  track: Track | null = null;
  queue: Track[] = [];
  queueIndex = -1;
  isPlaying = false;
  positionMs = 0;
  anchorMs = 0;
  seq = 0;
  queueSeq = 0;
  updatedBy: string | null = null;
  updatedAtMs = 0;
  startedBy: string | null = null;
  startedByName: string | null = null;
  autoplayEnabled = false;

  constructor(private cfg: Config) {
    const now = nowMs();
    this.anchorMs = now;
    this.updatedAtMs = now;
  }

  static fromSnapshot(snap: PlaybackSnapshot | null, cfg: Config): PlaybackState {
    const p = new PlaybackState(cfg);
    if (!snap) return p;
    p.track = snap.track ?? null;
    p.queue = Array.isArray(snap.queue) ? snap.queue : [];
    p.queueIndex = snap.queueIndex ?? -1;
    p.isPlaying = snap.isPlaying === true;
    p.positionMs = snap.positionMs ?? 0;
    p.anchorMs = snap.anchorMs ?? 0;
    p.seq = snap.seq ?? 0;
    p.queueSeq = snap.queueSeq ?? 0;
    p.updatedBy = snap.updatedBy ?? null;
    p.updatedAtMs = snap.updatedAtMs ?? 0;
    p.startedBy = snap.startedBy ?? null;
    p.startedByName = snap.startedByName ?? null;
    p.autoplayEnabled = snap.autoplayEnabled === true;
    return p;
  }

  toSnapshot(): PlaybackSnapshot {
    return {
      track: this.track,
      queue: this.queue,
      queueIndex: this.queueIndex,
      isPlaying: this.isPlaying,
      positionMs: this.positionMs,
      anchorMs: this.anchorMs,
      seq: this.seq,
      queueSeq: this.queueSeq,
      updatedBy: this.updatedBy,
      updatedAtMs: this.updatedAtMs,
      startedBy: this.startedBy,
      startedByName: this.startedByName,
      autoplayEnabled: this.autoplayEnabled,
    };
  }

  /** Where the party is at a given server time. */
  positionAt(serverMs: number): number {
    if (!this.isPlaying) return this.positionMs;
    let elapsed = serverMs - this.anchorMs;
    if (elapsed < 0) elapsed = 0;
    const pos = this.positionMs + elapsed;
    if (this.track && this.track.durationMs != null && this.track.durationMs > 0) {
      if (pos > this.track.durationMs) return this.track.durationMs;
    }
    return pos;
  }

  private touch(memberId: string | null): void {
    this.seq++;
    this.updatedBy = memberId;
    this.updatedAtMs = nowMs();
  }

  private touchQueue(memberId: string | null): void {
    this.queueSeq++;
    this.updatedBy = memberId;
    this.updatedAtMs = nowMs();
  }

  play(memberId: string | null, positionMs: number | null): void {
    const now = nowMs();
    let startAt = this.positionAt(now);
    if (positionMs !== null) startAt = positionMs;
    if (startAt < 0) startAt = 0;
    this.positionMs = startAt;
    this.isPlaying = true;
    // Anchored slightly ahead so every device aims at one common instant and
    // has time to buffer, instead of each starting when its packet landed.
    this.anchorMs = now + this.cfg.playLeadMs;
    this.touch(memberId);
  }

  pause(memberId: string | null, positionMs: number | null): void {
    const now = nowMs();
    let pauseAt = this.positionAt(now);
    if (positionMs !== null) pauseAt = positionMs;
    if (pauseAt < 0) pauseAt = 0;
    this.positionMs = pauseAt;
    this.isPlaying = false;
    this.anchorMs = now;
    this.touch(memberId);
  }

  seek(memberId: string | null, positionMs: number): void {
    if (positionMs < 0) positionMs = 0;
    this.positionMs = positionMs;
    const lead = this.isPlaying ? this.cfg.playLeadMs : 0;
    this.anchorMs = nowMs() + lead;
    this.touch(memberId);
  }

  setTrack(
    memberId: string | null,
    track: Track | null,
    positionMs: number,
    isPlaying: boolean,
    queueIndex: number | null,
    memberName: string | null,
  ): void {
    this.track = track;
    if (positionMs < 0) positionMs = 0;
    this.positionMs = positionMs;
    this.isPlaying = isPlaying && track !== null;
    const lead = this.isPlaying ? this.cfg.playLeadMs : 0;
    this.anchorMs = nowMs() + lead;

    if (
      queueIndex !== null &&
      queueIndex >= 0 &&
      queueIndex < this.queue.length &&
      track !== null &&
      this.queue[queueIndex].videoId === track.videoId
    ) {
      this.queueIndex = queueIndex;
    } else if (track !== null) {
      this.queueIndex = nearestIndexOf(this.queue, track.videoId, this.queueIndex);
    } else if (queueIndex !== null) {
      this.queueIndex = queueIndex;
    }

    this.startedBy = memberId;
    this.startedByName = memberName;
    this.touch(memberId);
  }

  setQueue(memberId: string | null, queue: Track[], queueIndex: number): void {
    // The sender's own index wins when it names the playing track. Searching
    // from the top instead found the copy of that track already in history
    // whenever it had played before.
    if (this.track !== null) {
      if (queueIndex < 0 || queueIndex >= queue.length || queue[queueIndex].videoId !== this.track.videoId) {
        queueIndex = nearestIndexOf(queue, this.track.videoId, queueIndex);
      }
    }

    if (queueIndex >= 0 && queueIndex < queue.length) {
      const pastAndCurrent = queue.slice(0, queueIndex + 1);
      let endUpcoming = queueIndex + 1 + this.cfg.maxUpcomingQueue;
      if (endUpcoming > queue.length) endUpcoming = queue.length;
      const upcoming = queue.slice(queueIndex + 1, endUpcoming);
      this.queue = [...pastAndCurrent, ...upcoming];
      this.queueIndex = queueIndex;
    } else {
      const maxLen = Math.min(this.cfg.maxQueueLength, queue.length);
      this.queue = queue.slice(0, maxLen);
      this.queueIndex = queueIndex >= 0 && queueIndex < this.queue.length ? queueIndex : -1;
    }
    this.touchQueue(memberId);
  }

  /** Returns [ok, reason] exactly as the Go method does. */
  addUpcoming(memberId: string | null, tracks: Track[], playNext: boolean): [boolean, string] {
    let currentUpcoming: number;
    if (this.queueIndex >= 0) {
      currentUpcoming = this.queue.length - 1 - this.queueIndex;
      if (currentUpcoming < 0) currentUpcoming = 0;
    } else {
      currentUpcoming = this.queue.length;
    }

    const slotsLeft = this.cfg.maxUpcomingQueue - currentUpcoming;
    if (slotsLeft <= 0) return [false, 'queue_full'];

    const toAdd = withoutQueuedAutoplay(this.queue, this.queueIndex, tracks);
    if (toAdd.length === 0 && tracks.length > 0) {
      // Every suggestion is already waiting: a second supplier, or a retry.
      // Nothing to do is not a refusal.
      return [true, ''];
    }
    const limited = toAdd.length > slotsLeft ? toAdd.slice(0, slotsLeft) : toAdd;
    if (limited.length === 0) return [false, 'no_tracks'];

    if (playNext && this.queueIndex >= 0 && this.queueIndex < this.queue.length) {
      const insertAt = this.queueIndex + 1;
      this.queue = [...this.queue.slice(0, insertAt), ...limited, ...this.queue.slice(insertAt)];
    } else {
      this.queue = [...this.queue, ...limited];
    }

    this.touchQueue(memberId);
    return [true, ''];
  }

  removeUpcoming(memberId: string | null, videoId: string): boolean {
    let match = -1;
    for (let i = 0; i < this.queue.length; i++) {
      if (this.queue[i].videoId === videoId) {
        match = i;
        break;
      }
    }
    if (match === -1 || match === this.queueIndex) return false;

    this.queue = [...this.queue.slice(0, match), ...this.queue.slice(match + 1)];
    if (this.queueIndex > match) this.queueIndex--;
    this.touchQueue(memberId);
    return true;
  }

  clearUpcoming(memberId: string | null): boolean {
    if (this.queueIndex >= 0) {
      if (this.queue.length <= this.queueIndex + 1) return false;
      this.queue = this.queue.slice(0, this.queueIndex + 1);
    } else {
      if (this.queue.length === 0) return false;
      this.queue = [];
    }
    this.touchQueue(memberId);
    return true;
  }

  moveUpcoming(memberId: string | null, fromIdx: number, toIdx: number, videoId: string): boolean {
    if (videoId !== '') {
      let match = -1;
      for (let i = 0; i < this.queue.length; i++) {
        if (this.queue[i].videoId === videoId) {
          match = i;
          break;
        }
      }
      if (match === -1) return false;
      fromIdx = match;
    }

    if (fromIdx < 0 || fromIdx >= this.queue.length || toIdx < 0 || toIdx >= this.queue.length) return false;
    if (fromIdx <= this.queueIndex || toIdx <= this.queueIndex) return false;
    if (fromIdx === toIdx) return true;

    const item = this.queue[fromIdx];
    const without = [...this.queue.slice(0, fromIdx), ...this.queue.slice(fromIdx + 1)];
    this.queue = [...without.slice(0, toIdx), item, ...without.slice(toIdx)];

    this.touchQueue(memberId);
    return true;
  }

  step(memberId: string | null, delta: number, memberName: string | null): boolean {
    const target = this.queueIndex + delta;
    if (target < 0 || target >= this.queue.length) return false;
    this.setTrack(memberId, this.queue[target], 0, true, target, memberName);
    return true;
  }

  setAutoplay(memberId: string | null, enabled: boolean): void {
    if (this.autoplayEnabled === enabled) return;
    this.autoplayEnabled = enabled;
    this.updatedBy = memberId;
    this.updatedAtMs = nowMs();
  }

  /** The playback object that rides every state frame and every snapshot. */
  toWire(serverMs: number): PlaybackWire {
    return {
      seq: this.seq,
      track: this.track,
      queueSeq: this.queueSeq,
      queueIndex: this.queueIndex,
      queueLength: this.queue.length,
      isPlaying: this.isPlaying,
      positionMs: this.positionMs,
      anchorMs: this.anchorMs,
      effectivePositionMs: this.positionAt(serverMs),
      updatedBy: this.updatedBy,
      startedBy: this.startedBy,
      startedByName: this.startedByName,
      autoplayEnabled: this.autoplayEnabled,
      updatedAtMs: this.updatedAtMs,
    };
  }

  queueToWire(): QueueWire {
    return { seq: this.queueSeq, index: this.queueIndex, items: this.queue };
  }
}
