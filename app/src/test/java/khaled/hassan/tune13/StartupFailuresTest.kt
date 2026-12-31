package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.StartupFailures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The buffer a failed startup step waits in until the switch can answer.
 */
class StartupFailuresTest {

    @Test
    fun `what was added comes back in order and the buffer is left empty`() {
        StartupFailures.takeAll()
        StartupFailures.add("settings", "java.lang.IllegalStateException: one")
        StartupFailures.add("player", "java.lang.IllegalStateException: two")

        val all = StartupFailures.takeAll()

        assertEquals(2, all.size)
        assertTrue(all[0].startsWith("settings"))
        assertTrue(all[1].startsWith("player"))
        assertEquals("draining empties it", 0, StartupFailures.size())
    }

    @Test
    fun `the oldest is dropped once the buffer is full`() {
        StartupFailures.takeAll()
        repeat(StartupFailures.CAPACITY + 3) { StartupFailures.add("step $it", "stack $it") }

        val all = StartupFailures.takeAll()

        assertEquals(StartupFailures.CAPACITY, all.size)
        assertTrue("the newest is kept", all.last().startsWith("step ${StartupFailures.CAPACITY + 2}"))
        assertTrue("the oldest is gone", all.none { it.startsWith("step 0\n") })
    }
}
