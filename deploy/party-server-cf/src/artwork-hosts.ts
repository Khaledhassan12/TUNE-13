/**
 * The image URLs a party may carry, and the ones it may not.
 *
 * A party code is shared with everyone in the party, so being in a party proves
 * nothing about who is in it. Two fields the server passes between members are
 * loaded by the other members' phones as images: a member's `avatarUrl`, and a
 * track's `thumbnailUrl`. Left as free strings, either one lets a member point
 * every other member's device at a URL of their choosing - an address on their
 * home network, or a host that logs the request and so learns the address of
 * everybody in the party. The phone cannot tell a good URL from a bad one,
 * because the only thing it knows is what the server told it.
 *
 * So the server decides, here, once: a URL is kept only if it is https, on a
 * host that serves artwork for a catalogue this app plays from, with no
 * credentials in it and no port of its own. Anything else is dropped, which the
 * clients already handle - a track with no artwork falls back to the one its
 * videoId implies (RemoteArtwork.kt:36), and a member with no avatar gets the
 * initial the member list draws.
 *
 * The list is suffixes, matched on whole labels, so `i.ytimg.com` matches
 * `ytimg.com` and `i.ytimg.com.evil.example` matches neither. It is deliberately
 * short: every entry is a host this app's own code puts artwork on, found in
 * the app's catalogue clients. A host that turns out to be missing belongs in
 * this list, not in a looser rule.
 */
export const ARTWORK_HOSTS: readonly string[] = [
  // YouTube: every thumbnail the app builds itself, and the channel picture a
  // signed-in member brings with them.
  'ytimg.com',
  'youtube.com',
  'ggpht.com',
  'googleusercontent.com',
  // The catalogue services a track or an avatar can come from.
  'scdn.co', // Spotify artwork
  'mzstatic.com', // Apple Music artwork
  'tidal.com', // TIDAL artwork
  'archive.org', // the Cover Art Archive
  'wikimedia.org', // album covers taken from Wikipedia
  // Last.fm, which the app asks when a track has no artwork of its own.
  'lastfm.freetls.fastly.net',
  'lastfm-img2.akamaized.net',
];

/** The longest URL kept. The protocol has always capped this field here. */
const MAX_URL_LENGTH = 1000;

function hostMatches(host: string, suffix: string): boolean {
  return host === suffix || host.endsWith(`.${suffix}`);
}

/**
 * [raw] when it is an image URL a member may hand to other members, otherwise
 * undefined. Undefined rather than a fallback: the caller decides what a
 * missing image means, and both callers already have an answer.
 */
export function safeArtworkUrl(raw: unknown): string | undefined {
  if (typeof raw !== 'string' || raw === '') return undefined;
  if (raw.length > MAX_URL_LENGTH) return undefined;
  let url: URL;
  try {
    url = new URL(raw);
  } catch {
    return undefined;
  }
  if (url.protocol !== 'https:') return undefined;
  // A URL carrying credentials is not artwork, and a port of its own is a
  // service on a host rather than the host itself.
  if (url.username !== '' || url.password !== '') return undefined;
  if (url.port !== '') return undefined;
  const host = url.hostname.toLowerCase();
  if (host === '') return undefined;
  return ARTWORK_HOSTS.some((suffix) => hostMatches(host, suffix)) ? raw : undefined;
}
