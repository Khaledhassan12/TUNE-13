package khaled.hassan.tune13

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The three places a signed-in browser used to leave a credential behind.
 *
 * Each of these WebViews signs into a service and hands the result to the
 * encrypted store. The WebView's own copy — cookies in `app_webview/Cookies`,
 * the Discord client's token in its Local Storage — is plain SQLite on disk, so
 * the rule is: once the credential is stored, the browser's copy goes. The
 * clearing is a CookieManager/WebStorage call on the UI thread, which no plain
 * JVM test can drive, so the assertion is that the call is there and in the
 * right place; [StoreFailureTest] guards its siblings the same way.
 */
class DataAtRestGuardTest {

    private val app = File("src/main/java/khaled/hassan/tune13")

    private fun read(path: String): String {
        val file = File(app, path)
        assertTrue("$path is not where this test expects it", file.isFile)
        return file.readText()
    }

    private fun assertComesAfter(source: String, first: String, second: String, why: String) {
        val a = source.indexOf(first)
        // After the first line, not anywhere in the file: a clearing helper is
        // usually declared at the top of the file it is used in, and the whole
        // point here is that the call comes after the credential is stored.
        val b = source.indexOf(second, a)
        assertTrue("could not find $first", a >= 0)
        assertTrue("could not find $second", b >= 0)
        assertTrue(why, b > a)
    }

    @Test
    fun `a finished sign-in takes the Google cookies back out of the browser`() {
        val source = read("ui/MainViewModel.kt")
        val commit = source.substring(source.indexOf("fun commitWebSession("))
        assertComesAfter(
            commit,
            "authStore.cookie = candidate.cookie",
            "BrowserSession.clearGoogleCookies()",
            "the Google session stays in the WebView's unencrypted cookie jar after sign-in, " +
                "so there are two copies of the same credential and only one of them is encrypted",
        )
        assertComesAfter(
            commit,
            "BrowserSession.clearGoogleCookies()",
            "onComplete(true)",
            "the cookies are cleared before the session is stored, so a failure would leave " +
                "the listener signed out of the page and not signed in to the app",
        )
    }

    @Test
    fun `leaving the sign-in browser takes the cookies with it`() {
        val source = read("MainActivity.kt")
        val close = source.indexOf("fun closeBrowser()")
        assertTrue("the sign-in browser no longer has one way out", close >= 0)
        val block = source.substring(close, source.indexOf("\n    }", close))
        assertComesAfter(
            block,
            "BrowserSession.clearGoogleCookies()",
            "onWebSessionChange(null)",
            "a channel switch leaves the account's cookies in the WebView jar when the listener " +
                "backs out without choosing, so the plaintext copy outlives the screen",
        )
    }

    @Test
    fun `a Spotify token harvest does not leave sp_dc behind`() {
        val source = read("data/canvas/SpotifyToken.kt")
        val harvest = source.indexOf("private suspend fun harvestViaWebView")
        assertTrue("the harvest is not where this test expects it", harvest >= 0)
        val finally = source.indexOf("finally {", harvest)
        assertTrue("the harvest no longer tears its WebView down in a finally block", finally > harvest)
        val clear = source.indexOf("clearSpotifyWebSession()", harvest)
        assertTrue(
            "sp_dc is a long-lived Spotify session and the harvest sets it into the WebView's " +
                "unencrypted jar; without clearing it, every canvas fetch leaves a copy there",
            clear > finally,
        )
    }

    @Test
    fun `a captured Discord token takes its browser session with it`() {
        val source = read("auth/DiscordLoginScreen.kt")
        assertComesAfter(
            source,
            "onTokenCaptured(token)",
            "clearDiscordWebSession()",
            "the Discord client keeps its token in the WebView's Local Storage and its cookies " +
                "in the jar, both unencrypted, after the app has stored an encrypted copy",
        )
    }

    @Test
    fun `the search history has a file of its own`() {
        val source = read("data/settings/SearchHistory.kt")
        assertTrue("search history is back in the backed-up settings file", source.contains("\"tune13_search_history\""))
        assertTrue("nothing moves the history out of the old file", source.contains("migrate("))
        assertFalse(
            "the history's own store must not be the settings file",
            source.contains("getSharedPreferences(\"tune13_settings\""),
        )
    }
}
