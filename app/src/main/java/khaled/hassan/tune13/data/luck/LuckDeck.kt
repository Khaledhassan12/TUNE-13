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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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

    /**
     * One draw at a time. Two taps, or a first draw racing the Home feed
     * landing, would otherwise read the history twice and write the card twice
     * in an order nobody chose.
     */
    private val drawing = Mutex()

    private val _pick = MutableStateFlow<LuckPick?>(null)

    /** The pick on the card, or null before the first draw and when there is nothing to offer. */
    val pick: StateFlow<LuckPick?> = _pick.asStateFlow()

    /** What the card has shown, so "another" leads somewhere else. */
    private val shown = LinkedHashSet<String>()

    /** How many draws this run has made; each one moves the seed along. */
    private var draws = 0

    /**
     * What Home has already loaded, for a listener whose history holds nothing.
     *
     * Set by the card's controller as the feed lands; empty until then, and
     * empty for good offline, which is what the card's quiet face is for.
     */
    var feed: List<LuckCandidate> = emptyList()

    /**
     * The seed the last draw used. The card's own wording is chosen from it, so
     * the sentence and the pick it belongs to always move together.
     */
    var seed: Int = 0
        private set

    /** Whether a draw has finished at least once, so "nothing to offer" can be told from "not drawn yet". */
    var drawn: Boolean = false
        private set

    /**
     * Draws the next pick, holding back [nowPlayingId] along with the rest of
     * the recent plays.
     *
     * When every candidate has been shown already the deck starts again rather
     * than running dry: a second round beats a card that has stopped answering.
     */
    suspend fun draw(nowPlayingId: String? = null) = drawing.withLock {
        val library = LuckSignals.library(context, nowPlayingId).copy(feed = feed)
        val seed = library.seed + draws
        this.seed = seed
        var pick = LuckPicker.pick(library, seed = seed, exclude = shown)
        if (pick == null && shown.isNotEmpty()) {
            shown.clear()
            pick = LuckPicker.pick(library, seed = seed)
        }
        draws++
        pick?.let { shown += it.candidate.key }
        _pick.value = pick
        drawn = true
    }
}
