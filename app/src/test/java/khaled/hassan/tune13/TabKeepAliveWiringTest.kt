package khaled.hassan.tune13

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The main screen's tabs are hosted by the keep-alive host, and the page slot
 * above it draws no tab of its own.
 *
 * [TabKeepAliveTest] proves the mechanism; this proves the app uses it, which is
 * the part that goes away again the next time that host is tidied. A source
 * check, in the manner of [StartupWiringTest]: composing the whole main screen
 * needs a device, a session and a feed.
 */
class TabKeepAliveWiringTest {

    private val activity = File("src/main/java/khaled/hassan/tune13/MainActivity.kt").readText()

    private fun linesFor(fragment: String): List<String> =
        activity.lines().filter { it.contains(fragment) }
            .ifEmpty { throw AssertionError("`$fragment` is not in MainActivity any more") }

    @Test
    fun `the tabs are hosted by the keep-alive host`() {
        val lines = activity.lines()
        val host = lines.indexOfFirst { it.trim() == "TabKeepAlive(" }
        assertTrue("the main screen no longer hosts its tabs through TabKeepAlive", host >= 0)
        val arguments = lines.drop(host).take(6).joinToString("\n")
        assertTrue(
            "the host is not given the tab on screen:\n$arguments",
            arguments.contains("selected = selectedTab"),
        )
        // The tab under a page is not on screen either, and the host has to be
        // told so or it keeps answering taps and reading out from under it.
        assertTrue(
            "the host is not told when a page is drawn over it:\n$arguments",
            arguments.contains("blocked = pageOnTop"),
        )
    }

    @Test
    fun `a tab is not composed a second time by the page slot`() {
        assertTrue(
            "the page slot composes a tab again instead of leaving it to the keep-alive host",
            linesFor("return@AnimatedContent").any { it.contains("AppDestination.Tab") },
        )
    }

    @Test
    fun `the tab bodies are one host, not one branch of the page slot`() {
        assertTrue(
            "the tab pages are not behind a single tabContent host any more",
            linesFor("val tabContent: @Composable (Int) -> Unit = { tab ->").isNotEmpty(),
        )
    }
}
