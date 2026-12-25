package khaled.hassan.tune13.data.luck

import kotlin.math.ln
import kotlin.random.Random

/**
 * What "your luck today" can hand back.
 *
 * The four are the things this app can start playing out of a listening
 * history alone: a track, an album, a podcast episode, and the chapter a book
 * was left at.
 */
enum class LuckKind {
    SONG,
    ALBUM,
    EPISODE,
    CHAPTER,
}

/** Why this one came up, which the card says in a single line. */
enum class LuckReason {
    /** Played again and again — see [LuckPicker.OFTEN_PLAYS]. */
    OFTEN,

    /** Listened to before, but not enough to call it a favourite. */
    HEARD,

    /** Not played for a long time — see [LuckPicker.REDISCOVERY_AFTER_MS]. */
    REDISCOVERED,

    /** The place a book was left at. */
    CONTINUE,

    /**
     * Nothing is known about the listener yet, so the card offers something
     * Home has already put in front of them — see [LuckLibrary.feed].
     */
    TODAY,
}

/** Where a book's pick resumes: which chapter, and how far into it. */
data class LuckPlace(
    val chapterIndex: Int,
    val chapterCount: Int,
    val positionMs: Long,
)

/**
 * One thing the card could offer, with the numbers that decide whether it does.
 *
 * A candidate carries no score of its own. Scoring belongs to the picker, so
 * the same pool under different rules is a different object to test rather
 * than the same object with its arithmetic spread across two places.
 */
data class LuckCandidate(
    val kind: LuckKind,
    /** The track's video id, the album's browse id, or the book's id. */
    val id: String,
    val title: String,
    /** The artist, the show, or the book's author. */
    val subtitle: String = "",
    val artworkUrl: String? = null,
    /** Whole plays, as the history counts them. */
    val plays: Int = 0,
    /** Time actually spent with it, which a short track on repeat cannot inflate. */
    val listenedMs: Long = 0L,
    /** When it last played, or 0 when nothing recorded a time. */
    val lastPlayedMs: Long = 0L,
    /** Set for [LuckKind.CHAPTER] only. */
    val place: LuckPlace? = null,
) {
    /**
     * What the card remembers it has shown. Two kinds can carry the same id —
     * a book's chapter and one of its tracks, say — so the kind is part of it.
     */
    val key: String get() = "${kind.name.lowercase()}:$id"
}

/** Everything one draw is allowed to look at. */
data class LuckLibrary(
    val candidates: List<LuckCandidate> = emptyList(),
    /**
     * What has just played, newest first, so the card never hands back the
     * track still in the listener's ears. Ids rather than keys: an album whose
     * track just played is still a different thing to be offered.
     */
    val recentIds: List<String> = emptyList(),
    /** Where the day's first draw starts — see [LuckPicker.daySeed]. */
    val seed: Int = 0,
    /** The clock a draw measures "long ago" against. */
    val nowMs: Long = 0L,
    /**
     * What Home has already loaded for the listener, offered only when
     * [candidates] holds nothing — a first run, before anything has played.
     *
     * Nothing in here has been listened to, so nothing in here can be weighed
     * or called forgotten; it is a separate, simpler draw (see
     * [LuckPicker.pickFromFeed]).
     */
    val feed: List<LuckCandidate> = emptyList(),
)

/** The card's answer: one thing, and the reason it is that one. */
data class LuckPick(
    val candidate: LuckCandidate,
    val reason: LuckReason,
)

/**
 * Picks the one thing Home's "your luck today" card offers.
 *
 * ## Not a shuffle
 *
 * Shuffling everything would be the shortest implementation and the worst
 * card: it would spend most of its draws on things the listener played once,
 * years ago, and it would happily hand back the track that is playing. The
 * draw here is weighted by what the listener actually does — whole plays and
 * time spent — and holds back what has just played.
 *
 * ## The forgotten slice
 *
 * Weighting by plays alone has one failure: the things that are worth
 * resurfacing are, by definition, the ones with the lowest numbers. So one
 * draw in [REDISCOVERY_IN] comes from a separate slice of everything not
 * played for [REDISCOVERY_AFTER_MS], where the ordinary weights still decide
 * which of those it is. A listener's own forgotten favourites come back
 * without the card ever claiming that a track played once is a favourite.
 *
 * ## Deterministic
 *
 * Everything random comes from one [Random] seeded with the caller's seed, in
 * a fixed order, so the same pool and seed always produce the same pick — a
 * card that changes when the screen recomposes would be a bug nobody could
 * reproduce, and a test could pin nothing. The day's seed comes from
 * [daySeed], so the card is the same one all day and a different one
 * tomorrow; "another" passes the next seed along with what has been shown.
 */
object LuckPicker {

    /**
     * How many of the newest plays are held back. Enough to cover an evening's
     * listening without emptying a short history of everything worth offering.
     */
    const val RECENT_PLAYS_HELD_BACK = 12

    /** Past this, something counts as forgotten rather than current. */
    const val REDISCOVERY_AFTER_MS = 30L * 24 * 60 * 60 * 1000

    /** One draw in this many comes from the forgotten slice. */
    const val REDISCOVERY_IN = 4

    /** Whole plays from which a thing is said to be listened to a lot. */
    const val OFTEN_PLAYS = 3

    /** Time spent from which a thing is said to be listened to a lot, whatever its play count. */
    const val OFTEN_LISTENED_MS = 30L * 60 * 1000

    /** What one whole play is worth, next to an hour of listening. */
    private const val PLAY_WEIGHT = 3.0

    /** What an hour of listening is worth. */
    private const val HOUR_WEIGHT = 2.0

