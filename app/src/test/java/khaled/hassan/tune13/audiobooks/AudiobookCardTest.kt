package khaled.hassan.tune13.audiobooks

import khaled.hassan.tune13.data.audiobooks.AudiobookChapterMark
import khaled.hassan.tune13.data.audiobooks.audiobookCardPlace
import khaled.hassan.tune13.data.audiobooks.booksGrid
import khaled.hassan.tune13.data.audiobooks.booksGridFlipped
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two things the books catalogue now decides for itself: which view it opens
 * on, and what a book card is allowed to say.
 *
 * Both are quiet when they are wrong. A catalogue that opens on rows looks like
 * a design choice rather than a bug; a card that grows a third line for a book
 * nobody has opened puts a ragged extra row on every shelf it is drawn on; and a
 * card that paints a share over a cover it cannot measure tells the listener he
 * is a third through a book the page has no way of measuring. So each one is
 * checked on the decision itself, without a phone: the view is [booksGrid] and
 * [booksGridFlipped], the card's line is [audiobookCardPlace].
 */
class AudiobookCardTest {

    private fun chapters(vararg lengths: Int?): List<AudiobookChapterMark> =
        lengths.mapIndexed { index, length ->
            AudiobookChapterMark(fileName = "chapter_$index.mp3", durationSec = length)
        }

    // ---- the view the catalogue opens on ----

    @Test
    fun theCatalogueOpensOnCovers() {
        // A phone that has never been asked draws the page's own default, not rows.
        // This is the behaviour: no stored answer means covers. (The constant the
        // default is written as is checked by the mutation run, not here.)
        assertTrue(booksGrid(null))
    }

    @Test
    fun aChosenViewIsWhatComesBackAfterARestart() {
        // What the phone holds is what the page draws, both ways: a listener who
        // asked for rows is not quietly moved back to covers on the next launch.
        assertTrue(booksGrid(true))
        assertFalse(booksGrid(false))
    }

    @Test
    fun theOneButtonInTheTopBarSwitchesBothWays() {
        assertFalse(booksGridFlipped(true))
        assertTrue(booksGridFlipped(false))
    }

    // ---- what a card may say ----

    @Test
    fun aBookHeHasNeverOpenedHasNoPlaceAndNoHairline() {
        // No bookmark: the card keeps the two lines it has always had.
        assertNull(audiobookCardPlace(null, 0L, chapters(100, 100, 100)))
    }

    @Test
    fun aBookmarkFromAnotherBookHasNoPlace() {
        // The chapter it stopped in is not one of this book's: a place worked out
        // against the wrong chapter list would be a confident lie.
        assertNull(audiobookCardPlace("chapter_9.mp3", 30_000L, chapters(100, 100)))
    }

    @Test
    fun aMeasuredBookSaysItsChapterAndItsShare() {
        val place = audiobookCardPlace("chapter_1.mp3", 50_000L, chapters(100, 100, 100, 100))!!
        assertEquals(1, place.chapterIndex)
        assertEquals(4, place.chapterCount)
        assertEquals(37, place.percent)
        assertEquals(0.37f, place.bar!!, 0.0001f)
    }

    @Test
    fun aBookWithAChapterOfUnknownLengthHasNoShareSoTheCardSaysNothing() {
        // LibriVox leaves some chapter lengths blank, so there is no share to
        // stand behind. The place is still known, but with no share the card
        // draws neither the line nor the hairline: a chapter number on its own
        // says less than the cover already does.
        val place = audiobookCardPlace("chapter_0.mp3", 10_000L, chapters(100, null, 100))!!
        assertEquals(0, place.chapterIndex)
        assertEquals(3, place.chapterCount)
        assertNull(place.percent)
        assertNull(place.bar)
    }

    @Test
    fun aBookJustOpenedIsAPlaceAtNothing() {
        // Opened and left at the very start: a place, an honest 0%, and an empty
        // hairline rather than no hairline at all.
        val place = audiobookCardPlace("chapter_0.mp3", 0L, chapters(100, 100))!!
        assertEquals(0, place.percent)
        assertEquals(0f, place.bar!!, 0.0001f)
    }
}
