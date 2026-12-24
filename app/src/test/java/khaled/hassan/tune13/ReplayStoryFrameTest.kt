package khaled.hassan.tune13

import khaled.hassan.tune13.ui.replay.storyCardSize
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The size a story card takes in a window of a given shape.
 *
 * A story is a portrait canvas, and the one window it cannot fill is a wide one:
 * filled edge to edge across a phone turned sideways, the card's bottom is
 * crushed off the screen. So it fills a window that is taller than it is wide
 * and keeps its 9:16 shape in a window that is wider than it is tall.
 *
 * The height is the case the old frame got wrong, so the portrait case asserts
 * both sides: that frame fitted a 9:16 card inside the safe area, which on a
 * 728 x 1456 window came out 728 wide and 1294 tall. A width-only assertion
 * would pass on both rules and prove nothing.
 */
class ReplayStoryFrameTest {

    @Test
    fun aPortraitWindowIsFilledEdgeToEdge() {
        // The window in the report. The old frame got the width right and the
        // height wrong, which is what left a black band above and below.
        val card = storyCardSize(728f, 1456f)
        assertEquals(728f, card.width, 0.01f)
        assertEquals(1456f, card.height, 0.01f)
    }

    @Test
    fun aWindowWiderThanItIsTallKeepsThePortraitShape() {
        // The same phone turned sideways: the card takes the window's height and
        // 9:16 of it, rather than a wide short strip.
        val card = storyCardSize(1456f, 728f)
        assertEquals(409.5f, card.width, 0.01f)
        assertEquals(728f, card.height, 0.01f)
    }

    @Test
    fun aSquareWindowIsFilled() {
        val card = storyCardSize(800f, 800f)
        assertEquals(800f, card.width, 0.01f)
        assertEquals(800f, card.height, 0.01f)
    }
}
