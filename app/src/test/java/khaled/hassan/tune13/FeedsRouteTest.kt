package khaled.hassan.tune13

import khaled.hassan.tune13.ui.navigation.AppRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A feed opened from the Library is a request for one visit.
 *
 * The case worth pinning down is the one that went wrong: the page's own back arrow cleared the
 * request and the system's back did not, so the next visit opened a feed nobody asked for instead
 * of the hub. The rule is about the route, not about which control was pressed, which is why it
 * lives here as a function instead of inside a click handler.
 */
class FeedsRouteTest {

    @Test
    fun `the feed the library asked for is opened while the page is the one on screen`() {
        assertEquals("feed-1", feedToOpen("feed-1", AppRoute.Audiobooks))
    }

    @Test
    fun `leaving the page retires the request, however it was left`() {
        // Back to the Library, by the arrow or by the system's back: the same route change.
        assertNull(feedToOpen("feed-1", AppRoute.Sources))
        assertNull(feedToOpen("feed-1", null))
    }

    @Test
    fun `coming back to the page with nothing pending opens the hub`() {
        // The whole sequence: open a feed from the Library, leave, come back.
        val requested = feedToOpen("feed-1", AppRoute.Audiobooks)
        val afterLeaving = feedToOpen(requested, AppRoute.Sources)
        val onReturn = feedToOpen(afterLeaving, AppRoute.Audiobooks)
        assertNull("the hub is what shows on the second visit", onReturn)
    }

    @Test
    fun `a visit with no request opens the hub`() {
        assertNull(feedToOpen(null, AppRoute.Audiobooks))
    }
}
