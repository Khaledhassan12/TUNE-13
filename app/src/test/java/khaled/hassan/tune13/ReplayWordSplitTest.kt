package khaled.hassan.tune13

import khaled.hassan.tune13.ui.replay.year.splitWords
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A line is set a word at a time, so the words are what the layout direction
 * orders. An isolated run must survive that split whole, or the two halves come
 * back in the wrong order on an Arabic line.
 */
class ReplayWordSplitTest {

    @Test
    fun `an ordinary sentence splits on its spaces`() {
        assertEquals(listOf("your", "year", "in", "songs"), splitWords("your year in songs"))
    }

    @Test
    fun `an isolated run stays one word`() {
        val words = splitWords("على \u2068TUNE 13\u2069")
        assertEquals(2, words.size)
        assertEquals("على", words[0])
        assertEquals("\u2068TUNE 13\u2069", words[1])
    }

    @Test
    fun `the isolated run keeps its own order`() {
        // The pair the phone showed as "13 TUNE": laid right to left it is one
        // word now, so nothing can swap its halves.
        val words = splitWords("سنتك 2026 على \u2068TUNE 13\u2069")
        assertEquals("\u2068TUNE 13\u2069", words.last())
    }
}
