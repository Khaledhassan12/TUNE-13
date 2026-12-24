package khaled.hassan.tune13.audiobooks

import khaled.hassan.tune13.data.audiobooks.AudiobookChapter
import khaled.hassan.tune13.data.audiobooks.audiobookPlace
import khaled.hassan.tune13.ui.screens.popularHeaderIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Where a bookmark sits in its book, and the words the page says it with.
 *
 * The place is the one thing on the listening history that can be quietly
 * wrong: a fraction worked out from the wrong chapter list tells the listener
 * they are a third through a book they have barely started, and nothing about
 * the screen looks broken while it does.
 */
class AudiobooksViewTest {

    private fun chapters(vararg lengths: Int?, files: List<String>? = null) =
        (files ?: (0 until lengths.size).map { "chapter_$it.mp3" })
            .mapIndexed { index, file -> AudiobookChapter(fileName = file, title = "Chapter ${index + 1}", durationSec = lengths[index]) }

    @Test
    fun theFirstChapterStartsAtTheBeginning() {
        val place = audiobookPlace("chapter_0.mp3", 0L, chapters(100, 100, 100))!!
        assertEquals(0, place.chapterIndex)
        assertEquals(3, place.chapterCount)
        assertEquals(0, place.percent)
    }

    @Test
    fun halfWayThroughTheSecondChapterIsJustOverAThird() {
        // 50 s into chapter 2 of 4 x 100 s: 150 s of 400 s.
        val place = audiobookPlace("chapter_1.mp3", 50_000L, chapters(100, 100, 100, 100))!!
        assertEquals(1, place.chapterIndex)
        assertEquals(4, place.chapterCount)
        assertEquals(37, place.percent)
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
    }

    @Test
    fun aFileThatIsNotOneOfTheChaptersHasNoPlace() {
        // A bookmark from another book, or one written before the book was
        // re-read: better no place than a wrong one.
        assertNull(audiobookPlace("chapter_9.mp3", 0L, chapters(100, 100)))
        assertNull(audiobookPlace("chapter_0.mp3", 0L, emptyList()))
    }

    @Test
    fun theCardAtTheHeadOfThePagePointsAtTheCatalogueHeader() {
        // The card and the search box stand above the catalogue's header, and
        // "Continue listening" adds a third when there is a book to continue.
        // The chevron scrolls to this index: an item slipped in above the header
        // without being counted here lands the tap short of the section it names.
        assertEquals(2, popularHeaderIndex(hasContinue = false))
        assertEquals(3, popularHeaderIndex(hasContinue = true))
    }

    @Test
    fun everyLanguageHasTheViewAndHistoryStrings() {
        val keys = listOf(
            "audiobooks_view_grid",
            "audiobooks_view_list",
            "audiobooks_history",
            "audiobooks_history_chapter",
            "audiobooks_history_percent",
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
