package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.FrameStages
import khaled.hassan.tune13.data.crash.JankWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The jank rule without a phone: what counts as a bad run of frames, that one
 * bad run is one report, and that a good run in between makes the next bad one
 * news again.
 */
class JankWatchTest {

    private val budget = JankWatch.DEFAULT_BUDGET_NANOS
    private val good = budget
    private val late = budget * 3

    @Test
    fun `a window that is not full yet says nothing`() {
        val watch = JankWatch()
        repeat(JankWatch.WINDOW_FRAMES - 1) { assertNull(watch.add(late)) }
    }

    @Test
    fun `a window of good frames says nothing`() {
        val watch = JankWatch()
        repeat(JankWatch.WINDOW_FRAMES * 2) { assertNull(watch.add(good)) }
    }

    @Test
    fun `a bad window is reported once, and a good one lets the next be news`() {
        val watch = JankWatch()
        var reports = 0
        repeat(JankWatch.WINDOW_FRAMES * 3) {
            if (watch.add(late) != null) reports += 1
        }
        assertEquals("a run of bad frames is one report, not one per window", 1, reports)

        repeat(JankWatch.WINDOW_FRAMES) { watch.add(good) }
        val again = (1..JankWatch.WINDOW_FRAMES).mapNotNull { watch.add(late) }
        assertEquals("after a good window the next bad one is news again", 1, again.size)
    }

    @Test
    fun `the report carries the frame numbers it measured`() {
        val watch = JankWatch()
        var jank: JankWatch.Jank? = null
        repeat(JankWatch.WINDOW_FRAMES) {
            val result = watch.add(if (it % 2 == 0) late else good)
            if (result != null) jank = result
        }
        val reported = jank
        assertNotNull("half a window of late frames is a bad window", reported)
        assertEquals(JankWatch.WINDOW_FRAMES, reported!!.frames)
        assertEquals(60, reported.late)
        assertEquals(50, reported.latePercent)
        assertTrue("the worst frame is the late one", reported.worstMs >= budget * 3 / 1_000_000)
        assertTrue(reported.line().startsWith("jank: 60 of 120 frames"))
    }

    @Test
    fun `a bad window says where its middle frame went`() {
        val watch = JankWatch()
        var jank: JankWatch.Jank? = null
        val stages = FrameStages(
            layoutNanos = 2_000_000,
            drawNanos = 9_000_000,
            syncNanos = 1_000_000,
            commandNanos = 1_000_000,
            gpuNanos = 11_000_000,
        )
        repeat(JankWatch.WINDOW_FRAMES) {
            val result = watch.add(if (it % 2 == 0) late else good, stages)
            if (result != null) jank = result
        }

        val reported = jank
        assertNotNull("half a window of late frames is a bad window", reported)
        val measured = reported!!.stages
        assertNotNull("the breakdown was dropped", measured)
        assertEquals(9L, measured!!.drawNanos / 1_000_000)
        assertEquals(11L, measured.gpuNanos / 1_000_000)
    }

    @Test
    fun `a window whose frames carried no breakdown claims none`() {
        val watch = JankWatch()
        var jank: JankWatch.Jank? = null
        repeat(JankWatch.WINDOW_FRAMES) {
            val result = watch.add(if (it % 2 == 0) late else good)
            if (result != null) jank = result
        }

        assertNotNull("half a window of late frames is a bad window", jank)
        assertNull("an unmeasured window invented a breakdown", jank!!.stages)
    }
}
