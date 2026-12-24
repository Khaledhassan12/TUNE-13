package khaled.hassan.tune13.audiobooks

import khaled.hassan.tune13.data.audiobooks.AudiobookBookmark
import khaled.hassan.tune13.data.audiobooks.AudiobookChapterMark
import khaled.hassan.tune13.data.audiobooks.AudiobookProgress
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import khaled.hassan.tune13.data.audiobooks.audiobookPlace
import khaled.hassan.tune13.ui.screens.audiobookHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Where a bookmark sits in its book, what a bookmark keeps, and the words the
 * page says them with.
 *
 * The place is the one thing on the listening history that can be quietly
 * wrong: a fraction worked out from the wrong chapter list tells the listener
 * they are a third through a book they have barely started, and nothing about
 * the screen looks broken while it does. The second thing is that the row has
 * to still have its numbers on a cold start, which is what the bookmark keeping
 * its chapters is for. The third is that the record is there at all: it used to
 * start where the shelf ended, so a listener with five books or fewer had no
 * history on the page.
 */
class AudiobooksViewTest {

    private fun chapters(vararg lengths: Int?, files: List<String>? = null): List<AudiobookChapterMark> =
        (files ?: (0 until lengths.size).map { "chapter_$it.mp3" })
            .mapIndexed { index, file -> AudiobookChapterMark(fileName = file, durationSec = lengths[index]) }

    private fun bookmarksOf(count: Int): List<AudiobookBookmark> =
        // Most recently listened first, as the page keeps them: book-<count> was
        // the last one heard, book-1 the first.
        (count downTo 1).map { n ->
            AudiobookBookmark(
                book = AudiobookSummary(
                    id = "book-$n",
                    title = "Book $n",
                    author = "An Author",
                    runtime = "1:00:00",
                ),
                fileName = "chapter_0.mp3",
                positionMs = 0L,
                updatedAt = 1_700_000_000_000L + n,
                chapters = chapters(100, 100),
            )
        }

    @Test
    fun theFirstChapterStartsAtTheBeginning() {
        val place = audiobookPlace("chapter_0.mp3", 0L, chapters(100, 100, 100))!!
        assertEquals(0, place.chapterIndex)
        assertEquals(3, place.chapterCount)
        assertEquals(0, place.percent)
        assertTrue(place.measured)
    }

    @Test
    fun halfWayThroughTheSecondChapterIsJustOverAThird() {
        // 50 s into chapter 2 of 4 x 100 s: 150 s of 400 s.
        val place = audiobookPlace("chapter_1.mp3", 50_000L, chapters(100, 100, 100, 100))!!
        assertEquals(1, place.chapterIndex)
        assertEquals(4, place.chapterCount)
        assertEquals(37, place.percent)
        assertTrue(place.measured)
    }

    @Test
    fun theLastSecondOfTheLastChapterIsTheWholeBook() {
        val place = audiobookPlace("chapter_2.mp3", 100_000L, chapters(100, 100, 100))!!
        assertEquals(2, place.chapterIndex)
        assertEquals(100, place.percent)
    }

    @Test
    fun aPositionPastTheEndOfAChapterStopsAtItsEnd() {
        // The player can report a position past the length it was told: it is
        // clamped rather than allowed to paint the ring past 100%.
        val place = audiobookPlace("chapter_0.mp3", 900_000L, chapters(100, 100))!!
        assertEquals(50, place.percent)
    }

    @Test
    fun aChapterWithNoLengthStillHasAPlace() {
        // The catalogue gives no length for some chapters; the book still has
        // an honest place, as the chapter it is in out of the chapters there are.
        val place = audiobookPlace("chapter_1.mp3", 10_000L, chapters(null, null, null, null))!!
        assertEquals(1, place.chapterIndex)
        assertEquals(4, place.chapterCount)
        assertEquals(50, place.percent)
        assertFalse("a book with no lengths at all was not measured", place.measured)
    }

    @Test
    fun aBookWithOneUnknownChapterSaysItIsNotMeasured() {
        // 50 s into chapter 2, two chapters of 100 s and one of no length. The
        // unknown chapter cannot be counted, so the share that comes out is the
        // most he can have heard, and the place says so rather than claiming it.
        val place = audiobookPlace("chapter_1.mp3", 50_000L, chapters(100, 100, null))!!
        assertEquals(1, place.chapterIndex)
        assertEquals(3, place.chapterCount)
        assertFalse(place.measured)
        // Measured over the two known chapters only: 150 s of 200 s.
        assertEquals(75, place.percent)
    }

    @Test
    fun aFileThatIsNotOneOfTheChaptersHasNoPlace() {
        // A bookmark from another book, or one written before the book was
        // re-read: better no place than a wrong one.
        assertNull(audiobookPlace("chapter_9.mp3", 0L, chapters(100, 100)))
        assertNull(audiobookPlace("chapter_0.mp3", 0L, emptyList()))
    }

