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
 */
object AudiobookViewMode {
    private const val PREFS = "tune13_audiobooks"
    private const val KEY = "grid"

    private val mutableGrid = MutableStateFlow(false)
    private var loaded = false

    /** True when the books are drawn as a grid. */
    fun grid(context: Context): StateFlow<Boolean> {
        load(context)
        return mutableGrid.asStateFlow()
    }

    /** Flips the view, and keeps the answer. */
    fun toggle(context: Context) {
        load(context)
        mutableGrid.value = !mutableGrid.value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putBoolean(KEY, mutableGrid.value) }
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        mutableGrid.value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY, false)
    }
}
