package khaled.hassan.tune13

import android.content.ComponentCallbacks2
import khaled.hassan.tune13.data.memory.MemoryPressureRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which memory signals make the app give its covers back.
 *
 * The app had no answer to any of them, which is the whole reason a phone that
 * was playing music in the background was killed holding a quarter of its heap
 * in bitmaps. These are the cases that decide when that stops being true, and
 * the two that must NOT release are as important as the ones that must: going to
 * the background for a moment is not pressure, and a listener who switches apps
 * should come back to the feed they left.
 */
class MemoryPressureRulesTest {

    @Test
    fun `the signals that mean the app is in the way release the covers`() {
        assertTrue(MemoryPressureRules.releasesCovers(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(MemoryPressureRules.releasesCovers(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertTrue(MemoryPressureRules.releasesCovers(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertTrue(MemoryPressureRules.releasesCovers(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
    }

    @Test
    fun `being in the background for a moment is not pressure`() {
        assertFalse(MemoryPressureRules.releasesCovers(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertFalse(MemoryPressureRules.releasesCovers(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
        assertFalse(MemoryPressureRules.releasesCovers(ComponentCallbacks2.TRIM_MEMORY_MODERATE))
    }

    @Test
    fun `a level Android has not defined releases nothing`() {
        assertFalse(MemoryPressureRules.releasesCovers(0))
        assertFalse(MemoryPressureRules.releasesCovers(999))
    }
}
