package khaled.hassan.tune13

import khaled.hassan.tune13.ui.replay.year.ReplayChapter
import khaled.hassan.tune13.ui.replay.year.YearSlide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ring on Home counts chapters, so what counts as a watched chapter has to
 * be the same answer every time: the story has reached the last card of it.
 */
class ReplayChaptersTest {

    private val full = listOf(
        YearSlide.OPENER,
        YearSlide.MINUTES,
        YearSlide.BUSIEST_DAY,
        YearSlide.CLOCK,
        YearSlide.GENRES,
        YearSlide.ARTIST_REVEAL,
        YearSlide.TOP_ARTISTS,
        YearSlide.SONG_REVEAL,
        YearSlide.TOP_SONGS,
        YearSlide.ALBUMS,
        YearSlide.MONTHS,
        YearSlide.DISCOVERY,
        YearSlide.SUMMARY,
    )

    @Test
    fun `every card belongs to exactly one chapter`() {
        for (slide in YearSlide.entries) {
            val owning = ReplayChapter.entries.filter { slide in it.cards }
            assertEquals("$slide", 1, owning.size)
        }
    }

    @Test
    fun `a full year is six chapters`() {
        assertEquals(6, ReplayChapter.of(full).size)
        assertEquals(ReplayChapter.entries, ReplayChapter.of(full))
    }

    @Test
    fun `the first card marks its chapter`() {
        assertEquals(listOf(ReplayChapter.OPENING), ReplayChapter.through(full, 0))
    }

    @Test
    fun `a chapter is seen as soon as its first card is shown`() {
        // The routine chapter opens on the busiest day, the third card.
        assertEquals(listOf(ReplayChapter.OPENING), ReplayChapter.through(full, 1))
        assertEquals(listOf(ReplayChapter.OPENING, ReplayChapter.ROUTINE), ReplayChapter.through(full, 2))
        // The artist chapter opens on genres, the fifth card.
        assertEquals(
            listOf(ReplayChapter.OPENING, ReplayChapter.ROUTINE, ReplayChapter.ARTIST),
            ReplayChapter.through(full, 4),
        )
    }

    @Test
    fun `no chapter is longer than three cards`() {
        for (chapter in ReplayChapter.entries) {
            assertTrue("$chapter has ${chapter.cards.size}", chapter.cards.size <= 3)
        }
    }

    @Test
    fun `chapters come back in the order the story tells them`() {
        assertEquals(
            listOf(
                ReplayChapter.OPENING,
                ReplayChapter.ROUTINE,
                ReplayChapter.ARTIST,
                ReplayChapter.SONGS,
                ReplayChapter.COLLECTION,
            ),
            ReplayChapter.through(full, 9),
        )
    }

    @Test
    fun `the last card means the whole year is watched`() {
        assertEquals(ReplayChapter.entries, ReplayChapter.through(full, full.lastIndex))
    }

    @Test
    fun `an index past the end still means everything`() {
        assertEquals(ReplayChapter.entries, ReplayChapter.through(full, 999))
    }

    @Test
    fun `a year with fewer cards still marks what it told`() {
        val short = listOf(YearSlide.OPENER, YearSlide.MINUTES, YearSlide.SUMMARY)
        assertEquals(
            listOf(ReplayChapter.OPENING, ReplayChapter.WRAP_UP),
            ReplayChapter.of(short),
        )
        // The opener opens the first chapter, and the summary the last.
        assertEquals(listOf(ReplayChapter.OPENING), ReplayChapter.through(short, 0))
        assertTrue(ReplayChapter.through(short, 2).contains(ReplayChapter.WRAP_UP))
    }
}
