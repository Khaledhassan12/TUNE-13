package khaled.hassan.tune13

import khaled.hassan.tune13.ui.components.TabKeepAliveRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How many tabs stay composed is decided by the heap, and the two numbers are
 * the two the cover cache already uses.
 *
 * Keeping a tab alive holds the covers it has on screen in memory that the
 * cache is no longer allowed to reclaim, so a phone that was given a small heap
 * keeps the pair it moves between and a phone with room keeps the three.
 */
class TabKeepAliveRulesTest {

    @Test
    fun `a phone with room keeps three`() {
        assertEquals(3, TabKeepAliveRules.aliveTabs(lowRamDevice = false, memoryClassMb = 256))
        assertEquals(3, TabKeepAliveRules.aliveTabs(lowRamDevice = false, memoryClassMb = 512))
    }

    @Test
    fun `a phone with a small heap keeps two`() {
        assertEquals(2, TabKeepAliveRules.aliveTabs(lowRamDevice = false, memoryClassMb = 128))
        assertEquals(2, TabKeepAliveRules.aliveTabs(lowRamDevice = false, memoryClassMb = 192))
    }

    @Test
    fun `a phone that calls itself low-RAM keeps two however much heap it was given`() {
        assertEquals(2, TabKeepAliveRules.aliveTabs(lowRamDevice = true, memoryClassMb = 512))
    }

    @Test
    fun `a phone that will not say what it has is treated as the smaller one`() {
        assertEquals(2, TabKeepAliveRules.aliveTabs(lowRamDevice = false, memoryClassMb = 0))
    }

    @Test
    fun `the tab on screen is never drawn above the app's own layer`() {
        // The floating bars sample the page through Haze, and Haze refuses to sample anything
        // above the effect reading it: a tab lifted above the app's layer leaves the bars with
        // nothing to draw, which is a bar with no surface at all. 1.23.0 shipped exactly that.
        assertTrue(
            "the on-screen tab must sit at or below the app's own layer",
            TabKeepAliveRules.tabLayer(onScreen = true) <= 0f,
        )
    }

    @Test
    fun `a tab that is not on screen is drawn behind the one that is`() {
        assertTrue(
            TabKeepAliveRules.tabLayer(onScreen = false) < TabKeepAliveRules.tabLayer(onScreen = true),
        )
    }
}
