package khaled.hassan.tune13.audiobooks

import khaled.hassan.tune13.data.audiobooks.AudiobookBookmark
import khaled.hassan.tune13.data.audiobooks.AudiobookProgress
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import khaled.hassan.tune13.data.audiobooks.LibriVox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The catalogue half of the audiobooks feature, on plain strings: the archive's answers are the
 * only thing between a search box and a queue, and every one of these was written against a real
 * response shape.
 */
class LibriVoxTest {

    @Test
    fun `search parses books and says whether another page exists`() {
        val body = """
            {"response":{"numFound":61,"docs":[
              {"identifier":"pride_prejudice_1005_librivox","title":"Pride and Prejudice (LibriVox recording)","creator":"Jane Austen","runtime":"11:41:22"},
              {"identifier":"bad id","title":"Rejected identifier","creator":"Nobody"},
              {"identifier":"no_title","creator":"Nobody"}
            ]}}
        """.trimIndent()
        val page = LibriVox.parseSearch(body, page = 1)

        assertEquals(1, page.books.size)
        val book = page.books.first()
        assertEquals("pride_prejudice_1005_librivox", book.id)
        // The catalogue suffixes its titles with the project; the page already says it.
        assertEquals("Pride and Prejudice", book.title)
        assertEquals("Jane Austen", book.author)
        assertEquals("11:41:22", book.runtime)
        assertTrue(page.hasMore)
        assertFalse(LibriVox.parseSearch(body, page = 3).hasMore)
    }

    @Test
    fun `the next page comes from the archive's own offset, not from the rows that survived`() {
        // One document on this page has no usable identifier, so it is dropped here. The
        // archive's list still moved a whole page on: deriving the page from books.size
        // asked for this same page again, and the button then loaded nothing, forever.
        val body = """
            {"response":{"numFound":120,"start":30,"docs":[
              {"identifier":"pride_prejudice_1005_librivox","title":"Pride and Prejudice"},
              {"identifier":"bad id","title":"Rejected identifier"}
            ]}}
        """.trimIndent()
        val page = LibriVox.parseSearch(body, page = 2)

        assertEquals(1, page.books.size)
        assertTrue(page.hasMore)
        assertEquals(3, page.nextPage)
    }

    @Test
    fun `search of an unreadable answer is empty rather than fatal`() {
        assertTrue(LibriVox.parseSearch("{}", 1).books.isEmpty())
        assertFalse(LibriVox.parseSearch("{}", 1).hasMore)
    }

    @Test
    fun `book prefers the original encode and orders chapters by track number`() {
        val body = """
            {"metadata":{"title":"Pride and Prejudice","creator":"Jane Austen","description":"<p>Chapter one</p><p>Chapter two</p>","runtime":"11:41:22","language":"English"},
             "files":[
              {"name":"pride_02.mp3","title":"Chapter 2","track":"2/37","length":"18:52","format":"VBR MP3"},
              {"name":"pride_01_64kb.mp3","title":"Chapter 1","track":"1/37","length":"1133.07","format":"64Kbps MP3"},
              {"name":"pride_01.mp3","title":"Chapter 1","track":"1/37","length":"1133.07","format":"VBR MP3"},
              {"name":"pride_02_64kb.mp3","title":"Chapter 2","track":"2/37","length":"18:52","format":"64Kbps MP3"},
              {"name":"__ia_thumb.jpg","format":"JPEG"},
              {"name":"pride_01.flac","title":"Chapter 1","format":"Flac"}
             ]}
        """.trimIndent()
        val book = LibriVox.parseBook("pride_prejudice_1005_librivox", body)!!

        assertEquals("Pride and Prejudice", book.title)
        assertEquals("Jane Austen", book.author)
        assertEquals("Chapter one\nChapter two", book.description)
        // The VBR encode is chosen, so the 64 kbps copy is not in the chapter list at all.
        assertEquals(listOf("pride_01.mp3", "pride_02.mp3"), book.chapters.map { it.fileName })
        assertEquals("Chapter 1", book.chapters.first().title)
        assertEquals(1133, book.chapters.first().durationSec)
        assertEquals(1132, book.chapters[1].durationSec)
    }

    @Test
    fun `a book with no audio is not a book`() {
        val body = """{"metadata":{"title":"Nothing"},"files":[{"name":"cover.jpg","format":"JPEG"}]}"""
        assertNull(LibriVox.parseBook("nothing_here", body))
        assertNull(LibriVox.parseBook("nothing_here", "{}"))
    }

    @Test
    fun `durations arrive as seconds, minutes or hours`() {
        assertEquals(1133, LibriVox.parseLength("1133.07"))
        assertEquals(1132, LibriVox.parseLength("18:52"))
        assertEquals(3723, LibriVox.parseLength("1:02:03"))
        assertNull(LibriVox.parseLength(""))
        assertNull(LibriVox.parseLength("nonsense"))
        assertNull(LibriVox.parseLength("1:2:3:4"))
    }

    @Test
    fun `track numbers survive the slash total form`() {
        assertEquals(2, LibriVox.trackNumber("2/37"))
        assertEquals(2, LibriVox.trackNumber("2"))
        assertNull(LibriVox.trackNumber(""))
        assertNull(LibriVox.trackNumber("two"))
    }

