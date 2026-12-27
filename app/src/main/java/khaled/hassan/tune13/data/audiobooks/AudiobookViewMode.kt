package khaled.hassan.tune13.data.audiobooks

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the audiobooks page shows its books as cards in a grid or as rows in
 * a list, kept on the phone so the page opens the way it was left.
 *
 * The page's own preference rather than a setting: it is a view of one page,
 * changed by the button in that page's top bar, and it belongs beside the
 * bookmarks it sits among rather than in the app's settings list.
 *
 * The catalogue opens on covers - see [BOOKS_OPEN_AS_GRID] - and the stored
 * answer is read through [booksGrid], so a phone that has never been asked and
 * the very first frame of the page give the same answer, and a listener who
 * chose rows keeps them.
 */
object AudiobookViewMode {
    private const val PREFS = "tune13_audiobooks"
    private const val KEY = "grid"

    private val mutableGrid = MutableStateFlow(BOOKS_OPEN_AS_GRID)
    private var loaded = false

    /** True when the books are drawn as a grid. */
    fun grid(context: Context): StateFlow<Boolean> {
        load(context)
        return mutableGrid.asStateFlow()
    }

    /** Flips the view, and keeps the answer. */
    fun toggle(context: Context) {
        load(context)
        mutableGrid.value = booksGridFlipped(mutableGrid.value)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putBoolean(KEY, mutableGrid.value) }
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // An answer that was never stored is not a "no": the page's own default
        // is the answer until the button in the top bar says otherwise.
        mutableGrid.value = booksGrid(if (prefs.contains(KEY)) prefs.getBoolean(KEY, BOOKS_OPEN_AS_GRID) else null)
    }
}
