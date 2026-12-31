package khaled.hassan.tune13

import khaled.hassan.tune13.data.canvas.SpotifyToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What the harvest accepts as a token, and what it turns down.
 *
 * The WebView half of this is on a device, in
 * [SpotifyTokenBridgeInstrumentedTest]. This is the parsing half, which is pure
 * and belongs in the fast gate.
 */
class SpotifyTokenPayloadTest {

    private val now = 1_700_000_000_000L

    @Test
    fun `a logged-in token response is taken with its own expiry`() {
        val harvested = SpotifyToken.parseHarvestedToken(
            """{"accessToken":"BQA-token","isAnonymous":false,""" +
                """"accessTokenExpirationTimestampMs":${now + 600_000},"clientId":"abc"}""",
            now,
        )
        assertNotNull(harvested)
        assertEquals("BQA-token", harvested!!.token)
        assertEquals(now + 600_000L, harvested.expiresAt)
        assertEquals("abc", harvested.clientId)
    }

    @Test
    fun `an anonymous token is turned down so the harvest keeps waiting`() {
        assertNull(SpotifyToken.parseHarvestedToken("""{"accessToken":"anon","isAnonymous":true}""", now))
        assertNull(SpotifyToken.parseHarvestedToken("""{"accessToken":"anon","isAnonymous":"true"}""", now))
    }

    @Test
    fun `a response with nothing usable in it is turned down`() {
        assertNull(SpotifyToken.parseHarvestedToken("""{"isAnonymous":false}""", now))
        assertNull(SpotifyToken.parseHarvestedToken("""{"accessToken":""}""", now))
        assertNull(SpotifyToken.parseHarvestedToken("not json at all", now))
        assertNull(SpotifyToken.parseHarvestedToken("[]", now))
        assertNull(SpotifyToken.parseHarvestedToken(null, now))
        assertNull(SpotifyToken.parseHarvestedToken("   ", now))
    }

    @Test
    fun `a missing or past expiry falls back to the default lifetime`() {
        val missing = SpotifyToken.parseHarvestedToken("""{"accessToken":"t"}""", now)
        assertEquals(now + 3_600_000L, missing?.expiresAt)

        val past = SpotifyToken.parseHarvestedToken(
            """{"accessToken":"t","accessTokenExpirationTimestampMs":${now - 1}}""",
            now,
        )
        assertEquals(now + 3_600_000L, past?.expiresAt)
    }
}
