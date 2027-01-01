package khaled.hassan.tune13

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import khaled.hassan.tune13.ui.components.TabKeepAlive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The tab on screen still answers a thumb.
 *
 * A kept tab is composed but not drawn, and the whole point of keeping it is that
 * coming back costs nothing — but a host that keeps a tab composed can also keep it
 * *on top of* the one you can see, and then the tap goes to a tab nobody is looking
 * at. The composition counts next door cannot see that: they count builds. This
 * counts taps.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class TabKeepAliveTapTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theTabOnScreenTakesTheTap() {
        var selected by mutableIntStateOf(0)
        val taps = mutableMapOf<Int, Int>()
        compose.setContent {
            TabKeepAlive(selected = selected, keepAlive = 3) { tab ->
                Text(
                    text = "tab $tab",
                    modifier = Modifier.clickable { taps[tab] = (taps[tab] ?: 0) + 1 },
                )
            }
        }
        compose.waitForIdle()

        // Away and back, so the tab under the thumb is a kept one and not a rebuild.
        compose.runOnUiThread { selected = 1 }
        compose.waitForIdle()
        compose.runOnUiThread { selected = 0 }
        compose.waitForIdle()

        compose.onNodeWithText("tab 0").performClick()

        assertEquals("the tab on screen did not take the tap", 1, taps[0] ?: 0)
        assertEquals("a kept tab that is not on screen took the tap", null, taps[1])
    }

    @Test
    fun aKeptTabBehindThePageTakesNothing() {
        var selected by mutableIntStateOf(0)
        val taps = mutableMapOf<Int, Int>()
        compose.setContent {
            TabKeepAlive(selected = selected, keepAlive = 3) { tab ->
                Text(
                    text = "tab $tab",
                    modifier = Modifier.clickable { taps[tab] = (taps[tab] ?: 0) + 1 },
                )
            }
        }
        compose.waitForIdle()
        compose.runOnUiThread { selected = 1 }
        compose.waitForIdle()

        // Only the selected tab is on screen; the kept one behind it must not answer.
        assertEquals(null, taps[0])
        compose.onNodeWithText("tab 1").performClick()
        assertEquals(1, taps[1] ?: 0)
        assertEquals(null, taps[0])
    }
}
