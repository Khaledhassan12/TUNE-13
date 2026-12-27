package khaled.hassan.tune13.audiobooks

import khaled.hassan.tune13.data.audiobooks.AudiobookBookmark
import khaled.hassan.tune13.data.audiobooks.AudiobookChapterMark
import khaled.hassan.tune13.data.audiobooks.AudiobookListening
import khaled.hassan.tune13.data.audiobooks.AudiobookPlace
import khaled.hassan.tune13.data.audiobooks.AudiobookProgress
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import khaled.hassan.tune13.data.audiobooks.audiobookPlace
import khaled.hassan.tune13.data.audiobooks.audiobookWhen
import khaled.hassan.tune13.ui.screens.audiobookHistory
import khaled.hassan.tune13.ui.screens.audiobookTimeLeft
import khaled.hassan.tune13.ui.screens.audiobookTotals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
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
    fun theCountdownStartsAtTheWholeBookAndEndsAtZero() {
        // The player's whole-book bar counts down from the book, not the chapter:
        // three chapters of 100 s are 300 s, and the last second of the last one
        // has nothing left in it.
        val start = audiobookPlace("chapter_0.mp3", 0L, chapters(100, 100, 100))!!
        assertEquals(300_000L, start.leftMs)
        val end = audiobookPlace("chapter_2.mp3", 100_000L, chapters(100, 100, 100))!!
        assertEquals(0L, end.leftMs)
    }

    @Test
    fun skippingAChapterMovesTheCountdownByThatChapter() {
        // Half way through chapter 1, then the start of chapter 2: the difference
        // is exactly the half chapter left behind, which is what makes the bar
        // move by the right amount when a chapter is skipped.
        val book = chapters(100, 200, 100)
        val before = audiobookPlace("chapter_0.mp3", 50_000L, book)!!
        val after = audiobookPlace("chapter_1.mp3", 0L, book)!!
        assertEquals(50_000L, before.leftMs!! - after.leftMs!!)
    }

    @Test
    fun aBookThatCannotBeMeasuredHasNoCountdown() {
        // A countdown from a total the book does not have is a wrong number that
        // looks right: the bar keeps its share and says nothing about time left.
        val place = audiobookPlace("chapter_1.mp3", 50_000L, chapters(100, 100, null))!!
        assertNull(place.leftMs)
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
    fun theEndOfTheLastChapterIsAFinishedBook() {
        // Finished is the place's own answer, not a flag kept beside it: the player
        // stops a second or two short of the length it was told, so the last couple of
        // seconds of the last chapter count as the end of the book.
        val out = audiobookPlace("chapter_2.mp3", 100_000L, chapters(100, 100, 100))!!
        assertTrue("a book heard to its last second was not finished", out.finished)
        assertNull("a finished book still offered a time left", audiobookTimeLeft(out, finished = true))

        val stoppingShort = audiobookPlace("chapter_2.mp3", 98_500L, chapters(100, 100, 100))!!
        assertTrue("a book stopped just short of its end was not finished", stoppingShort.finished)

        val aChapterLeft = audiobookPlace("chapter_2.mp3", 40_000L, chapters(100, 100, 100))!!
        assertFalse("a book with a chapter left was called finished", aChapterLeft.finished)
        assertEquals(60_000L, audiobookTimeLeft(aChapterLeft, finished = false))
    }

    @Test
    fun aBookWithAnUnknownChapterIsNeverFinishedAndHasNoTimeLeft() {
        // Its place cannot say where the end is, so it cannot say he reached it - and it
        // cannot say what is left of the book either. The same condition the share is
        // refused on, because a total short by an unknown chapter is short by it.
        val place = audiobookPlace("chapter_2.mp3", 100_000L, chapters(100, 100, null))!!
        assertFalse(place.finished)
        assertNull("a book that cannot be measured was given a time left", place.leftMs)
        assertNull("a book that cannot be measured was given a time left", audiobookTimeLeft(place, finished = false))
    }

    @Test
    fun theTimeLeftIsTheWholeBookLessWhatHeHeard() {
        // 50 s into chapter 2 of four of 100 s: 150 s heard of 400 s, so 250 s left.
        // The figure is the place's own leftMs, which the book page adds for the same
        // reason; the row only decides whether it may be said.
        val place = audiobookPlace("chapter_1.mp3", 50_000L, chapters(100, 100, 100, 100))!!
        assertEquals(250_000L, place.leftMs)
        assertEquals(250_000L, audiobookTimeLeft(place, finished = false))
    }

    @Test
    fun noPlaceNoTimeLeft() {
        assertNull(audiobookTimeLeft(null, finished = false))
        // And a figure offered by a book that cannot be measured is refused here, whatever
        // the place hands over: the row's rule is its own.
        val unmeasured = AudiobookPlace(chapterIndex = 0, chapterCount = 3, fraction = 0.5f, measured = false, leftMs = 60_000L)
        assertNull(audiobookTimeLeft(unmeasured, finished = false))
    }

    @Test
    fun aJumpIsASeekAndNotListening() {
        // The one thing that has to hold for the totals line: dragging the bar is not
        // time heard. Two seconds reported a second at a time are two seconds; a minute
        // of movement in one step is the listener moving the bar.
        val listening = AudiobookListening()
        listening.anchor("book", "chapter_0.mp3", 0L)
        listening.sample("book", "chapter_0.mp3", 1_000L)
        listening.sample("book", "chapter_0.mp3", 2_000L)
        assertEquals(2_000L, listening.commit())

        listening.sample("book", "chapter_0.mp3", 62_000L)
        assertEquals("a seek forward was counted as listening", 0L, listening.commit())

        listening.sample("book", "chapter_0.mp3", 10_000L)
        assertEquals("a seek back was counted as listening", 0L, listening.commit())
    }

    @Test
    fun tenSecondsInOneStepIsAlreadyASeek() {
        // "Under ten seconds at a time" is the rule, so 9 999 ms is listening and the
        // step past it is not.
        val listening = AudiobookListening()
        listening.anchor("book", "chapter_0.mp3", 0L)
        listening.sample("book", "chapter_0.mp3", 9_999L)
        assertEquals(9_999L, listening.commit())
        listening.sample("book", "chapter_0.mp3", 20_000L)
        assertEquals("a ten-second step was counted as listening", 0L, listening.commit())
    }

    @Test
    fun aChapterChangeIsNotListeningEither() {
        // The next chapter starts at zero, so the step from the end of one file to the
        // start of the next says nothing about time heard. The seconds heard before it
        // are kept.
        val listening = AudiobookListening()
        listening.anchor("book", "chapter_0.mp3", 0L)
        listening.sample("book", "chapter_0.mp3", 5_000L)
        listening.sample("book", "chapter_1.mp3", 0L)
        listening.sample("book", "chapter_1.mp3", 1_000L)
        assertEquals(6_000L, listening.commit())
    }

    @Test
    fun anotherBookIsNotFollowedOnFromWhereTheLastOneStopped() {
        val listening = AudiobookListening()
        listening.anchor("one", "chapter_0.mp3", 120_000L)
        // A different book at 2 s is not a step back of 118 s and not a step forward
        // either: it is another book, and the tally starts counting when it is anchored.
        assertEquals(0L, listening.sample("two", "chapter_0.mp3", 2_000L))
        assertEquals(0L, listening.commit())
    }

    @Test
    fun theTimeHeardSurvivesABackupAndAnOldBackupStillRestores() {
        val book = AudiobookSummary(id = "book", title = "A Book", author = "An Author", runtime = "1:40:00")
        val mark = AudiobookBookmark(book, "one.mp3", 30_000L, 1_700_000_000_000L, emptyList(), listened = 754_000L)
        assertEquals(754_000L, AudiobookProgress.decode(AudiobookProgress.encode(listOf(mark))).single().listened)

        // A backup written before the time was counted restores as a bookmark with none
        // of it, not as no bookmark at all.
        val old = """[{"id":"book","title":"A Book","author":"An Author","runtime":"1:00:00",""" +
            """"file":"one.mp3","position":5000,"at":1700000000000}]"""
        val restored = AudiobookProgress.decode(old).single()
        assertEquals(0L, restored.listened)
        assertEquals(5_000L, restored.positionMs)
    }

    @Test
    fun theTotalsCountTheBooksHeardOutAndTheTimeHeard() {
        fun mark(id: String, file: String, positionMs: Long, listened: Long) = AudiobookBookmark(
            book = AudiobookSummary(id = id, title = "Book $id", author = "An Author", runtime = "1:00:00"),
            fileName = file,
            positionMs = positionMs,
            updatedAt = 1_700_000_000_000L,
            chapters = chapters(100, 100, 100),
            listened = listened,
        )
        val totals = audiobookTotals(
            listOf(
                mark("a", "chapter_2.mp3", 100_000L, 500_000L),
                mark("b", "chapter_2.mp3", 100_000L, 120_000L),
                mark("part", "chapter_1.mp3", 0L, 60_000L),
            ),
        )
        assertEquals(2, totals.finished)
        assertEquals(680_000L, totals.listenedMs)
    }

    @Test
    fun theTotalsAreOverTheWholeRecordAndNotTheRowsThePageShows() {
        // The list stops at ten and says so; the line above it is the record's total,
        // which is the reason the capped line has to stay honest about the cut.
        val bookmarks = bookmarksOf(30).mapIndexed { index, mark ->
            mark.copy(fileName = "chapter_0.mp3", listened = if (index < 12) 60_000L else 0L)
        }
        val history = audiobookHistory(bookmarks)
        assertEquals("the list grew past its cap", 10, history.rows.size)
        assertTrue(history.capped)
        assertEquals(720_000L, audiobookTotals(bookmarks).listenedMs)
    }

    @Test
    fun aRowSaysWhenInDaysRatherThanOnACalendar() {
        val zone = ZoneId.of("Africa/Cairo")
        val now = ZonedDateTime.of(2026, 12, 27, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
        fun at(year: Int, month: Int, day: Int) =
            ZonedDateTime.of(year, month, day, 21, 30, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals("today", 0L, audiobookWhen(at(2026, 12, 27), now, zone).days)
        assertEquals("yesterday", 1L, audiobookWhen(at(2026, 12, 26), now, zone).days)
        assertEquals(2L, audiobookWhen(at(2026, 12, 25), now, zone).days)
        val older = audiobookWhen(at(2026, 12, 21), now, zone)
        assertEquals(6L, older.days)
        assertEquals(LocalDate.of(2026, 12, 21), older.date)
        // A bookmark stamped later than the clock - a phone whose time moved back, or a
        // backup restored from a device that was ahead - reads as today, not as minus
        // one day.
        assertEquals(0L, audiobookWhen(at(2026, 12, 28), now, zone).days)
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
        val strings = listOf(
            "audiobooks_view_grid",
            "audiobooks_view_list",
            "audiobooks_history",
            "audiobooks_history_chapter",
            "audiobooks_history_percent",
            "audiobooks_history_capped",
            "audiobooks_card_free",
            "audiobooks_history_today",
            "audiobooks_history_yesterday",
            "audiobooks_history_left",
            "audiobooks_history_left_less",
            "audiobooks_history_none_finished",
            "audiobooks_history_listened",
            "audiobooks_history_finished_mark",
            // The page's long duration, added beside the short one this patch stops
            // using for books: every locale carries both.
            "hours_minutes_long",
        )
        val plurals = listOf(
            "audiobooks_history_days_ago",
            "audiobooks_history_finished",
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
            for (key in strings) {
                assertTrue("${locale.name} is missing $key", key in names)
            }
            val pluralNames = mutableSetOf<String>()
            val pluralNodes = document.getElementsByTagName("plurals")
            for (index in 0 until pluralNodes.length) {
                pluralNodes.item(index).attributes.getNamedItem("name")?.nodeValue?.let(pluralNames::add)
            }
            for (key in plurals) {
                assertTrue("${locale.name} is missing the plural $key", key in pluralNames)
            }
        }
    }
}