    @Test
    fun `the query is reduced to letters and digits`() {
        val query = LibriVox.searchQuery("  Pride & Prejudice: \"Austen\" / 1813  ")
        assertTrue(query.startsWith("collection:librivoxaudio AND mediatype:audio"))
        assertTrue(query.contains("title:(pride AND prejudice AND austen AND 1813)"))
        assertFalse(query.contains("\""))
        assertFalse(query.contains("/"))

        // Twenty words are cut to eight, so the archive is never handed an essay.
        val many = LibriVox.searchQuery((1..20).joinToString(" ") { "w$it" })
        assertTrue(many.contains("w8"))
        assertFalse(many.contains("w9"))
    }

    @Test
    fun `an empty query is the whole collection`() {
        assertEquals("collection:librivoxaudio AND mediatype:audio", LibriVox.searchQuery("   "))
    }

    @Test
    fun `chapter ids are checked before they become paths`() {
        assertEquals("book_1/chapter.mp3", LibriVox.trackIdOf("book_1", "chapter.mp3"))
        assertNull(LibriVox.splitTrackId("..%2Fetc/passwd.mp3".replace("%2F", "/")))
        assertNull(LibriVox.splitTrackId("../chapter.mp3"))
        assertNull(LibriVox.splitTrackId("/chapter.mp3"))
        assertNull(LibriVox.splitTrackId("book_1/"))
        assertNull(LibriVox.splitTrackId("book_1/chapter.flac"))
        assertNull(LibriVox.splitTrackId("book_1//chapter.mp3"))
        assertEquals("book_1" to "chapter.mp3", LibriVox.splitTrackId("book_1/chapter.mp3"))
    }

    @Test
    fun `the stream url is built from the id, without the network`() {
        assertEquals(
            "https://archive.org/download/book_1/chapter.mp3",
            LibriVox.streamUrl("book_1/chapter.mp3"),
        )
        assertNull(LibriVox.streamUrl("book_1/chapter.flac"))
    }

    @Test
    fun `the bitrate claimed is the one the file has`() {
        assertEquals(64, LibriVox.kbpsOf("chapter_64kb.mp3"))
        assertEquals(128, LibriVox.kbpsOf("chapter.mp3"))
    }

    @Test
    fun `bookmarks survive a round trip`() {
        val marks = listOf(
            AudiobookBookmark(AudiobookSummary("book_1", "Pride and Prejudice", "Jane Austen", "11:41:22"), "chapter_3.mp3", 90_000L, 1_700_000_000_000L),
            AudiobookBookmark(AudiobookSummary("book_2", "Emma", "Jane Austen", ""), "chapter_1.mp3", 0L, 1_700_000_100_000L),
        )
        assertEquals(marks, AudiobookProgress.decode(AudiobookProgress.encode(marks)))
    }

    @Test
    fun `a corrupt bookmark file is empty rather than fatal`() {
        assertTrue(AudiobookProgress.decode("not json").isEmpty())
        assertTrue(AudiobookProgress.decode("[]").isEmpty())
        assertTrue(AudiobookProgress.decode("""[{"file":"chapter.mp3"}]""").isEmpty())
    }

    @Test
    fun `without the original encode the smaller copy is used`() {
        val body = """
            {"metadata":{"title":"Emma","creator":"Jane Austen"},
             "files":[
              {"name":"emma_01_64kb.mp3","title":"Chapter 1","track":"1/2","length":"18:52","format":"64Kbps MP3"},
              {"name":"emma_02_64kb.mp3","title":"Chapter 2","track":"2/2","length":"865.41","format":"64Kbps MP3"},
              {"name":"cover.png","format":"PNG"}
             ]}
        """.trimIndent()
        val book = LibriVox.parseBook("emma_librivox", body)!!
        assertTrue(book.chapters.all { it.fileName.endsWith("_64kb.mp3") })
        assertEquals(listOf(1132, 865), book.chapters.map { it.durationSec })
    }

    @Test
    fun `a chapter file with spaces in its name is escaped into the url`() {
        assertEquals(
            "https://archive.org/download/book/disc%201/a%20b.mp3",
            LibriVox.streamUrlOf("book", "disc 1/a b.mp3"),
        )
    }

    @Test
    fun `a list of creators and an html description are read as text`() {
        val body = """
            {"metadata":{"title":"Short Stories","creator":["A","B"],
              "description":"<em>Pride</em> &amp; Prejudice.<br />(Summary from Wikipedia)"},
             "files":[{"name":"s_01.mp3","title":"One","track":"1/1","length":"60","format":"VBR MP3"}]}
        """.trimIndent()
        val book = LibriVox.parseBook("short_stories", body)!!
        assertEquals("A, B", book.author)
        assertEquals("Pride & Prejudice.\n(Summary from Wikipedia)", book.description)
    }

    @Test
    fun `an id from another source is not a chapter`() {
        assertNull(LibriVox.chapterOf("addon:jiosaavn:abc"))
        assertNull(LibriVox.chapterOf(""))
        assertEquals("book" to "one.mp3", LibriVox.chapterOf("book/one.mp3"))
    }
}
