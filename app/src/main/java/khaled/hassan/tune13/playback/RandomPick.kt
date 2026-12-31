package khaled.hassan.tune13.playback

import khaled.hassan.tune13.data.luck.LuckCandidate
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckLibrary
import khaled.hassan.tune13.data.luck.LuckPicker

/**
 * The song to start when the app opens with "start with the last song" off.
 *
 * The draw is the luck card's own picker, unchanged: it already weighs a history by whole plays
 * and time spent, holds back what has just played, and gives the same answer for the same seed.
 * Two things are taken away from it here.
 *
 * Songs only. An album, a podcast episode or the chapter a book was left at is not something
 * this starts, so those candidates are dropped before the draw rather than filtered after it,
 * which would let an album win and leave nothing to play.
 *
 * History only. The picker falls back to Home's feed when nothing has played yet, which is right
 * for a card the listener is looking at and wrong for a start that comes out of what they have
 * listened to: an empty history means nothing starts, not something they never chose.
 */
object RandomPick {
    fun choose(library: LuckLibrary, seed: Int): LuckCandidate? =
        LuckPicker.pick(
            library.copy(
                candidates = library.candidates.filter { it.kind == LuckKind.SONG },
                feed = emptyList(),
            ),
            seed = seed,
        )?.candidate
}
