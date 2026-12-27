package khaled.hassan.tune13.data.listentogether

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * What counts as an invite. Anything that is not the public URL shape must be refused outright
 * rather than half-parsed: a join is an action taken on someone else's behalf.
 */
class JamInviteTest {

    @Test
    fun `it reads the code out of an invite url`() {
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC123"))
    }

    @Test
    fun `a code is normalised to upper case`() {
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/abc123"))
    }

    @Test
    fun `the scheme and host may be in any case`() {
        // QR codes often carry URLs upper-cased; this used to fall through and
        // the desktop field kept the first six letters, "HTTPSB".
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN.uppercase()}/INVITE/ABC123"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN.replaceFirst("https", "Https")}/invite/abc123"))
    }

    @Test
    fun `query and fragment are ignored`() {
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC123?utm=x"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC123#top"))
    }

    @Test
    fun `another host is not an invite even with the same path`() {
        assertNull(JamInvite.parse("https://example.com/invite/ABC123"))
    }

    @Test
    fun `plain http is refused`() {
        assertNull(JamInvite.parse("http://khaledhassan12.github.io/invite/ABC123"))
    }

    @Test
    fun `a wrong-length code is refused`() {
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC12"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC1234"))
    }

    @Test
    fun `rubbish is refused rather than guessed at`() {
        assertNull(JamInvite.parse(null))
        assertNull(JamInvite.parse(""))
        assertNull(JamInvite.parse("ABC123"))
    }

    /** A share link carries the parameters it was shared with; they must not hide the code. */
    @Test
    fun `extra query parameters do not hide the code`() {
        assertEquals(
            "ABC123",
            JamInvite.parse("${JamInvite.ORIGIN}/invite?c=ABC123&server=https%3A%2F%2Fjam.example.com&utm=share"),
        )
        assertEquals(
            "ABC123",
            JamInvite.parse("${JamInvite.ORIGIN}/invite?server=https%3A%2F%2Fjam.example.com&c=ABC123"),
        )
    }

    /** A fragment is not part of the code, in either form of the link. */
    @Test
    fun `a fragment is cut off before the code is read`() {
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite?c=ABC123#top"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/?c=ABC123#top"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC123#top"))
    }

    /**
     * Links that only start the same way must not half-parse into a join attempt: a party code
     * read out of the wrong link would join somebody else's room.
     */
    @Test
    fun `a link that only looks like an invite is refused`() {
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invites/ABC123"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/inviteXYZ"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC123/extra"))
        assertNull(JamInvite.parse("https://example.com/invite?c=ABC123"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite?code=ABC123"))
    }

    /** An empty or malformed `c=` is refused rather than turned into a code. */
    @Test
    fun `an empty code in the query is refused`() {
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite?c="))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite?c=&server=https%3A%2F%2Fjam.example.com"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite?"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite?c"))
    }

    @Test
    fun `a built url round-trips`() {
        assertEquals("ZZ99QQ", JamInvite.parse(JamInvite.url("zz99qq")))
    }

    @Test
    fun `the shared url carries the code in the query of a real file`() {
        assertEquals("https://khaledhassan12.github.io/invite/?c=ZZ99QQ", JamInvite.url("zz99qq"))
    }

    @Test
    fun `reads the code from the query, and the path form shared earlier`() {
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/?c=ABC123"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/?c=abc123"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite?c=ABC123"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/?c=ABC123&server=https%3A%2F%2Fjam.example.com"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN.uppercase()}/INVITE/?C=ABC123"))
        assertEquals("ABC123", JamInvite.parse("${JamInvite.ORIGIN}/invite/ABC123"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite/?c=ABC12"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite/?c=TOO-LONG"))
        assertNull(JamInvite.parse("${JamInvite.ORIGIN}/invite/"))
    }
}
