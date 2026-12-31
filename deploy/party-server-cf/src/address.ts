/**
 * The client address, as the limiter's row key.
 *
 * The counter needs to tell one caller from another; it does not need to know
 * where anyone was. Eight bytes of SHA-256 is enough to count a burst and
 * useless for finding a person, and it is the same shape the crash intake
 * already uses for the same reason (deploy/crash-intake/src/validate.ts,
 * hashAddress), so the two Workers now keep the same thing about an address:
 * a key, never the address.
 *
 * A row lives for one window (a minute) and is swept after it, so this was
 * never a long-lived record. It was still the one place either Worker wrote a
 * client address down, and a backup, a stray copy of the SQLite or a log of it
 * would have carried the addresses with it.
 */
export async function hashAddress(address: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(address));
  return [...new Uint8Array(digest).slice(0, 8)]
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('');
}
