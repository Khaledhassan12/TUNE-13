package khaled.hassan.tune13

import khaled.hassan.tune13.ui.screens.balanceFromFraction
import khaled.hassan.tune13.ui.screens.balanceKnobFraction
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The balance trim's knob has to sit where its label says it does.
 *
 * The labels are a Row, which mirrors in Arabic; the track is drawn on a
 * canvas, which does not. These are the two directions that keep the two
 * agreeing, so a tap on the end marked R moves the right channel in either
 * layout.
 */
class BalanceDirectionTest {

    @Test
    fun `left to right, the knob starts at the left for the left channel`() {
        assertEquals(0f, balanceKnobFraction(-1f, rtl = false), 1e-6f)
        assertEquals(1f, balanceKnobFraction(1f, rtl = false), 1e-6f)
        assertEquals(0.5f, balanceKnobFraction(0f, rtl = false), 1e-6f)
    }

    @Test
    fun `right to left, the knob starts at the right for the left channel`() {
        assertEquals(1f, balanceKnobFraction(-1f, rtl = true), 1e-6f)
        assertEquals(0f, balanceKnobFraction(1f, rtl = true), 1e-6f)
        assertEquals(0.5f, balanceKnobFraction(0f, rtl = true), 1e-6f)
    }

    @Test
    fun `a finger at the R label asks for the right channel in both layouts`() {
        // Left to right the R label is at the end; right to left it is at the start.
        assertEquals(1f, balanceFromFraction(1f, rtl = false), 1e-6f)
        assertEquals(1f, balanceFromFraction(0f, rtl = true), 1e-6f)
        assertEquals(-1f, balanceFromFraction(0f, rtl = false), 1e-6f)
        assertEquals(-1f, balanceFromFraction(1f, rtl = true), 1e-6f)
    }

    @Test
    fun `the two directions invert each other`() {
        listOf(-1f, -0.5f, -0.04f, 0f, 0.3f, 1f).forEach { balance ->
            listOf(false, true).forEach { rtl ->
                assertEquals(
                    balance,
                    balanceFromFraction(balanceKnobFraction(balance, rtl), rtl),
                    1e-5f,
                )
            }
        }
    }
}
