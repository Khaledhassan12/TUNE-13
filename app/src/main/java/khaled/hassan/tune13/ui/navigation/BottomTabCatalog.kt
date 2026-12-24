package khaled.hassan.tune13.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.settings.BottomTabs
import khaled.hassan.tune13.ui.icons.Tune13Icons

/**
 * One tab the bottom bar can draw: the name it is stored under, the label it
 * shows, and its glyph.
 *
 * The Settings switches work from these, so the row somebody flips and the tab
 * that appears are the same entry — there is no second list to keep in step.
 */
data class BottomTabSpec(
    val key: String,
    @param:StringRes val label: Int,
    val icon: ImageVector,
)

private val SPECS: Map<String, BottomTabSpec> = listOf(
    BottomTabSpec(BottomTabs.HOME, R.string.home, Tune13Icons.Home),
    BottomTabSpec(BottomTabs.EXPLORE, R.string.explore, Tune13Icons.TabExplore),
    BottomTabSpec(BottomTabs.RADIO, R.string.radio, Tune13Icons.TabRadio),
    BottomTabSpec(BottomTabs.LIBRARY, R.string.library, Tune13Icons.TabLibrary),
    BottomTabSpec(BottomTabs.BOOKS, R.string.nav_tab_books, Tune13Icons.TabBooks),
    BottomTabSpec(BottomTabs.SEARCH, R.string.search, Tune13Icons.TabSearch),
).associateBy { it.key }

/**
 * Every tab, in the order the bar draws them — the order comes from
 * [BottomTabs.ORDER] rather than from the list above, so the bar and the
 * stored value cannot drift apart.
 */
val BOTTOM_TAB_SPECS: List<BottomTabSpec> = BottomTabs.ORDER.map { SPECS.getValue(it) }
