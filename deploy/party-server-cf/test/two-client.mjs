#!/usr/bin/env node
/**
 * Two real clients against a real running server.
 *
 * Client A creates a party over REST and opens its socket; client B joins over
 * REST and opens its own. Then they exchange the frames the app exchanges, and
 * every frame either side receives is printed as it arrives.
 *
 * Run the server first (the two vars make the proof quick and let the browser
 * handshake be exercised):
 *
 *   npx wrangler dev --port 8787 \
 *     --var STATE_HEARTBEAT_MS:4000 \
 *     --var ALLOWED_ORIGINS:https://party.example.test
 *
 *   node test/two-client.mjs http://127.0.0.1:8787
 *
 * Clear the local state first (`rm -rf .wrangler/state`): the per-address
 * create ceiling is two parties a minute and it is kept across restarts, so a
 * second run inside the same minute is refused exactly as the Go server
 * refuses it.
 */
import WebSocket from 'ws';

const BASE = (process.argv[2] || 'http://127.0.0.1:8787').replace(/\/$/, '');
const WS_BASE = BASE.replace(/^http/, 'ws');
const ORIGIN = 'https://party.example.test';

const results = [];
function check(name, ok, detail) {
  results.push({ name, ok });
  console.log(`  ${ok ? 'PASS' : 'FAIL'}  ${name}${detail === undefined ? '' : `\n          ${detail}`}`);
}
function step(title) {
  console.log(`\n${title}`);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function post(path, body, token) {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`${BASE}${path}`, { method: 'POST', headers, body: JSON.stringify(body) });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* non-JSON body */ }
  return { status: res.status, json, text };
}

async function get(path, token, headers = {}) {
  const h = { ...headers };
  if (token) h.Authorization = `Bearer ${token}`;
  const res = await fetch(`${BASE}${path}`, { headers: h });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* html or plain text */ }
  return { status: res.status, json, text, headers: res.headers };
}

function identity(name) {
  const suffix = Math.random().toString(16).slice(2, 10);
  return { userId: `user-${suffix}`, deviceId: `dev-${suffix}`, displayName: name };
}

function track(n) {
  return { videoId: `vid${String(n).padStart(4, '0')}`, title: `Track ${n}`, artist: 'Proof', durationMs: 180000 };
}

class Client {
  constructor(name) {
    this.name = name;
    this.frames = [];
  }

  async connect(code, token, { viaSubprotocol = false } = {}) {
    const url = `${WS_BASE}/ws/parties/${code}`;
    const options = viaSubprotocol
      ? { protocols: ['tune13.v1', `tune13.token.${token}`], headers: { Origin: ORIGIN } }
      : { headers: { Authorization: `Bearer ${token}` } };
    this.ws = new WebSocket(url, options);
    this.negotiated = null;
    this.ws.on('upgrade', (res) => {
      this.negotiated = res.headers['sec-websocket-protocol'] ?? null;
    });
    this.ws.on('message', (data) => {
      const frame = JSON.parse(data.toString());
      this.frames.push(frame);
      const summary = frame.type === 'welcome'
        ? `welcome you=${frame.you.displayName} members=${frame.party.members.length}`
        : frame.type === 'state'
          ? `state seq=${frame.playback.seq} queueSeq=${frame.playback.queueSeq} isPlaying=${frame.playback.isPlaying} positionMs=${frame.playback.positionMs}`
          : frame.type === 'members'
            ? `members ${frame.members.map((m) => `${m.displayName}${m.isHost ? '(host)' : ''}${m.connected ? '' : '(offline)'}`).join(', ')}`
            : frame.type === 'queue'
              ? `queue seq=${frame.queue.seq} items=${frame.queue.items.length} index=${frame.queue.index}`
              : frame.type === 'activity'
                ? `activity ${frame.action} by ${frame.by}: ${frame.detail}`
                : frame.type === 'pong'
                  ? `pong clientMs=${frame.clientMs} serverMs=${frame.serverMs}`
                  : `${frame.type} ${JSON.stringify(frame)}`;
      console.log(`          <- ${this.name}: ${summary}`);
    });
    await new Promise((resolve, reject) => {
      this.ws.once('open', resolve);
      this.ws.once('error', reject);
    });
    return this;
  }

