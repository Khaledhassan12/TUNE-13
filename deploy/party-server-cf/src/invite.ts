/**
 * The web invite landing page, ported from handleInviteLanding in
 * backend/main.go. Same deep links, same two ways out: the `intent://` URI for
 * Android and the `tune13://` scheme everywhere else.
 */
import { normalise } from './codes';

function escapeHtml(s: string): string {
  return s
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export type InvitePage = {
  code: string;
  origin: string;
  active: boolean;
  memberCount: number;
  songTitle: string;
  songArtist: string;
};

/**
 * The page's one script, kept whole and static so the page can be served under
 * a Content-Security-Policy that allows this script and nothing else.
 *
 * It used to carry the two URLs as interpolated variables, which made the text
 * of the script different for every invite - and a CSP hash has to match the
 * exact bytes. It now reads them from the link it launches, which is where a
 * browser would get them from anyway, so the script is the same on every page
 * and its hash is computed from this one string (see inviteHeaders in index.ts).
 *
 * Nothing here is user-controlled: the href and the data-deeplink attribute are
 * built from the party code and this server's own origin, and both are escaped
 * into the markup.
 */
export const INVITE_SCRIPT = `
    var button = document.getElementById('joinBtn');
    var intentUri = button.getAttribute('href');
    var deepLink = button.getAttribute('data-deeplink');
    function launch() {
      if (/Android/i.test(navigator.userAgent)) { window.location.href = intentUri; }
      else { window.location.href = deepLink; }
    }
    setTimeout(launch, 100);
  `;

const STYLE = `
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body { background-color: #0b0b0e; color: #f3f3f7; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px; }
    .container { background: rgba(22, 22, 30, 0.85); backdrop-filter: blur(24px); -webkit-backdrop-filter: blur(24px); border: 1px solid rgba(255, 255, 255, 0.08); border-radius: 28px; max-width: 440px; width: 100%; padding: 36px 28px; text-align: center; box-shadow: 0 20px 50px rgba(0, 0, 0, 0.5), 0 0 40px rgba(124, 77, 255, 0.1); }
    .badge { display: inline-flex; align-items: center; gap: 6px; background: rgba(124, 77, 255, 0.15); color: #b388ff; font-size: 13px; font-weight: 600; padding: 6px 14px; border-radius: 9999px; margin-bottom: 20px; letter-spacing: 0.5px; }
    .badge-dot { width: 8px; height: 8px; background: #00e676; border-radius: 50%; box-shadow: 0 0 8px #00e676; }
    .badge-dot.offline { background: #ff5252; box-shadow: 0 0 8px #ff5252; }
    h1 { font-size: 24px; font-weight: 700; margin-bottom: 8px; letter-spacing: -0.5px; }
    .subtitle { color: #9e9ea7; font-size: 15px; line-height: 1.5; margin-bottom: 28px; }
    .code-box { background: rgba(255, 255, 255, 0.04); border: 1px solid rgba(255, 255, 255, 0.1); border-radius: 18px; padding: 16px 20px; margin-bottom: 28px; }
    .code-label { font-size: 12px; color: #71717a; text-transform: uppercase; letter-spacing: 1.5px; margin-bottom: 6px; }
    .code-val { font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace; font-size: 32px; font-weight: 800; letter-spacing: 6px; color: #ffffff; }
    .now-playing { font-size: 14px; color: #d1d1d6; margin-top: 10px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .btn { display: block; width: 100%; padding: 16px 24px; background: linear-gradient(135deg, #7c4dff 0%, #3d5afe 100%); color: #ffffff; font-size: 16px; font-weight: 600; text-decoration: none; border-radius: 16px; border: none; cursor: pointer; box-shadow: 0 8px 24px rgba(124, 77, 255, 0.35); }
    .footer-note { margin-top: 24px; font-size: 13px; color: #71717a; line-height: 1.5; }
    .footer-note a { color: #b388ff; text-decoration: none; }
`;

export function renderInvite(page: InvitePage): string {
  const code = escapeHtml(page.code);
  const deepLink = `tune13://party/${encodeURIComponent(page.code)}?server=${encodeURIComponent(page.origin)}`;
  const intentUri = `intent://party/${encodeURIComponent(page.code)}?server=${encodeURIComponent(page.origin)}#Intent;scheme=tune13;end`;

  if (!page.active) {
    return `<!DOCTYPE html>
<html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Tune 13 Listen Together - Party ${code}</title><style>${STYLE}</style></head>
<body><div class="container">
  <div class="badge"><span class="badge-dot offline"></span><span>Party Inactive</span></div>
  <h1>Party Not Found</h1>
  <p class="subtitle">This party code has expired or does not exist on this server.</p>
  <div class="code-box"><div class="code-label">Party Code</div><div class="code-val" style="color: #a1a1aa;">${code}</div></div>
  <p class="footer-note">Please ask the host for a new invite link or check your server configuration.</p>
</div></body></html>`;
  }

  const nowPlaying =
    page.songTitle === ''
      ? ''
      : `<div class="now-playing">&#127925; ${escapeHtml(page.songTitle)} - ${escapeHtml(page.songArtist)}</div>`;

  return `<!DOCTYPE html>
<html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Tune 13 Listen Together - Party ${code}</title><style>${STYLE}</style></head>
<body><div class="container">
  <div class="badge"><span class="badge-dot"></span><span>Listen Together &bull; ${page.memberCount} in party</span></div>
  <h1>Join the Music Party</h1>
  <p class="subtitle">Opening Tune 13 to sync playback in real time.</p>
  <div class="code-box"><div class="code-label">Party Code</div><div class="code-val">${code}</div>${nowPlaying}</div>
  <a id="joinBtn" href="${escapeHtml(intentUri)}" data-deeplink="${escapeHtml(deepLink)}" class="btn">Join Party in Tune 13</a>
  <p class="footer-note">Didn't open automatically? Tap the button above.<br>
  Don't have Tune 13 yet? <a href="https://github.com/Khaledhassan12/TUNE-13/releases" target="_blank" rel="noopener">Download it here</a>.</p>
  <script>${INVITE_SCRIPT}</script>
</div></body></html>`;
}

export function normaliseInviteCode(raw: string): string {
  return normalise(raw);
}

/**
 * The page an address gets when it has spent its invite allowance.
 *
 * Deliberately says nothing about the code it asked for: whether that code
 * exists is exactly what the limit is there to stop an uninvited caller
 * learning cheaply.
 */
export function renderInviteRateLimited(): string {
  return `<!DOCTYPE html>
<html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Tune 13 Listen Together - Too many invite lookups</title><style>${STYLE}</style></head>
<body><div class="container">
  <div class="badge"><span class="badge-dot offline"></span><span>Slow Down</span></div>
  <h1>Too many invite lookups</h1>
  <p class="subtitle">This address opened a lot of invite links in the last minute. Wait a minute, then open the link again.</p>
  <p class="footer-note">If a friend sent you this invite, the link itself is fine.</p>
</div></body></html>`;
}
