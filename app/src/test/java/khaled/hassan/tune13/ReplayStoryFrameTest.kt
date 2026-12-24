package khaled.hassan.tune13

import khaled.hassan.tune13.ui.replay.storyCardWidth
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * How wide a story card is in a window of a given shape.
 *
 * A story is a portrait canvas, and the one window it cannot fill is a wide one:
 * filled edge to edge across a phone turned sideways, the card's bottom is
 * crushed off the screen. So it fills a window that is taller than it is wide
 * and keeps its 9:16 shape in a window that is wider than it is tall. The
 * portrait case is the one the old frame got wrong, letterboxing every window
 * whatever its shape.
 */
class ReplayStoryFrameTest {

    @Test
    fun aPortraitWindowIsFilledEdgeToEdge() {
        // The window in the report: 728 x 1456, where the card used to come out
        // 9:16 and leave a band above and below it.
        assertEquals(728f, storyCardWidth(728f, 1456f), 0.01f)
    }

    @Test
    fun aWindowWiderThanItIsTallKeepsThePortraitShape() {
        // The same phone turned sideways: the card takes the window's height and
        // 9:16 of it, rather than a wide short strip.
        assertEquals(409.5f, storyCardWidth(1456f, 728f), 0.01f)
    }

    @Test
    fun aSquareWindowIsFilled() {
        assertEquals(800f, storyCardWidth(800f, 800f), 0.01f)
    }
}
