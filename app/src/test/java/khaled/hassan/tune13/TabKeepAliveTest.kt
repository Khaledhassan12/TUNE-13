package khaled.hassan.tune13

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import androidx.compose.ui.unit.dp
import khaled.hassan.tune13.ui.components.TabKeepAlive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Coming back to a tab re-attaches it; it does not build it again.
 *
 * The count below is composition entries, not frames: a tab that is composed a
 * second time is the whole feed built again, every cover asked for again, which
 * is the pause this is about. The first test is the app before this change —
 * the host that composes only the tab it was given — and the second is the app
 * after it, so the two numbers sit next to each other and neither is a claim
 * about how a phone feels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class TabKeepAliveTest {

    @get:Rule
    val compose = createComposeRule()

    private companion object {
        /** The page's own click, which is not a tab's. */
        const val PAGE = 99
    }

    /** One entry per time the tab was composed from nothing. */
    private class Builds {
        val counts = mutableMapOf<Int, Int>()
        val body: @Composable (Int) -> Unit = { tab ->
            DisposableEffect(tab) {
                counts[tab] = (counts[tab] ?: 0) + 1
                onDispose { }
            }
        }
    }

    private fun switchTo(tab: Int, set: (Int) -> Unit) {
        compose.runOnUiThread { set(tab) }
        compose.waitForIdle()
    }

    @Test
    fun `the host that composes only the selected tab builds it again on every return`() {
        var selected by mutableStateOf(0)
        val builds = Builds()
        compose.setContent {
            AnimatedContent(
                targetState = selected,
                transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                contentKey = { "tab:$it" },
                label = "tabs",
            ) { tab ->
                builds.body(tab)
            }
        }
        compose.waitForIdle()
        switchTo(1) { selected = it }
        switchTo(2) { selected = it }
        switchTo(0) { selected = it }
        assertTrue(
            "Home was built ${builds.counts[0]} times, so this host rebuilds a tab on " +
                "every return — which is the cost the keep-alive host removes",
            (builds.counts[0] ?: 0) >= 2,
        )
    }

    @Test
    fun `a tab that is left and come back to is built once`() {
        var selected by mutableStateOf(0)
        val builds = Builds()
        compose.setContent {
            TabKeepAlive(selected = selected, keepAlive = 3, enabled = true) { tab ->
                builds.body(tab)
            }
        }
        compose.waitForIdle()
        switchTo(1) { selected = it }
        switchTo(2) { selected = it }
        switchTo(0) { selected = it }
        assertEquals("Home was built again on the way back", 1, builds.counts[0])
        assertEquals("Library was built again on the way back", 1, builds.counts[1])
        assertEquals(1, builds.counts[2])
    }

    @Test
    fun `only the most recent tabs are kept`() {
        var selected by mutableStateOf(0)
        val builds = Builds()
        compose.setContent {
            TabKeepAlive(selected = selected, keepAlive = 2, enabled = true) { tab ->
                builds.body(tab)
            }
        }
        compose.waitForIdle()
        switchTo(1) { selected = it }
        // Two are kept, so this one drops Home.
        switchTo(2) { selected = it }
        switchTo(0) { selected = it }
        assertEquals("the tab that was dropped is built again, as it always was", 2, builds.counts[0])
    }

    @Test
    fun `a tab that is not on screen is not drawn`() {
        var selected by mutableIntStateOf(0)
        // What each tab drew, counted in the draw phase itself. A draw pass is
        // asked for by taking a picture, the way every render test here does.
        val draws = mutableMapOf<Int, Int>()
        compose.setContent {
            TabKeepAlive(selected = selected, keepAlive = 3, enabled = true) { tab ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind { draws[tab] = (draws[tab] ?: 0) + 1 },
                )
            }
        }
        compose.waitForIdle()
        draw("tab-0-shown")
        val homeDraws = draws[0] ?: 0
        assertTrue("the tab on screen drew nothing at all", homeDraws > 0)

        compose.runOnUiThread { selected = 1 }
        compose.waitForIdle()
        draw("tab-1-shown")
        assertTrue("the tab that came on screen drew nothing at all", (draws[1] ?: 0) > 0)
        assertEquals(
            "the tab that is no longer selected is still drawing under the one that is",
            homeDraws,
            draws[0] ?: 0,
        )
    }

    /**
     * A draw pass, and a picture of it, the way the render tests take one: the
     * clock is held still for the frame the picture is of, and let go again so
     * the rest of the test moves normally.
     */
    private fun draw(name: String) {
        compose.mainClock.autoAdvance = false
        val shot = File("build/outputs/tab-keep-alive/$name.png").apply { parentFile?.mkdirs() }
        compose.onRoot().captureRoboImage(shot.path)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun `a tap on a page that misses its controls does not reach the tab behind it`() {
        val clicks = mutableListOf<Int>()
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                // The tab, with a control everywhere it can fit one.
                TabKeepAlive(selected = 0, blocked = true) { tab ->
                    Box(Modifier.fillMaxSize().clickable { clicks += tab })
                }
                // The page over it: one control in a corner and nothing else,
                // which is most of what a page is.
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .size(40.dp)
                        .clickable { clicks += PAGE },
                )
            }
        }
        compose.waitForIdle()
        compose.onRoot().performClick()
        compose.waitForIdle()
        assertEquals("a tap landed on the tab behind the page", emptyList<Int>(), clicks)
    }

    @Test
    fun `the tab behind a page is not in the semantics tree`() {
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                TabKeepAlive(selected = 0, blocked = true) { tab ->
                    Text("tab $tab")
                }
                Box(Modifier.size(40.dp).clickable { })
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("tab 0").assertDoesNotExist()
    }

    @Test
    fun `a tab that is not on screen answers no taps`() {
        var selected by mutableIntStateOf(1)
        val clicks = mutableListOf<Int>()
        compose.setContent {
            TabKeepAlive(selected = selected, keepAlive = 3, enabled = true) { tab ->
                // The tab on screen answers only in its corner; the tab behind
                // it answers everywhere. A tap in the middle therefore has no
                // control of the page on screen to land on, and must not reach
                // the page underneath.
                if (tab == 1) {
                    Box(Modifier.size(40.dp).clickable { clicks += tab })
                } else {
                    Box(Modifier.fillMaxSize().clickable { clicks += tab })
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().performClick()
        compose.waitForIdle()
        assertEquals("a tap landed on the tab behind the one on screen", emptyList<Int>(), clicks)
    }
}
