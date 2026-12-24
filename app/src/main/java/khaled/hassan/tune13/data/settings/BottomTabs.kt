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

    /*
     * The number each tab is known by. These are not positions: a tab's number
     * is what the app navigates by and what the selected tab is saved as, so it
     * is fixed for the life of the app, while the position is wherever the tab
     * happens to sit on today's bar. Books takes the next free number rather
     * than renumbering Search, which would move every existing user's saved tab.
     */
    const val NUMBER_HOME = 0
    const val NUMBER_EXPLORE = 1
    const val NUMBER_RADIO = 2
    const val NUMBER_LIBRARY = 3
    const val NUMBER_SEARCH = 4
    const val NUMBER_BOOKS = 5

    /** Each tab's number, by the name it is stored under. Checked against [ORDER] below. */
    val NUMBERS: Map<String, Int> = mapOf(
        HOME to NUMBER_HOME,
        EXPLORE to NUMBER_EXPLORE,
        RADIO to NUMBER_RADIO,
        LIBRARY to NUMBER_LIBRARY,
        BOOKS to NUMBER_BOOKS,
        SEARCH to NUMBER_SEARCH,
    )

    init {
        require(NUMBERS.keys == ORDER.toSet()) {
            "Every tab in ORDER needs a number, and no number may be left over: " +
                "ORDER=${ORDER}, NUMBERS=${NUMBERS.keys}"
        }
    }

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

/**
 * The bar's positions and the tabs' numbers, kept in step.
 *
 * The bar answers a tap with a position in what it drew, and the app navigates
 * by the tab's number; the two are only the same list while every tab is on the
 * bar. Plain Kotlin, so the mapping is tested rather than assumed.
 */
class BarOrder(hidden: Set<String>) {
    /** The tabs on the bar, in the order it draws them. */
    val keys: List<String> = visibleTabs(hidden)

    /** Each of them, by number. */
    val numbers: List<Int> = keys.map { BottomTabs.NUMBERS.getValue(it) }

    /**
     * Where [tab] sits on the bar, or -1 when it is not on the bar at all.
     *
     * -1 rather than 0 on purpose: a tab can be off the bar and still be the
     * page on screen — a deep link, or the spoken-word search — and answering 0
     * would draw Home as selected underneath that page. The bar draws no
     * selection when it is handed -1.
     */
    fun positionOf(tab: Int): Int = numbers.indexOf(tab)

    /** The tab a bar position stands for, or null if the bar has since changed. */
    fun tabAt(position: Int): Int? = numbers.getOrNull(position)
}
