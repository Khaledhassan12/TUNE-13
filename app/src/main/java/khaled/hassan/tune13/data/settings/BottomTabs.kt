package khaled.hassan.tune13.data.settings

/**
 * Which tabs the bottom bar carries.
 *
 * The bar used to be a list built once at the call site, so the only way to add
 * a tab or drop one was a code change. The six tabs are named here instead, the
 * Settings screen switches each of them on or off, and the bar draws whatever
 * is left.
 *
 * [ORDER] is the order they are drawn in, and it is not the order the tabs are
 * numbered in: Books sits between Library and Search, because Search is the
 * bar's last tab by design — the glass bar folds it into a circle of its own at
 * the end of the row.
 *
 * Plain Kotlin on purpose: no Compose and no resources, so the rules below are
 * testable without an emulator.
 */
object BottomTabs {
    const val HOME = "home"
    const val EXPLORE = "explore"
    const val RADIO = "radio"
    const val LIBRARY = "library"
    const val BOOKS = "books"
    const val SEARCH = "search"

    /** Every tab the bar can draw, in the order it draws them. */
    val ORDER = listOf(HOME, EXPLORE, RADIO, LIBRARY, BOOKS, SEARCH)

    /**
     * What a fresh install shows: the four tabs the bar carried before it was
     * configurable. Radio and Books stay off until somebody asks for them.
     */
    val DEFAULT_HIDDEN: Set<String> = setOf(RADIO, BOOKS)
}

/**
 * The tabs [stored] names. Anything this build does not know is dropped, so a
 * tab removed in a later version cannot leave a value behind that keeps
 * something else off the bar.
 */
fun parseHiddenTabs(stored: String?): Set<String> {
    if (stored.isNullOrBlank()) return emptySet()
    val named = stored.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    return BottomTabs.ORDER.filter { it in named }.toSet()
}

/**
 * [hidden] as it is stored: known tabs only, in bar order, so the same set
 * always writes the same value and an unchanged setting never looks edited.
 */
fun encodeHiddenTabs(hidden: Set<String>): String =
    BottomTabs.ORDER.filter { it in hidden }.joinToString(",")

/**
 * The tabs the bar draws, in order.
 *
 * Never empty, even if a stored value managed to hide everything: an empty bar
 * would leave no way back into the app, so Home is drawn instead. [withTabHidden]
 * refuses that edit in the first place; this is the second line of defence for
 * a value written by another version.
 */
fun visibleTabs(hidden: Set<String>): List<String> {
    val shown = BottomTabs.ORDER.filterNot { it in hidden }
    return shown.ifEmpty { listOf(BottomTabs.HOME) }
}

/**
 * Whether [tab] may be switched off: a tab that is already off can always be
 * switched back on, and the last one on the bar cannot be switched off at all.
 */
fun canHideTab(tab: String, hidden: Set<String>): Boolean =
    tab in hidden || visibleTabs(hidden).size > 1

/** [hidden] with [tab] switched off, or back on. Switching off the last one changes nothing. */
fun withTabHidden(hidden: Set<String>, tab: String, hide: Boolean): Set<String> =
    if (hide) {
        if (canHideTab(tab, hidden)) hidden + tab else hidden
    } else {
        hidden - tab
    }

/**
 * The tab to show when [selected] is not on the bar — because it was just
 * switched off, or because it was switched off while the app was closed. The
 * first tab on the bar is the landing place, which is where a fresh install
 * starts anyway.
 */
fun resolveSelectedTab(selected: String, hidden: Set<String>): String {
    val shown = visibleTabs(hidden)
    return if (selected in shown) selected else shown.first()
}
