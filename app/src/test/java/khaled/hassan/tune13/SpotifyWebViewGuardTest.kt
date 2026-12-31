package khaled.hassan.tune13

import khaled.hassan.tune13.data.canvas.isAllowedSpotifyWebUrl
import khaled.hassan.tune13.data.canvas.isPlayableCanvasUrl
import khaled.hassan.tune13.auth.chromeVersionOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyWebViewGuardTest {

    @Test
    fun `only Spotify origins can drive the token bridge`() {
        assertTrue(isAllowedSpotifyWebUrl("https://open.spotify.com/"))
        assertTrue(isAllowedSpotifyWebUrl("https://accounts.spotify.com/login"))
        assertFalse(isAllowedSpotifyWebUrl("https://open.spotify.com.evil.example/"))
        assertFalse(isAllowedSpotifyWebUrl("https://example.com/"))
        assertFalse(isAllowedSpotifyWebUrl("javascript:alert(1)"))
        assertFalse(isAllowedSpotifyWebUrl(null))
    }

    @Test
    fun `the bridge only answers Spotify over TLS on the default port`() {
        assertFalse(isAllowedSpotifyWebUrl("http://open.spotify.com/"))
        assertFalse(isAllowedSpotifyWebUrl("https://open.spotify.com:8443/"))
        assertTrue(isAllowedSpotifyWebUrl("https://open.spotify.com:443/"))
        assertFalse(isAllowedSpotifyWebUrl("https://user:pw@open.spotify.com/"))
        assertFalse(isAllowedSpotifyWebUrl("https://open.spotify.com@evil.example/"))
        assertFalse(isAllowedSpotifyWebUrl("https://spotify.com/"))
        assertFalse(isAllowedSpotifyWebUrl("https://www.spotify.com/"))
        assertFalse(isAllowedSpotifyWebUrl("file:///data/data/khaled.hassan.tune13/files/x"))
        assertFalse(isAllowedSpotifyWebUrl(""))
    }

    @Test
    fun `a community clip has to be fetchable over TLS`() {
        assertTrue(isPlayableCanvasUrl("https://cdn.example.com/clip.mp4"))
        assertFalse(isPlayableCanvasUrl("http://cdn.example.com/clip.mp4"))
        assertFalse(isPlayableCanvasUrl("file:///data/data/khaled.hassan.tune13/files/clip.mp4"))
        assertFalse(isPlayableCanvasUrl("content://com.example.provider/clip"))
        assertFalse(isPlayableCanvasUrl("javascript:alert(1)"))
        assertFalse(isPlayableCanvasUrl("https:///clip.mp4"))
        assertFalse(isPlayableCanvasUrl(null))
    }

    @Test
    fun `client hints take the Chrome version from the user agent`() {
        val ua = "Mozilla/5.0 (Linux; Android 15; Pixel 9a) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/143.0.7499.34 Mobile Safari/537.36"
        assertEquals("143" to "143.0.7499.34", chromeVersionOf(ua))
        assertEquals("143" to "143.0.0.0", chromeVersionOf("Chrome/143 Mobile"))
        assertNull(chromeVersionOf("Mozilla/5.0 Firefox/130.0"))
        assertNull(chromeVersionOf(null))
    }
}
