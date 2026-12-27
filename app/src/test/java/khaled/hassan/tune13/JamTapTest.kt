package khaled.hassan.tune13

import khaled.hassan.tune13.data.listentogether.JamTap
import khaled.hassan.tune13.data.listentogether.TapVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JamTapTest {

    @Test
    fun `a tap payload reads back as the party it names`() {
        val uri = JamTap.uri("abc123", issuedAtMs = 1_700_000_000_000L)

        val tap = JamTap.parse(uri)

        assertEquals("ABC123", tap?.code)
        assertNull(tap?.serverUrl)
        assertEquals(1_700_000_000_000L, tap?.issuedAtMs)
    }

    @Test
    fun `a party on somebody else's server keeps the address`() {
        val uri = JamTap.uri(
            code = "abc123",
            serverUrl = "https://my-party.onrender.com/",
            issuedAtMs = 1_700_000_000_000L,
        )

        val tap = JamTap.parse(uri)

        assertEquals("ABC123", tap?.code)
        assertEquals("https://my-party.onrender.com", tap?.serverUrl)
    }

    @Test
    fun `a phone with no party still answers a tap`() {
        val uri = JamTap.uri(code = null, issuedAtMs = 1_700_000_000_000L)

        val tap = JamTap.parse(uri)

        assertNull(tap?.code)
        assertEquals(TapVerdict.NotInParty, JamTap.verdict(tap, nowMs = 1_700_000_001_000L))
    }

    @Test
    fun `another app's tag is not an invite`() {
        assertNull(JamTap.parse("https://example.com/invite/?c=ABC123"))
        assertNull(JamTap.parse("tune13://settings/ABC123"))
        assertNull(JamTap.parse("not a uri at all"))
        assertNull(JamTap.parse(null))
        assertEquals(TapVerdict.NotAnInvite, JamTap.verdict(null, nowMs = 0L))
    }

    @Test
    fun `a code of the wrong length is refused rather than half-read`() {
        assertNull(JamTap.parse("tune13://party/ABC12?t=1700000000"))
        assertNull(JamTap.parse("tune13://party/ABCDEFG?t=1700000000"))
    }

    @Test
    fun `a payload past the window is stale and a fresh one is not`() {
        val tap = JamTap.parse(JamTap.uri("ABC123", issuedAtMs = 1_700_000_000_000L))

        assertEquals(
            TapVerdict.Join,
            JamTap.verdict(tap, nowMs = 1_700_000_000_000L + JamTap.STALE_AFTER_MS - 1),
        )
        assertEquals(
            TapVerdict.Stale,
            JamTap.verdict(tap, nowMs = 1_700_000_000_000L + JamTap.STALE_AFTER_MS + 1),
        )
    }

    @Test
    fun `a phone whose clock is ahead is not treated as stale`() {
        val tap = JamTap.parse(JamTap.uri("ABC123", issuedAtMs = 1_700_000_060_000L))

        assertEquals(TapVerdict.Join, JamTap.verdict(tap, nowMs = 1_700_000_000_000L))
    }

    @Test
    fun `a payload that never said when it was made is never stale`() {
        val tap = JamTap.parse("tune13://party/ABC123")

        assertEquals(0L, tap?.issuedAtMs)
        assertEquals(TapVerdict.Join, JamTap.verdict(tap, nowMs = Long.MAX_VALUE / 2))
    }
}
