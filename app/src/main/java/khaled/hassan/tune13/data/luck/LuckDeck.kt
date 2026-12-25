/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.luck

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The card's memory for one run of the app: the pick on it, and everything it
 * has already offered.
 *
 * One draw at a time and in order. A draw reads the history off the disk, so
 * [draw] suspends; the card shows the last answer until the next one is whole,
 * which is what keeps "another" from flashing an empty card between picks.
 *
 * The pool is rebuilt on every draw rather than held: what has just played is
 * the whole point of the rule that holds it back, and it changes while the app
 * is open. Reading a few months of aggregates costs less than the tap that
 * asked for it.
 */
class LuckDeck(private val context: Context) {

    private val _pick = MutableStateFlow<LuckPick?>(null)

    /** The pick on the card, or null before the first draw and when there is nothing to offer. */
    val pick: StateFlow<LuckPick?> = _pick.asStateFlow()

    /** What the card has shown, so "another" leads somewhere else. */
    private val shown = LinkedHashSet<String>()

    /** How many draws this run has made; each one moves the seed along. */
    private var draws = 0

    /**
     * Draws the next pick, holding back [nowPlayingId] along with the rest of
     * the recent plays.
     *
     * When every candidate has been shown already the deck starts again rather
     * than running dry: a second round beats a card that has stopped answering.
     */
    suspend fun draw(nowPlayingId: String? = null) {
        val library = LuckSignals.library(context, nowPlayingId)
        val seed = library.seed + draws
        var pick = LuckPicker.pick(library, seed = seed, exclude = shown)
        if (pick == null && shown.isNotEmpty()) {
            shown.clear()
            pick = LuckPicker.pick(library, seed = seed)
        }
        draws++
        pick?.let { shown += it.candidate.key }
        _pick.value = pick
    }
}