    @Test
    fun aBookmarkKeepsTheChaptersItsPlaceNeeds() {
        // The page's chapter cache is memory only, so a bookmark that did not
        // keep the lengths would come back after a restart with no numbers at
        // all - which is exactly the state the feature is judged in.
        val book = AudiobookSummary(id = "book", title = "A Book", author = "An Author", runtime = "1:40:00")
        val kept = listOf(
            AudiobookChapterMark("one.mp3", 100),
            AudiobookChapterMark("two.mp3", null),
            AudiobookChapterMark("three.mp3", 300),
        )
        val written = AudiobookProgress.encode(
            listOf(AudiobookBookmark(book, "two.mp3", 30_000L, 1_700_000_000_000L, kept)),
        )
        val read = AudiobookProgress.decode(written).single()
        assertEquals(kept, read.chapters)
        assertEquals("two.mp3", read.fileName)
        assertEquals(30_000L, read.positionMs)
        assertEquals("book", read.book.id)
        // And the row can say where he is from those chapters alone.
        val place = audiobookPlace(read.fileName, read.positionMs, read.chapters)!!
        assertEquals(1, place.chapterIndex)
        assertEquals(3, place.chapterCount)
        assertFalse(place.measured)
    }

    @Test
    fun theChaptersLiveBesideTheBookmarksNotInsideThem() {
        // The bookmark is rewritten every few seconds while a book plays, the
        // chapters are written once when it is opened: they are kept apart so a
        // tick does not carry a sixty-chapter book into the file with it.
        val book = AudiobookSummary(id = "book", title = "A Book", author = "An Author", runtime = "1:40:00")
        val kept = listOf(AudiobookChapterMark("one.mp3", 100), AudiobookChapterMark("two.mp3", 200))
        val mark = AudiobookBookmark(book, "two.mp3", 50_000L, 1_700_000_000_000L, kept)

        val bookmarkFile = AudiobookProgress.encode(listOf(mark), withChapters = false)
        val stored = AudiobookProgress.decode(bookmarkFile).single()
        assertTrue("the bookmark file still carried its chapters", stored.chapters.isEmpty())

        val chapters = AudiobookProgress.decodeChapters(AudiobookProgress.encodeChapters(listOf(mark)))
        val place = audiobookPlace(stored.fileName, stored.positionMs, chapters.getValue(stored.book.id))!!
        assertEquals(1, place.chapterIndex)
        assertEquals(2, place.chapterCount)
        // 100 s of chapter one and 50 s into chapter two, of 300 s.
        assertEquals(50, place.percent)
        assertTrue(place.measured)
    }

    @Test
    fun aBookmarkWrittenBeforeChaptersWereKeptStillReads() {
        // A file from the build before this one: no chapters, and it must read as
        // a bookmark without them rather than as no bookmarks at all.
        val old = """[{"id":"book","title":"A Book","author":"An Author","runtime":"1:00:00",""" +
            """"file":"one.mp3","position":5000,"at":1700000000000}]"""
        val read = AudiobookProgress.decode(old).single()
        assertEquals("book", read.book.id)
        assertEquals(5_000L, read.positionMs)
        assertTrue(read.chapters.isEmpty())
    }

    @Test
    fun theHistoryIsEveryBookHeHasListenedTo() {
        // Three books, and all three are in the history. The record used to start
        // after the shelf, so with five books or fewer it was empty and the
        // section vanished - which is the listener who has only just started.
        val history = audiobookHistory(bookmarksOf(3))
        assertEquals(3, history.rows.size)
        assertEquals(listOf("book-3", "book-2", "book-1"), history.rows.map { it.book.id })
        assertFalse("three books were reported as cut", history.capped)
    }

    @Test
    fun fiveBooksFillTheShelfAndStillHaveAHistory() {
        val history = audiobookHistory(bookmarksOf(5))
        assertEquals(5, history.rows.size)
        assertFalse(history.capped)
    }

    @Test
    fun aLongHistoryStopsAtTenAndSaysItWasCut() {
        // Thirty books is a page of its own: the record keeps the ten most recent
        // and the page says how many there are, rather than ending as if ten were
        // the whole of it.
        val history = audiobookHistory(bookmarksOf(30))
        assertEquals(10, history.rows.size)
        assertEquals(30, history.total)
        assertTrue("thirty books were not reported as cut", history.capped)
        assertEquals("book-30", history.rows.first().book.id)
        assertEquals("book-21", history.rows.last().book.id)
    }

    @Test
    fun noBooksIsAnEmptyHistoryRatherThanACutOne() {
        val history = audiobookHistory(emptyList())
        assertTrue(history.rows.isEmpty())
        assertEquals(0, history.total)
        assertFalse(history.capped)
    }

    @Test
    fun everyLanguageHasTheViewAndHistoryStrings() {
        val keys = listOf(
            "audiobooks_view_grid",
            "audiobooks_view_list",
            "audiobooks_history",
            "audiobooks_history_chapter",
            "audiobooks_history_percent",
            "audiobooks_history_capped",
            "audiobooks_card_free",
        )
        val root = File(".").canonicalFile
        val res = listOf(File(root, "app/src/main/res"), File(root, "src/main/res"))
            .firstOrNull { it.isDirectory }
            ?: error("res not found from $root")
        val locales = res.listFiles { file -> file.isDirectory && file.name.startsWith("values") }
            ?.filter { File(it, "strings.xml").isFile }
            .orEmpty()
        assertTrue("no locale files found under $res", locales.size >= 21)
        for (locale in locales) {
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File(locale, "strings.xml"))
            val names = mutableSetOf<String>()
            val nodes = document.getElementsByTagName("string")
            for (index in 0 until nodes.length) {
                nodes.item(index).attributes.getNamedItem("name")?.nodeValue?.let(names::add)
            }
            for (key in keys) {
                assertTrue("${locale.name} is missing $key", key in names)
            }
        }
    }
}
