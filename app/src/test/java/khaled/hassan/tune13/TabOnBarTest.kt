package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.BottomTabs
import khaled.hassan.tune13.ui.navigation.tabOnBar
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The flows that ask for a tab have to land on one the bar is drawing.
 *
 * The recognition sheet's "Search" and the voice "play …" fallback both ask
 * for the Search tab, and Settings can switch that tab off. Landing on it
 * anyway left the user on a page with no tab lit and no way back to it.
 */
class TabOnBarTest {

    private val search = BottomTabs.NUMBERS.getValue(BottomTabs.SEARCH)
    private val home = BottomTabs.NUMBERS.getValue(BottomTabs.HOME)

    @Test
    fun `search is kept while its tab is on the bar`() {
        assertEquals(search, tabOnBar(search, emptySet()))
    }

    @Test
    fun `a switched-off search lands on the first tab the bar draws`() {
        val hidden = setOf(BottomTabs.SEARCH)
        assertEquals(home, tabOnBar(search, hidden))
    }

    @Test
    fun `landing is the bar's first tab, not always home`() {
        val hidden = setOf(BottomTabs.SEARCH, BottomTabs.HOME)
        val first = BottomTabs.ORDER.first { it !in hidden }
        assertEquals(BottomTabs.NUMBERS.getValue(first), tabOnBar(search, hidden))
    }

    @Test
    fun `a tab that is on the bar is never redirected`() {
        val hidden = setOf(BottomTabs.SEARCH)
        BottomTabs.ORDER.filter { it !in hidden }.forEach { key ->
            val number = BottomTabs.NUMBERS.getValue(key)
            assertEquals(number, tabOnBar(number, hidden))
        }
    }
}
