package khaled.hassan.tune13.ui.replay.year

/**
 * The year story's cards, grouped into the six chapters the ring on Home counts.
 *
 * The ring is 35 dp across and the year tells up to thirteen cards, so a
 * segment per card would be a dashed circle with nothing to read in it. A
 * chapter is a handful of cards told one after another, and its segment goes
 * quiet once the story has moved past the last of them.
 *
 * The order here is the order the story tells them, not a tidier one: a
 * segment that lights up out of turn would say the wrong thing about where
 * the person is. That is why [GENRES] sits with the numbers — the story puts
 * it before the artist reveal, and every chapter has to be one unbroken run of
 * cards for "moved past it" to mean anything.
 */
enum class ReplayChapter {
    /** Opener, minutes, busiest day, clock, genres: the year in figures. */
    NUMBERS,

    /** The artist reveal and the top artists. */
    ARTISTS,

    /** The song reveal, the top songs, and the albums they came from. */
    SONGS,

    /** The year laid out month by month. */
    MONTHS,

    /** What was new this year. */
    DISCOVERIES,

    /** The card people send. */
    SUMMARY;

    /** The cards this chapter tells, in the order the story tells them. */
    val cards: List<YearSlide>
        get() = when (this) {
            NUMBERS -> listOf(
                YearSlide.OPENER,
                YearSlide.MINUTES,
                YearSlide.BUSIEST_DAY,
                YearSlide.CLOCK,
                YearSlide.GENRES,
            )
            ARTISTS -> listOf(YearSlide.ARTIST_REVEAL, YearSlide.TOP_ARTISTS)
            SONGS -> listOf(YearSlide.SONG_REVEAL, YearSlide.TOP_SONGS, YearSlide.ALBUMS)
            MONTHS -> listOf(YearSlide.MONTHS)
            DISCOVERIES -> listOf(YearSlide.DISCOVERY)
            SUMMARY -> listOf(YearSlide.SUMMARY)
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

        /** The chapter a card belongs to. */
        fun of(slide: YearSlide): ReplayChapter =
            entries.first { slide in it.cards }
    }
}
