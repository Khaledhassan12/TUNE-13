package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.ExitReports
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reading of Android's own exit record, without a phone: which reasons are
 * a fault worth a report, which are the app or the listener leaving on purpose,
 * and how much of an ANR trace survives.
 */
class ExitReportsTest {

    @Test
    fun `an anr is its own kind and the three kills are stops`() {
        assertEquals("anr", ExitReports.kindFor(6))
        assertEquals("stop", ExitReports.kindFor(5))
        assertEquals("stop", ExitReports.kindFor(3))
        assertEquals("stop", ExitReports.kindFor(2))
    }

    @Test
    fun `a crash our own handler wrote is not reported a second time`() {
        assertNull(ExitReports.kindFor(4))
        assertNull(ExitReports.kindFor(7))
        assertNull(ExitReports.kindFor(9))
        assertNull(ExitReports.kindFor(99))
    }

    @Test
    fun `an eviction says what the killed process was holding`() {
        val line = ExitReports.firstLine(reason = 3, pssKb = 236_544L, rssKb = 254_000L, importance = 170)

        assertTrue(line, line.startsWith("app stopped: killed for memory"))
        assertTrue(line, line.contains("pss 231MB"))
        assertTrue(line, line.contains("rss 248MB"))
        assertTrue(line, line.contains("importance 170 (foreground service)"))
    }

    @Test
    fun `a figure the platform did not give is left out, not printed as minus one`() {
        val line = ExitReports.firstLine(reason = 3, pssKb = -1L, rssKb = 0L, importance = -1)

        assertEquals("app stopped: killed for memory", line)
    }

    @Test
    fun `a process holding nothing reads as unknown rather than as zero`() {
        assertEquals(-1, ExitReports.megabytes(0L))
        assertEquals(-1, ExitReports.megabytes(-5L))
        assertEquals(231, ExitReports.megabytes(236_544L))
    }

    @Test
    fun `an importance Android has not defined is still printed with its number`() {
        assertEquals("unknown", ExitReports.importanceName(4_242))
        assertEquals("foreground", ExitReports.importanceName(100))
        assertEquals("cached", ExitReports.importanceName(300))
    }

    @Test
    fun `a trace keeps its head and our own frames and drops the rest`() {
        val head = (1..ExitReports.HEAD_LINES).map { "head line $it" }
        val foreign = (1..50).map { "unrelated frame $it" }
        val ours = listOf("  at khaled.hassan.tune13.ui.MainViewModel.load(MainViewModel.kt:4412)")
        val trace = (head + foreign + ours).joinToString("\n")

        val kept = ExitReports.trimTrace(trace)

        assertTrue(kept.contains("head line 1"))
        assertTrue(kept.contains("khaled.hassan.tune13.ui.MainViewModel.load"))
        assertFalse("a foreign frame past the head should be gone", kept.contains("unrelated frame 1"))
    }

    @Test
    fun `a trace past the cap is cut and an empty one stays empty`() {
        val huge = (1..ExitReports.HEAD_LINES).joinToString("\n") { "x".repeat(1000) }
        assertTrue(ExitReports.trimTrace(huge).length <= ExitReports.MAX_CHARS)
        assertEquals("", ExitReports.trimTrace(""))
    }
}
