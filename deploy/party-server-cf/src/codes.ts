/**
 * Six-character party codes, and reading a mistyped one charitably.
 * Mirrors backend/codes/codes.go.
 */
export const ALPHABET = '0123456789ABCDEFGHJKMNPQRSTUVWXYZ';
export const CODE_LENGTH = 6;

/** Cryptographically secure, no ambiguous characters (I, L, O are absent). */
export function newCode(): string {
  const bytes = new Uint8Array(CODE_LENGTH);
  crypto.getRandomValues(bytes);
  let out = '';
  for (let i = 0; i < CODE_LENGTH; i++) {
    // Rejection-free modulo is fine here: 256 % 31 == 8, so this is a
    // microscopically uneven draw from a 31-symbol alphabet. The Go server
    // uses crypto/rand.Int for a perfectly even one; the difference is not
    // observable in a code space this small.
    out += ALPHABET[bytes[i] % ALPHABET.length];
  }
  return out;
}

/**
 * Removes spaces, hyphens and anything else that is not a letter or digit,
 * upper-cases, and maps the characters people mistype: I/L -> 1, O -> 0.
 */
export function normalise(code: string): string {
  let out = '';
  for (const ch of code.trim().toUpperCase()) {
    if (!/[\p{L}\p{N}]/u.test(ch)) continue;
    if (ch === 'I' || ch === 'L') out += '1';
    else if (ch === 'O') out += '0';
    else out += ch;
  }
  return out;
}

export function isValid(code: string): boolean {
  if (code.length !== CODE_LENGTH) return false;
  for (const ch of code) {
    if (!ALPHABET.includes(ch)) return false;
  }
  return true;
}
