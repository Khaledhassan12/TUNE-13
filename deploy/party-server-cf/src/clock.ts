/**
 * The one clock. Mirrors backend/clock/clock.go.
 *
 * The wall clock is read once per isolate and advanced monotonically from
 * there, so an NTP step cannot rewrite an anchor under a room full of phones
 * at the same moment. Every frame timestamp the server sends comes from here.
 */
const epochWallMs = Date.now();
const epochMonotonic = performance.now();

export function nowMs(): number {
  return Math.floor(epochWallMs + (performance.now() - epochMonotonic));
}
