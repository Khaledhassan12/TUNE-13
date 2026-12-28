package khaled.hassan.tune13.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import khaled.hassan.tune13.data.settings.BarOrder
import khaled.hassan.tune13.ui.components.BottomTab

/**
 * What the bottom bar draws right now: the tabs themselves, and the number of
 * each one — the number being what the app navigates by, which is not the
 * position the bar hands back from a tap.
 *
 * A class rather than a pair of lists so the two can never be read out of step,
 * and stable so the bar can skip a recomposition it does not need.
 */
@Stable
class BarTabs(
    val tabs: List<BottomTab>,
    val order: BarOrder,
) {
    /** Where [tab] sits on the bar, or -1 when it is not on it — see [BarOrder.positionOf]. */
    fun positionOf(tab: Int): Int = order.positionOf(tab)

    /** The tab a bar position stands for, or null if the bar has since changed. */
    fun tabAt(position: Int): Int? = order.tabAt(position)
}

/**
 * The bar's tabs as the settings leave them: the switched-on ones, in the bar's
 * order, labelled in the app's language.
 *
 * Held rather than rebuilt — the bar compares what it is handed by identity, so
 * a fresh list on every pass would make it recompose on every frame of a
 * scroll. Keyed on the labels so a language change still rebuilds it.
 */
@Composable
fun rememberBarTabs(hidden: Set<String>): BarTabs {
    val order = remember(hidden) { BarOrder(hidden) }
    val keys = order.keys
    val specs = remember(keys) { keys.map { key -> BOTTOM_TAB_SPECS.first { it.key == key } } }
    val labels = specs.map { stringResource(it.label) }
    val tabs = remember(specs, labels) {
        specs.mapIndexed { index, spec -> BottomTab(labels[index], spec.icon) }
    }
    return remember(tabs, order) { BarTabs(tabs, order) }
}

/**
 * Keeps the tab on screen on the bar.
 *
 * A tab can leave the bar while it is the one showing — switched off in
 * Settings, or switched off on an earlier day and this is a restart on it.
 * Landing on the first tab left is the rule in
 * [khaled.hassan.tune13.data.settings.resolveSelectedTab]; the bar cannot be
 * empty, so there is always somewhere to land.
 */
@Composable
fun KeepSelectedTabOnBar(
    hidden: Set<String>,
    order: BarOrder,
    selectedTab: Int,
    onSelect: (Int) -> Unit,
) {
    LaunchedEffect(hidden, selectedTab) {
        val target = tabOnBar(selectedTab, hidden)
        if (target != selectedTab) onSelect(target)
    }
}

/**
 * The tab to select for a flow that asks for [requested] while [hidden] may
 * have taken that tab off the bar.
 *
 * A flow that lands on a tab the bar is not drawing leaves the user on a page
 * with no tab lit and no way back to it — the recognition sheet and the voice
 * "play …" fallback both ask for Search, which can be switched off. Asking
 * through here lands them on the first tab the bar does draw instead.
 */
fun tabOnBar(requested: Int, hidden: Set<String>): Int {
    val shown = BarOrder(hidden).numbers
    return if (requested in shown) requested else shown.first()
}