    /**
     * The seed the day's first draw uses, so the card holds still from morning
     * to night and changes tomorrow. [epochDay] is the local date as a day
     * count — `LocalDate.toEpochDay()` on Android, anything monotonic in tests.
     */
    fun daySeed(epochDay: Long): Int = epochDay.toInt()

    /**
     * Draws one thing out of [library].
     *
     * [exclude] is what this card has already offered in this session, keyed
     * by [LuckCandidate.key]; [seed] moves the draw along between them. Null
     * only when there is nothing left to offer at all — an empty pool and an
     * empty feed, or a pool made entirely of [exclude] — which the caller shows
     * as no card rather than as a made-up one.
     *
     * A listener with nothing behind them yet draws from [LuckLibrary.feed]
     * instead: a card that is dead until its owner has a history is a card that
     * is dead on the day it matters most.
     */
    fun pick(
        library: LuckLibrary,
        seed: Int = library.seed,
        exclude: Set<String> = emptySet(),
    ): LuckPick? {
        // A candidate with no plays and no time behind it has nothing to weigh
        // and nothing true to say about it, so it is not part of the draw.
        val pool = library.candidates.filter { it.key !in exclude && it.hasHistory }
        if (pool.isEmpty()) return pickFromFeed(library, seed, exclude)

        val recent = library.recentIds.toSet()
        // What just played is held back. When that leaves nothing — a very
        // short history, or a listener who has played everything recently —
        // the whole pool is fair game, because a repeat is a better card than
        // no card.
        val eligible = pool.filterNot { it.id in recent }.ifEmpty { pool }

        val forgotten = eligible.filter { it.isForgotten(library.nowMs) }
        val current = eligible.filterNot { it.isForgotten(library.nowMs) }

        val random = Random(seed)
        val slice = when {
            forgotten.isEmpty() -> current
            current.isEmpty() -> forgotten
            random.nextInt(REDISCOVERY_IN) == 0 -> forgotten
            else -> current
        }
        val chosen = slice.pickWeighted(random) ?: return null
        return LuckPick(chosen, reasonFor(chosen, library.nowMs))
    }

    /**
     * The draw for a listener whose history holds nothing: one thing off Home.
     *
     * Not weighted, because there is nothing to weight it with — every card in
     * [LuckLibrary.feed] is one play the listener has not had yet, and the
     * honest odds for finding out are the same for all of them. [seed] still
     * decides which, so the card holds still while it is looked at and moves on
     * with the next draw, and [exclude] still holds back what it has already
     * shown.
     */
    fun pickFromFeed(
        library: LuckLibrary,
        seed: Int = library.seed,
        exclude: Set<String> = emptySet(),
    ): LuckPick? {
        val feed = library.feed.filter { it.key !in exclude }
        if (feed.isEmpty()) return null
        return LuckPick(feed[Random(seed).nextInt(feed.size)], LuckReason.TODAY)
    }

    /**
     * Whether [this] has gone long enough without a play to be worth bringing
     * back.
     *
     * A missing timestamp is not silence: a month written before the history
     * kept one has no time to measure, and calling that "forgotten" would put
     * a label on a number nobody has.
     */
    fun LuckCandidate.isForgotten(nowMs: Long): Boolean =
        lastPlayedMs > 0L && nowMs - lastPlayedMs >= REDISCOVERY_AFTER_MS

    /** Whether anything at all is known about how much this has been listened to. */
    private val LuckCandidate.hasHistory: Boolean get() = plays > 0 || listenedMs > 0L

    /**
     * What a thing is worth drawing, from its own numbers.
     *
     * Both counts go through a logarithm so the shape of the listening decides
     * the odds rather than its absolute size: an album left running all night
     * is worth a lot more than a track played once, and nowhere near a
     * thousand times more, which is what the raw numbers would say.
     */
    private fun weight(candidate: LuckCandidate): Double =
        1.0 + ln(1.0 + candidate.plays) * PLAY_WEIGHT +
            ln(1.0 + candidate.listenedMs / 3_600_000.0) * HOUR_WEIGHT

    /**
     * One candidate, with each one's chance proportional to its weight.
     *
     * A running total rather than a list of ranges: the pool is a listener's
     * whole history, and building a prefix sum per draw would allocate an
     * array the size of it for one number.
     */
    private fun List<LuckCandidate>.pickWeighted(random: Random): LuckCandidate? {
        if (isEmpty()) return null
        var total = 0.0
        for (candidate in this) total += weight(candidate)
        // Every weight is at least 1, so this only guards a pool built by hand.
        if (total <= 0.0) return this[random.nextInt(size)]
        var left = random.nextDouble() * total
        for (candidate in this) {
            left -= weight(candidate)
            if (left <= 0.0) return candidate
        }
        return last()
    }

    /**
     * The line the card shows under the title.
     *
     * Each reason is a claim about the listener's own history, so each is only
     * made when it is true: "listened to a lot" needs the plays or the hours
     * behind it, and "forgotten" needs the silence.
     */
    private fun reasonFor(candidate: LuckCandidate, nowMs: Long): LuckReason = when {
        candidate.kind == LuckKind.CHAPTER -> LuckReason.CONTINUE
        candidate.isForgotten(nowMs) -> LuckReason.REDISCOVERED
        candidate.plays >= OFTEN_PLAYS || candidate.listenedMs >= OFTEN_LISTENED_MS -> LuckReason.OFTEN
        // Reached only by something with plays or time behind it — see
        // [hasHistory] — so "listened to before" is true however little.
        else -> LuckReason.HEARD
    }
}
