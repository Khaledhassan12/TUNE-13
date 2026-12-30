package khaled.hassan.tune13.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The scrubber's fill and its finger follow the layout's start, so the bar and
 * the time labels above it agree in Arabic instead of mirroring against each
 * other. Both directions are pure functions so they can be checked here.
 */
class ScrubberDirectionTest {

    @Test
    fun `left to right, the finger maps straight through`() {
        assertEquals(0f, scrubberFraction(0f, rtl = false), 1e-6f)
        assertEquals(0.25f, scrubberFraction(0.25f, rtl = false), 1e-6f)
        assertEquals(1f, scrubberFraction(1f, rtl = false), 1e-6f)
    }

    @Test
    fun `right to left, the finger maps mirrored`() {
        assertEquals(1f, scrubberFraction(0f, rtl = true), 1e-6f)
        assertEquals(0.75f, scrubberFraction(0.25f, rtl = true), 1e-6f)
        assertEquals(0f, scrubberFraction(1f, rtl = true), 1e-6f)
    }

    @Test
    fun `a finger outside the bar is clamped`() {
        assertEquals(0f, scrubberFraction(-0.4f, rtl = false), 1e-6f)
        assertEquals(1f, scrubberFraction(1.4f, rtl = false), 1e-6f)
        assertEquals(0f, scrubberFraction(1.4f, rtl = true), 1e-6f)
    }

    @Test
    fun `the fill grows from the start in both layouts`() {
        // Half a bar of progress in a 1000px bar.
        assertEquals(0f, scrubberFillLeft(1000f, 500f, rtl = false), 1e-6f)
        assertEquals(500f, scrubberFillLeft(1000f, 500f, rtl = true), 1e-6f)
        // Empty and full are the same in either direction.
        assertEquals(0f, scrubberFillLeft(1000f, 0f, rtl = false), 1e-6f)
        assertEquals(1000f, scrubberFillLeft(1000f, 0f, rtl = true), 1e-6f)
        // Full is full: in a right-to-left bar the fill runs from the right edge
        // all the way across, so its left edge sits at zero, not at the far end.
        assertEquals(0f, scrubberFillLeft(1000f, 1000f, rtl = true), 1e-6f)
    }
}
