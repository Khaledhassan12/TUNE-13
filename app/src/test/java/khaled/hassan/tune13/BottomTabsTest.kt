package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.BottomTabs
import khaled.hassan.tune13.data.settings.canHideTab
import khaled.hassan.tune13.data.settings.encodeHiddenTabs
import khaled.hassan.tune13.data.settings.parseHiddenTabs
import khaled.hassan.tune13.data.settings.resolveSelectedTab
import khaled.hassan.tune13.data.settings.visibleTabs
import khaled.hassan.tune13.data.settings.withTabHidden
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bottom bar's rules, as the Settings switches apply them.
 *
 * These are the cases that decide whether somebody can still get around the
 * app after they have rearranged their bar, so they are tested here rather
 * than by tapping through the screen.
 */
class BottomTabsTest {

    @Test
    fun freshInstallShowsTheFourTabsTheBarHadBeforeItWasConfigurable() {
        assertEquals(
            listOf(BottomTabs.HOME, BottomTabs.EXPLORE, BottomTabs.LIBRARY, BottomTabs.SEARCH),
            visibleTabs(BottomTabs.DEFAULT_HIDDEN),
        )
    }

    @Test
    fun booksIsDrawnBeforeSearchSoSearchKeepsTheEndOfTheBar() {
        assertEquals(BottomTabs.SEARCH, BottomTabs.ORDER.last())
        assertTrue(BottomTabs.ORDER.indexOf(BottomTabs.BOOKS) < BottomTabs.ORDER.indexOf(BottomTabs.SEARCH))
    }

    @Test
    fun everyTabCanBeSwitchedOnTogether() {
        assertEquals(BottomTabs.ORDER, visibleTabs(emptySet()))
    }

    @Test
    fun theLastTabOnTheBarCannotBeSwitchedOff() {
        val onlyHomeLeft = BottomTabs.ORDER.filterNot { it == BottomTabs.HOME }.toSet()
        assertEquals(listOf(BottomTabs.HOME), visibleTabs(onlyHomeLeft))
        assertFalse(canHideTab(BottomTabs.HOME, onlyHomeLeft))
        assertEquals(onlyHomeLeft, withTabHidden(onlyHomeLeft, BottomTabs.HOME, hide = true))
    }

    @Test
    fun aTabAlreadyOffCanAlwaysBeSwitchedBackOn() {
        assertTrue(canHideTab(BottomTabs.RADIO, BottomTabs.DEFAULT_HIDDEN))
        assertEquals(
            setOf(BottomTabs.BOOKS),
            withTabHidden(BottomTabs.DEFAULT_HIDDEN, BottomTabs.RADIO, hide = false),
        )
    }

    @Test
    fun aStoredValueThatHidesEverythingStillLeavesOneTab() {
        val everything = BottomTabs.ORDER.toSet()
        assertEquals(listOf(BottomTabs.HOME), visibleTabs(everything))
    }

    @Test
    fun hidingTheTabYouAreOnLandsOnTheFirstOneLeft() {
        // On Search, with Books on the bar, switching Search off.
        val hidden = BottomTabs.DEFAULT_HIDDEN + BottomTabs.SEARCH - BottomTabs.BOOKS
        assertEquals(BottomTabs.HOME, resolveSelectedTab(BottomTabs.SEARCH, hidden))
    }

    @Test
    fun aTabThatIsStillOnTheBarIsNotMoved() {
        assertEquals(
            BottomTabs.LIBRARY,
            resolveSelectedTab(BottomTabs.LIBRARY, BottomTabs.DEFAULT_HIDDEN),
        )
    }

    @Test
    fun aStoredValueIsReadBackTheWayItWasWritten() {
        val hidden = setOf(BottomTabs.BOOKS, BottomTabs.RADIO)
        val stored = encodeHiddenTabs(hidden)
        assertEquals("radio,books", stored)
        assertEquals(hidden, parseHiddenTabs(stored))
    }

    @Test
    fun anEmptyOrUnknownStoredValueHidesNothing() {
        assertEquals(emptySet<String>(), parseHiddenTabs(null))
        assertEquals(emptySet<String>(), parseHiddenTabs(""))
        assertEquals(emptySet<String>(), parseHiddenTabs("podcasts, ,"))
    }

    @Test
    fun unknownNamesSurviveNeitherReadingNorWriting() {
        // A tab this build does not have must not linger in the stored value.
        assertEquals(setOf(BottomTabs.RADIO), parseHiddenTabs("radio,podcasts"))
        assertEquals("radio", encodeHiddenTabs(setOf(BottomTabs.RADIO, "podcasts")))
    }
}
