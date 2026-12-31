package khaled.hassan.tune13

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import khaled.hassan.tune13.data.canvas.SPOTIFY_TOKEN_BRIDGE
import khaled.hassan.tune13.data.canvas.installSpotifyTokenBridge
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * The Spotify token bridge on a real WebView, from both sides of the origin
 * rule.
 *
 * Harvesting a token end to end needs a live sp_dc cookie and Spotify's own
 * player, which no test can hold. What this covers is the part that was wrong:
 * the object a page posts to has to exist for Spotify's player and for nothing
 * else. A page on another origin must neither see the object nor be able to
 * post to it.
 *
 * Both pages are served inline from a base URL, so the test needs no network
 * and no cookie; the base URL is what gives each one its origin.
 */
@RunWith(AndroidJUnit4::class)
class SpotifyTokenBridgeInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var webView: WebView? = null

    private val posted = AtomicReference<String?>(null)
    private val postedFrom = AtomicReference<String?>(null)
    private val postedLatch = CountDownLatch(1)

    @After
    fun tearDown() {
        instrumentation.runOnMainSync {
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }

    @Test
    fun a_page_on_spotifys_origin_reaches_the_bridge() {
        load("https://open.spotify.com")

        assertEquals("the bridge is not there for Spotify's own player", "object", bridgeType())
        post("""{"accessToken":"from-the-page"}""")
        assertTrue(
            "nothing arrived from a page on Spotify's origin",
            postedLatch.await(20, TimeUnit.SECONDS),
        )
        assertEquals("""{"accessToken":"from-the-page"}""", posted.get())
        assertEquals("https://open.spotify.com", postedFrom.get())
    }

    @Test
    fun a_page_on_another_origin_neither_sees_nor_reaches_the_bridge() {
        load("https://example.com")

        assertEquals("a page on another origin can see the bridge", "undefined", bridgeType())
        post("stolen")
        assertTrue(
            "a page on another origin reached the bridge",
            !postedLatch.await(3, TimeUnit.SECONDS),
        )
        assertNull(posted.get())
    }

    /** Loads an empty page whose document URL, and so whose origin, is [origin]. */
    private fun load(origin: String) {
        val loaded = CountDownLatch(1)
        val bridged = AtomicBoolean(false)
        instrumentation.runOnMainSync {
            val view = WebView(instrumentation.targetContext).apply {
                settings.javaScriptEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        loaded.countDown()
                    }
                }
            }
            webView = view
            bridged.set(
                view.installSpotifyTokenBridge { payload, from ->
                    posted.set(payload)
                    postedFrom.set(from)
                    postedLatch.countDown()
                },
            )
            if (bridged.get()) {
                view.loadDataWithBaseURL(origin, PAGE, "text/html", "utf-8", null)
            }
        }
        assertTrue("this WebView has no origin-scoped message channel", bridged.get())
        assertTrue("the page never finished loading", loaded.await(20, TimeUnit.SECONDS))
    }

    /** What the page sees where the bridge should be: "object" or "undefined". */
    private fun bridgeType(): String? {
        val result = AtomicReference<String?>(null)
        val answered = CountDownLatch(1)
        instrumentation.runOnMainSync {
            webView?.evaluateJavascript("String(typeof window.$SPOTIFY_TOKEN_BRIDGE)") { value ->
                result.set(value)
                answered.countDown()
            }
        }
        assertTrue("evaluateJavascript never answered", answered.await(10, TimeUnit.SECONDS))
        return result.get()?.trim('"')
    }

    /** Posts from the page's own script context, the way the hook does. */
    private fun post(payload: String) {
        val escaped = payload.replace("\\", "\\\\").replace("'", "\\'")
        val answered = CountDownLatch(1)
        instrumentation.runOnMainSync {
            webView?.evaluateJavascript(
                "try { if (window.$SPOTIFY_TOKEN_BRIDGE) " +
                    "window.$SPOTIFY_TOKEN_BRIDGE.postMessage('$escaped'); } catch (e) {}",
            ) { answered.countDown() }
        }
        answered.await(10, TimeUnit.SECONDS)
    }

    private companion object {
        const val PAGE = "<!doctype html><html><body>bridge test</body></html>"
    }
}
