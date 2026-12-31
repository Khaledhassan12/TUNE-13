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
        val hosts = linesFor("TabKeepAlive(")
        assertTrue(
            "the tab host is no longer given the selected tab: ${hosts.first().trim()}",
            hosts.any { it.contains("selected = selectedTab") },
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