  mark() { return this.frames.length; }

  async waitFor(type, since = 0, timeout = 5000) {
    const started = Date.now();
    while (Date.now() - started < timeout) {
      const hit = this.frames.slice(since).find((f) => f.type === type);
      if (hit) return hit;
      await sleep(20);
    }
    throw new Error(`${this.name}: timed out waiting for a "${type}" frame`);
  }

  async waitForError(since = 0, timeout = 5000) {
    return this.waitFor('error', since, timeout);
  }

  send(frame) { this.ws.send(JSON.stringify(frame)); }
  close() { try { this.ws.close(); } catch { /* already gone */ } }
}

async function main() {
  console.log(`TUNE-13 party server - two-client proof`);
  console.log(`server ${BASE}\n`);

  step('[1] The endpoints that need no room');
  const health = await get('/healthz');
  check('GET /healthz -> 200 {ok:true,serverMs}', health.status === 200 && health.json?.ok === true,
    JSON.stringify(health.json));
  const time = await get('/api/time');
  const skew = Math.abs((time.json?.serverMs ?? 0) - Date.now());
  check('GET /api/time -> 200 {serverMs} within a second of the client clock', time.status === 200 && skew < 1000,
    `serverMs=${time.json?.serverMs} clientMs=${Date.now()} delta=${skew}ms`);

  step('[2] Client A creates a party');
  const host = identity('Khaled-phone');
  const created = await post('/api/parties', host);
  check('POST /api/parties -> 201', created.status === 201, `status=${created.status} ${created.text.slice(0, 200)}`);
  const code = created.json.code;
  const tokenA = created.json.token;
  console.log(`          code=${code} token=${tokenA.slice(0, 8)}... you.memberId=${created.json.you.memberId} isHost=${created.json.you.isHost}`);
  check('the creation response carries code, token, you and the whole party',
    typeof code === 'string' && code.length === 6 && !!created.json.you && !!created.json.party);
  check('the creator is the host', created.json.you.isHost === true);

  const a = await new Client('A').connect(code, tokenA);
  const welcomeA = await a.waitFor('welcome');
  check('A: socket accepted with the Authorization header, welcome received',
    welcomeA.type === 'welcome' && welcomeA.party.code === code,
    `welcome.party.code=${welcomeA.party.code} members=${welcomeA.party.members.length}`);

  step('[3] Client B joins the same room');
  const guest = identity('Friend-tablet');
  const joined = await post(`/api/parties/${code}/join`, guest);
  check('POST /api/parties/{code}/join -> 200', joined.status === 200, `status=${joined.status}`);
  const tokenB = joined.json.token;
  const markA = a.mark();
  const b = await new Client('B').connect(code, tokenB);
  const welcomeB = await b.waitFor('welcome');
  check('B: welcome received, sees both members', welcomeB.party.members.length === 2,
    `members=${welcomeB.party.members.map((m) => m.displayName).join(', ')}`);
  const presenceFrame = await a.waitFor('members', markA);
  const bothConnected = presenceFrame.members.length === 2 && presenceFrame.members.every((m) => m.connected);
  check('A: receives B\'s presence - a members frame with both devices connected', bothConnected,
    presenceFrame.members.map((m) => `${m.displayName} connected=${m.connected} isHost=${m.isHost}`).join(' | '));

  const rejoin = await post(`/api/parties/${code}/join`, guest, tokenB);
  check('a device that comes back with its own token reclaims its slot, not a second one',
    rejoin.status === 200 && rejoin.json.you.memberId === joined.json.you.memberId && rejoin.json.party.members.length === 2,
    `status=${rejoin.status} memberId=${rejoin.json?.you?.memberId} members=${rejoin.json?.party?.members?.length}`);
  const rejoinDenied = await post(`/api/parties/${code}/join`, guest, 'not-the-token');
  check('a device id alone does not reclaim a membership',
    rejoinDenied.status === 401 && rejoinDenied.json?.error === 'rejoin_denied',
    `${rejoinDenied.status} ${rejoinDenied.text.trim()}`);

  step('[4] B asks for the truth, A moves the music');
  const markB = b.mark();
  b.send({ type: 'sync' });
  const stateB = await b.waitFor('state', markB);
  const playbackKeys = Object.keys(stateB.playback).sort().join(',');
  const expectedKeys = [
    'anchorMs', 'autoplayEnabled', 'effectivePositionMs', 'isPlaying', 'positionMs', 'queueIndex',
    'queueLength', 'queueSeq', 'seq', 'startedBy', 'startedByName', 'track', 'updatedAtMs', 'updatedBy',
  ].sort().join(',');
  check('B: "sync" answered with a state frame whose playback fields are exactly the Go server\'s',
    playbackKeys === expectedKeys, playbackKeys);

  const markA2 = a.mark();
  const markB2 = b.mark();
  a.send({ type: 'control', action: 'setQueue', queue: [track(1), track(2), track(3)], queueIndex: 0 });
  const queueOnA = await a.waitFor('queue', markA2);
  const queueOnB = await b.waitFor('queue', markB2);
  const stateOnB = await b.waitFor('state', markB2);
  check('A: a queue control reaches both devices as a queue frame first',
    queueOnA.queue.items.length === 3 && queueOnB.queue.items.length === 3,
    `A saw seq=${queueOnA.queue.seq} items=${queueOnA.queue.items.length}, B saw seq=${queueOnB.queue.seq} items=${queueOnB.queue.items.length}`);
  check('B: the state that follows carries the same queueSeq, and no queue contents',
    stateOnB.playback.queueSeq === queueOnB.queue.seq && stateOnB.playback.queueLength === 3 && !('queue' in stateOnB.playback),
    `queueSeq=${stateOnB.playback.queueSeq} queueLength=${stateOnB.playback.queueLength}`);

  const markA3 = a.mark();
  const markB3 = b.mark();
  const sentAt = Date.now();
  a.send({ type: 'control', action: 'play', positionMs: 1000 });
  const playOnA = await a.waitFor('state', markA3);
  const playOnB = await b.waitFor('state', markB3);
  const sameAnchor = playOnA.playback.anchorMs === playOnB.playback.anchorMs;
  const lead = playOnA.playback.anchorMs - sentAt;
  check('A: play is echoed to the sender too, so it re-anchors off the same frame as everyone else',
    playOnA.playback.isPlaying === true && playOnA.playback.positionMs === 1000);
  check('B: receives the same anchor, scheduled ahead of now',
    sameAnchor && lead > 0 && lead < 2000,
    `anchor=${playOnA.playback.anchorMs} (both), anchor-now=${lead}ms, effectivePositionMs A=${playOnA.playback.effectivePositionMs} B=${playOnB.playback.effectivePositionMs}`);

  step('[5] Clock sample, then a listener is refused the music');
  const markPong = b.mark();
  b.send({ type: 'ping', clientMs: 1757630000000 });
  const pong = await b.waitFor('pong', markPong);
  check('ping is answered with the client stamp untouched plus the server clock',
    pong.clientMs === 1757630000000 && typeof pong.serverMs === 'number',
    `clientMs=${pong.clientMs} serverMs=${pong.serverMs}`);

  const markHost = a.mark();
  a.send({ type: 'control', action: 'setHostOnlyControl', enabled: true });
  const membersHostOnly = await a.waitFor('members', markHost);
  check('the flag travels on the members frame', membersHostOnly.hostOnlyControl === true,
    `hostOnlyControl=${membersHostOnly.hostOnlyControl}`);

  const markErr = b.mark();
  b.send({ type: 'control', action: 'pause', positionMs: 5000 });
  const refusal = await b.waitForError(markErr);
  check('a listener is refused with 403-shaped host_only', refusal.error === 'host_only',
    `error=${refusal.error} message="${refusal.message}"`);

  const markActivity = b.mark();
  a.send({ type: 'control', action: 'setTrack', track: { videoId: 'vid0001', title: 'Track 1', artist: 'Proof' }, positionMs: 0 });
  const activity = await b.waitFor('activity', markActivity);
  check('every successful control broadcasts an activity line naming who did it',
    activity.by === 'Khaled-phone' && activity.action === 'setTrack',
    `activity: ${activity.detail}`);

  step('[6] The heartbeat re-states the truth on its own');
  const markBeat = b.mark();
  const beat = await b.waitFor('state', markBeat, 12000);
  check('an unprompted state frame arrives (STATE_HEARTBEAT_MS)', beat.type === 'state',
    `seq=${beat.playback.seq} queueSeq=${beat.playback.queueSeq} serverMs=${beat.serverMs}`);

  step('[7] The browser handshake: token as a subprotocol, no Authorization header');
  const bBrowser = new Client('B-browser');
  await bBrowser.connect(code, tokenB, { viaSubprotocol: true });
  const welcomeBrowser = await bBrowser.waitFor('welcome');
  check('a browser that offers tune13.v1 + tune13.token.<token> is accepted',
    welcomeBrowser.type === 'welcome' && welcomeBrowser.you.memberId === welcomeB.you.memberId,
    `negotiated protocol=${bBrowser.negotiated} (the token is never echoed)`);
  check('the server answers with the protocol name only', bBrowser.negotiated === 'tune13.v1',
    `Sec-WebSocket-Protocol=${bBrowser.negotiated}`);

  step('[8] Capacity, then the host removes a listener, then a device leaves');
  const markMax = a.mark();
  a.send({ type: 'control', action: 'setMaxMembers', maxMembers: 2 });
  const maxFrame = await a.waitFor('members', markMax);
  check('the host can set the party size to the number already in it',
    maxFrame.maxMembers === 2, `maxMembers=${maxFrame.maxMembers}`);
  const tooMany = await post(`/api/parties/${code}/join`, identity('Fourth-phone'));
  check('a join past the ceiling is 409 party_full',
    tooMany.status === 409 && tooMany.json?.error === 'party_full',
    `${tooMany.status} ${tooMany.text.trim()}`);
  const markMax2 = a.mark();
  a.send({ type: 'control', action: 'setMaxMembers', maxMembers: 5 });
  await a.waitFor('members', markMax2);

  const third = identity('Third-phone');
  const thirdJoined = await post(`/api/parties/${code}/join`, third);
  const c = await new Client('C').connect(code, thirdJoined.json.token);
  const welcomeC = await c.waitFor('welcome');
  const markKick = c.mark();
  const markAfterKick = a.mark();
  a.send({ type: 'control', action: 'kick', memberId: welcomeC.you.memberId });
  const kickedBye = await c.waitFor('bye', markKick);
  check('a kicked device is told why', kickedBye.reason === 'kicked' && typeof kickedBye.message === 'string',
    `reason=${kickedBye.reason} message="${kickedBye.message}"`);
  const afterKick = await a.waitFor('members', markAfterKick);
  check('the host is told the room changed', afterKick.members.length === 2,
    afterKick.members.map((m) => m.displayName).join(', '));

  const markBye = bBrowser.mark();
  const markMembersAfterLeave = a.mark();
  const left = await post(`/api/parties/${code}/leave`, {}, tokenB);
  check('POST /api/parties/{code}/leave -> 200 {ok:true}', left.status === 200 && left.json?.ok === true,
    `status=${left.status} body=${left.text.trim()}`);
  const bye = await bBrowser.waitFor('bye', markBye);
  check('the leaver gets a bye frame with reason "left"', bye.reason === 'left', `reason=${bye.reason}`);
  const afterLeave = await a.waitFor('members', markMembersAfterLeave);
  check('the room is told, and the slot is given back', afterLeave.members.length === 1,
    afterLeave.members.map((m) => m.displayName).join(', '));
  bBrowser.close();
  c.close();

  step('[9] The rest of the surface the app calls');
  const snapshot = await get(`/api/parties/${code}`, tokenA);
  check('GET /api/parties/{code} with the bearer token returns the snapshot',
    snapshot.status === 200 && snapshot.json?.code === code && !!snapshot.json.playback && !!snapshot.json.queue,
    `members=${snapshot.json?.members?.length} playback.seq=${snapshot.json?.playback?.seq} queue.items=${snapshot.json?.queue?.items?.length}`);
  const noToken = await get(`/api/parties/${code}`);
  check('without a token it is 401 unauthorized', noToken.status === 401 && noToken.json?.error === 'unauthorized',
    `${noToken.status} ${noToken.text.trim()}`);
  const badToken = await get(`/api/parties/${code}`, 'not-a-real-token');
  check('with a wrong token it is 401 bad_token', badToken.status === 401 && badToken.json?.error === 'bad_token',
    `${badToken.status} ${badToken.text.trim()}`);
  const preview = await get(`/api/parties/${code}/preview`);
  check('the preview needs no token and shows who is in the room',
    preview.status === 200 && preview.json?.memberCount === 1 && preview.json?.members?.[0]?.isHost === true,
    `hostName=${preview.json?.hostName} memberCount=${preview.json?.memberCount}/${preview.json?.maxMembers} isFull=${preview.json?.isFull}`);
  const missing = await post('/api/parties/ZZZZZZ/join', identity('Nobody'));
  check('joining a code that does not exist is 404 no_such_party',
    missing.status === 404 && missing.json?.error === 'no_such_party', `${missing.status} ${missing.text.trim()}`);

  const presenceId = crypto.randomUUID();
  const presence = await post('/api/presence', { id: presenceId, platform: 'android', open: true });
  check('POST /api/presence from the app -> 200 {intervalSec}',
    presence.status === 200 && typeof presence.json?.intervalSec === 'number',
    JSON.stringify(presence.json));
  const live = await get('/api/stats/live');
  check('GET /api/stats/live counts the open install', (live.json?.android ?? 0) >= 1, JSON.stringify(live.json));
  const badPlatform = await post('/api/presence', { id: presenceId, platform: 'toaster', open: true });
  check('an unknown platform is 422 invalid_platform', badPlatform.status === 422 && badPlatform.json?.error === 'invalid_platform',
    `${badPlatform.status} ${badPlatform.text.trim()}`);
  const browserPresence = await post('/api/presence', { id: crypto.randomUUID(), platform: 'browser', open: true });
  check('a browser posting presence with no Origin is refused', browserPresence.status === 403,
    `${browserPresence.status} ${browserPresence.text.trim()}`);

  const invite = await get(`/invite/${code}`);
  const inviteHasLink = invite.text.includes(`tune13://party/${code}?server=`) && invite.text.includes(encodeURIComponent(BASE));
  check('GET /invite/{code} serves the landing page with this server\'s deep link',
    invite.status === 200 && inviteHasLink, `status=${invite.status} bytes=${invite.text.length}`);
  const inviteMissing = await get('/invite/ZZZZZZ');
  check('an unknown code gets the "party not found" page with 404', inviteMissing.status === 404,
    `status=${inviteMissing.status}`);

  step('[10] The per-address create ceiling');
  const second = await post('/api/parties', identity('Second'));
  const thirdParty = await post('/api/parties', identity('Third'));
  check('two parties a minute per address, then 429 create_rate_limited',
    second.status === 201 && thirdParty.status === 429 && thirdParty.json?.error === 'create_rate_limited',
    `second=${second.status} third=${thirdParty.status} ${thirdParty.text.trim()}`);

  a.close();

  const failed = results.filter((r) => !r.ok);
  console.log(`\n--- ${results.length - failed.length}/${results.length} checks passed ---`);
  if (failed.length > 0) {
    for (const f of failed) console.log(`FAILED: ${f.name}`);
    process.exit(1);
  }
}

main().catch((err) => {
  console.error(`\nthe proof itself failed: ${err.stack || err}`);
  process.exit(1);
});
