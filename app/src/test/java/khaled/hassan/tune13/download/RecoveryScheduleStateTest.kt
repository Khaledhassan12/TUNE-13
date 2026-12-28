package khaled.hassan.tune13.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One recovery request per queue, not one per track.
 *
 * `scheduleRecovery` enqueues a unique request with the REPLACE policy, so
 * calling it for every track of an album cancelled and rebuilt the same work 300
 * times — throwing away the request that exists to recover the queue and
 * resetting its backoff. The first track into an empty queue schedules it; the
 * rest leave it alone; a failed schedule is retried by the next track; and a
 * drained queue starts the next batch from nothing.
 */
class RecoveryScheduleStateTest {

    @Test
    fun `the first track of a queue schedules the work`() {
        val state = RecoveryScheduleState()

        assertTrue(state.needsSchedule())
    }

    @Test
    fun `the rest of the queue does not schedule it again`() {
        val state = RecoveryScheduleState()
        state.markScheduled(ok = true)

        assertFalse("a second track must not cancel and rebuild the same work", state.needsSchedule())
    }

    @Test
    fun `a schedule that failed is retried by the next track`() {
        val state = RecoveryScheduleState()
        state.markScheduled(ok = false)

        assertTrue("WorkManager refusing once must not leave the queue unrecoverable", state.needsSchedule())
    }

    @Test
    fun `a drained queue starts the next batch from nothing`() {
        val state = RecoveryScheduleState()
        state.markScheduled(ok = true)

        state.markDrained()

        assertTrue(state.needsSchedule())
    }
}
