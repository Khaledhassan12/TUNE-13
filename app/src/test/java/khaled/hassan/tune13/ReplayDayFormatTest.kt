package khaled.hassan.tune13

import java.util.Locale
import khaled.hassan.tune13.ui.replay.formatDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The date on the "your biggest day" slide, in Arabic.
 *
 * He sent a screenshot of it reading "١٩-2026-12": the stored date handed to the
 * screen raw because the parser refused it, then reordered by the bidi algorithm
 * and reshaped by the Arabic font. A day and a month name is what that line is
 * meant to be, in whatever language the app is set to.
 */
class ReplayDayFormatTest {

    private val arabic = Locale.forLanguageTag("ar-EG")
    private val english = Locale.ENGLISH

    @Test
    fun `a plain stored date becomes a day and a month name`() {
        assertEquals("19 December", formatDay("2026-12-19", english))
        assertTrue(formatDay("2026-12-19", arabic).contains("ديسمبر"))
    }

    @Test
    fun `a stored date with a time after it still parses`() {
        assertEquals("19 December", formatDay("2026-12-19T00:00:00", english))
        assertEquals("19 December", formatDay("2026-12-19 00:00:00", english))
    }

    @Test
    fun `the Arabic day never comes back as a bare ISO date`() {
        val formatted = formatDay("2026-12-19", arabic)
        assertFalse("still raw: $formatted", formatted.contains("2026-12-19"))
        assertFalse("still raw: $formatted", formatted.startsWith("19-"))
    }

    @Test
    fun `something that is not a date is returned untouched`() {
        assertEquals("not a date", formatDay("not a date", arabic))
        assertEquals("", formatDay("", arabic))
    }

    @Test
    fun `every shape a stored summary might carry reads as a date`() {
        val shapes = listOf(
            "2026-12-19",
            "2026-12-19T00:00:00",
            "2026-12-19 00:00:00",
            "2026-12-19T00:00:00.000Z",
            "19/12/2026",
            "19-12-2026",
            "2026/12/19",
        )
        shapes.forEach { shape ->
            assertEquals("shape $shape", "19 December", formatDay(shape, english))
        }
    }

    @Test
    fun `a value nobody recognises still reads in one direction`() {
        val odd = "19 – 12 – 2026"
        val shown = formatDay(odd, arabic)
        assertTrue("not isolated: $shown", shown.startsWith("\u2066"))
        assertTrue("not isolated: $shown", shown.endsWith("\u2069"))
        assertTrue("the value was lost: $shown", shown.contains("2026"))
    }
}
