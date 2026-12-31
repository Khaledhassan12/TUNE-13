package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.CrashReporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The queue around a report rather than the report itself: what happens when the
 * intake refuses one, and what happens when there is no network at all.
 *
 * The bug these exist for: the walk used to stop at the first send that was not
 * accepted, so one report the intake would never take sat at the head of the
 * folder and every report behind it stayed on the phone for good.
 */
class CrashDeliveryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun queue(vararg names: String): File {
        val dir = folder.newFolder("crash-reports-${names.first()}")
        names.forEach { name ->
            File(dir, "$name.json").writeText(
                """{"stack":"java.lang.IllegalStateException: $name","screen":"unknown"}""",
            )
        }
        return dir
    }

    @Test
    fun `a report the intake refuses does not block the ones behind it`() {
        val dir = queue("1000", "2000", "3000")
        val rejected = File(folder.root, "rejected")
        val sent = mutableListOf<String>()

        val left = CrashReporter.sendQueue(dir, rejected, enabled = { true }) { json ->
            sent.add(json)
            if (sent.size == 1) CrashReporter.Send.DROP else CrashReporter.Send.ACCEPTED
        }

        assertFalse("nothing should still be waiting", left)
        assertEquals("every report was offered", 3, sent.size)
        assertEquals("the queue is empty", 0, dir.listFiles()?.size)
        assertEquals("the refused one is kept aside, not deleted", 1, rejected.listFiles()?.size)
    }

    @Test
    fun `no network stops the walk and keeps everything for the retry`() {
        val dir = queue("1000", "2000")
        val rejected = File(folder.root, "rejected")
        var offered = 0

        val left = CrashReporter.sendQueue(dir, rejected, enabled = { true }) {
            offered += 1
            CrashReporter.Send.RETRY
        }

        assertTrue("something is still waiting", left)
        assertEquals("the walk stops at the first report it cannot send", 1, offered)
        assertEquals("both reports are still on disk", 2, dir.listFiles()?.size)
    }

    @Test
    fun `the switch being off stops the walk before anything is offered`() {
        val dir = queue("1000")
        val rejected = File(folder.root, "rejected")
        var offered = 0

        val left = CrashReporter.sendQueue(dir, rejected, enabled = { false }) {
            offered += 1
            CrashReporter.Send.ACCEPTED
        }

        assertTrue(left)
        assertEquals(0, offered)
        assertEquals(1, dir.listFiles()?.size)
    }

    @Test
    fun `an answer is sorted into accepted, retry or refused`() {
        assertEquals(CrashReporter.Send.ACCEPTED, CrashReporter.outcomeFor(200))
        assertEquals(CrashReporter.Send.ACCEPTED, CrashReporter.outcomeFor(204))
        assertEquals(CrashReporter.Send.RETRY, CrashReporter.outcomeFor(429))
        assertEquals(CrashReporter.Send.RETRY, CrashReporter.outcomeFor(500))
        assertEquals(CrashReporter.Send.RETRY, CrashReporter.outcomeFor(503))
        assertEquals(CrashReporter.Send.DROP, CrashReporter.outcomeFor(400))
        assertEquals(CrashReporter.Send.DROP, CrashReporter.outcomeFor(401))
        assertEquals(CrashReporter.Send.DROP, CrashReporter.outcomeFor(413))
        assertEquals(CrashReporter.Send.DROP, CrashReporter.outcomeFor(404))
    }
}
