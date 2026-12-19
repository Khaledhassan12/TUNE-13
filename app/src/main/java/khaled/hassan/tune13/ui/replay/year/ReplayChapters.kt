package khaled.hassan.tune13.ui.replay.year

/**
 * The year story's cards, grouped into the six chapters the ring on Home counts.
 *
 * The ring is 35 dp across and the year tells up to thirteen cards, so a
 * segment per card would be a dashed circle with nothing to read in it. Six
 * chapters is the most that stays legible, and they are consecutive pairs in
 * the order the story tells them, so the ring moves every second card at most.
 *
 * The one chapter with three cards is the artist chapter: genres, the artist
 * reveal and the top artists sit next to each other in the story, and splitting
 * them would put two cards of the same subject on opposite sides of the ring.
 * Every other chapter is two.
 *
 * The order here is the order the story tells them, not a tidier one: a
 * segment that lights up out of turn would say the wrong thing about where the
 * person is, and a chapter has to be one unbroken run of cards for "reached
 * the end of it" to mean anything.
 */
enum class ReplayChapter {
    /** The opener and the minutes: how the year starts. */
    OPENING,

    /** The busiest day and the clock: when it was listened to. */
    ROUTINE,

    /** Genres, the artist reveal and the top artists: who it was. */
    ARTIST,

    /** The song reveal and the top songs. */
    SONGS,

    /** The albums, and the months they were played in. */
    COLLECTION,

    /** What was new this year, and the card people send. */
    WRAP_UP;

    /** The cards this chapter tells, in the order the story tells them. */
    val cards: List<YearSlide>
        get() = when (this) {
            OPENING -> listOf(YearSlide.OPENER, YearSlide.MINUTES)
            ROUTINE -> listOf(YearSlide.BUSIEST_DAY, YearSlide.CLOCK)
            ARTIST -> listOf(YearSlide.GENRES, YearSlide.ARTIST_REVEAL, YearSlide.TOP_ARTISTS)
            SONGS -> listOf(YearSlide.SONG_REVEAL, YearSlide.TOP_SONGS)
            COLLECTION -> listOf(YearSlide.ALBUMS, YearSlide.MONTHS)
            WRAP_UP -> listOf(YearSlide.DISCOVERY, YearSlide.SUMMARY)
        }

    companion object {
        /**
         * The chapters a year actually tells, in story order.
         *
         * Which cards a year has depends on its data — a year with no busiest
         * day tells no busiest-day card — so a chapter with nothing left in it
         * gets no segment rather than an empty one.
         */
        fun of(slides: List<YearSlide>): List<ReplayChapter> {
            val told = slides.toSet()
            return entries.filter { chapter -> chapter.cards.any { it in told } }
        }

        /**
         * The chapters the story has shown by the time it is on [index].
         *
         * A chapter counts as seen the moment its first card is on screen, the
         * way opening a status marks it seen: no playback requirement, no need
         * to reach the end of the chapter, no need to finish it. Swiping through
         * marks each chapter as it appears, and leaving halfway keeps whatever
         * was shown.
         */
        fun through(slides: List<YearSlide>, index: Int): List<ReplayChapter> {
            if (slides.isEmpty()) return emptyList()
            val at = index.coerceIn(0, slides.lastIndex)
            return entries.filter { chapter ->
                val first = slides.indexOfFirst { it in chapter.cards }
                first in 0..at
            }
        }

        /** The chapter a card belongs to. */
        fun of(slide: YearSlide): ReplayChapter =
            entries.first { slide in it.cards }
    }
}
