package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.CrashReporter
import khaled.hassan.tune13.data.crash.JankWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A jank sample turned into the report that leaves the phone: it says it is
 * jank, and the numbers it measured are the whole of its stack.
 */
class JankReportTest {

    private val sample = JankWatch.Jank(
        frames = 120,
        late = 60,
        latePercent = 50,
        medianMs = 16,
        p95Ms = 50,
        worstMs = 71,
        budgetMs = 16,
    )

    @Test
    fun `a jank report says it is jank and carries the line it measured`() {
        val payload = CrashReporter.jankReport(context = null, sample, trigger = "screen entry").toJson()

        assertEquals("jank", payload.getString("kind"))
        val stack = payload.getString("stack")
        assertTrue("the measured line is missing: $stack", stack.startsWith("jank: 60 of 120 frames"))
        assertTrue("the trigger is missing: $stack", stack.endsWith("(screen entry)"))
    }

    @Test
    fun `a jank report carries nothing personal and nothing made up`() {
        val payload = CrashReporter.jankReport(context = null, sample, trigger = "on screen").toJson()

        assertEquals("unknown", payload.getString("deviceClass"))
        assertEquals(-1, payload.getInt("freeMemoryMb"))
        // Not the breadcrumbs: that ring belongs to the reporter, which every
        // test in this JVM shares, so its contents depend on the run order. These
        // two are this report's own and cannot be anything but unknown.
        assertEquals(false, payload.getBoolean("foreground"))
        assertEquals(-1L, payload.getLong("sessionAgeMs"))
    }
}
