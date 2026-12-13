/**
 * Party invites (JamInviteLink.kt): `https://khaledhassan12.github.io/invite/?c=<CODE>`,
 * optionally `&server=<custom server>`, and `tune13://party/<CODE>`. The code
 * used to ride in the path (`/invite/<CODE>`); those links are still read. On
 * the web the public link is a page on the static site, not a route of this app.
 */

export const INVITE_ORIGIN = 'https://khaledhassan12.github.io';
export const CODE_LENGTH = 6;

/** Letters and digits only, upper case; null unless it's six of them. */
export function cleanCode(raw: string): string | null {
  const cleaned = raw.replace(/[^A-Za-z0-9]/g, '').toUpperCase();
  return cleaned.length === CODE_LENGTH ? cleaned : null;
}

export function sanitizeServerUrl(raw: string | null | undefined): string | null {
  const trimmed = raw?.trim().replace(/\/+$/, '');
  if (!trimmed) return null;
  const withScheme = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  try {
    return new URL(withScheme).host ? withScheme : null;
  } catch {
    return null;
  }
}

export function parseInvite(value: string): { code: string; serverUrl: string | null } | null {
  let url: URL;
  try {
    url = new URL(value);
  } catch {
    return null;
  }
  const server = sanitizeServerUrl(url.searchParams.get('server'));
  if (url.protocol === 'tune13:' && url.host.toLowerCase() === 'party') {
    const code = cleanCode(url.pathname.replace(/^\/+|\/+$/g, '') || url.searchParams.get('code') || '');
    return code ? { code, serverUrl: server } : null;
  }
  const match = url.pathname.match(/^\/invite\/([A-Za-z0-9]{6})$/);
  const fromQuery =
    url.pathname === '/invite/' || url.pathname === '/invite'
      ? cleanCode(url.searchParams.get('c') ?? '')
      : null;
  const code = match ? match[1]!.toUpperCase() : fromQuery;
  if ((url.protocol === 'https:' || url.protocol === 'http:') && code) return { code, serverUrl: server };
  return null;
}

/** The link to share (JamInviteLink.url): a custom server's own invite page, else the public site's. */
export function inviteUrl(code: string, customServer: string | null): string {
  const base = customServer?.trim().replace(/\/+$/, '');
  const origin = base && base.toLowerCase() !== INVITE_ORIGIN ? base : INVITE_ORIGIN;
  // The public site serves the code from the query, so the link answers 200.
  // A custom server serves its own invite page from the path, so that shape stays.
  return origin === INVITE_ORIGIN
    ? `${origin}/invite/?c=${code.toUpperCase()}`
    : `${origin}/invite/${code.toUpperCase()}`;
}
