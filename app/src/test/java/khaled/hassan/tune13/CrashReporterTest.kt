package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.CrashSwitch
import khaled.hassan.tune13.data.crash.PendingReports
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The two things around a report rather than inside it: whether one may be
 * written or sent at all, and how many may wait on disk.
 *
 * The first two tests are the ones the bug they exist for asked for. The
 * reporter used to read the switch once, at install, and install runs before
 * the saved settings have been loaded - so the value it read was the default,
 * and turning reports off changed nothing until the next process.
 */
class CrashReporterTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `the switch follows the setting instead of a copy taken once`() {
        var on = true
        val switch = CrashSwitch { on }
        assertTrue(switch.on())
        on = false
        assertFalse("a copy taken at install would still say on", switch.on())
        on = true
        assertTrue("the switch stopped following the setting", switch.on())
    }

    @Test
    fun `a switch that cannot be read counts as off`() {
        val switch = CrashSwitch { error("the settings are not loaded yet") }
        assertFalse(switch.on())
    }

    @Test
    fun `the folder keeps only the newest reports`() {
        val dir = folder.newFolder("crash-reports")
        val first = 1000
        repeat(PendingReports.MAX_COUNT + 5) { index ->
            File(dir, "${first + index}.json").writeText("{}")
        }
        PendingReports.prune(dir)
        val kept = dir.listFiles().orEmpty().map { it.name }.sorted()
        assertEquals(PendingReports.MAX_COUNT, kept.size)
        assertFalse("the oldest report was kept", kept.contains("$first.json"))
        assertTrue(
            "the newest report was dropped",
            kept.contains("${first + PendingReports.MAX_COUNT + 4}.json"),
        )
    }

    @Test
    fun `a folder over its size budget drops the oldest until it fits`() {
        val dir = folder.newFolder("too-big")
        val chunk = ByteArray(256 * 1024) { 'x'.code.toByte() }
        repeat(12) { index -> File(dir, "${2000 + index}.json").writeBytes(chunk) }
        PendingReports.prune(dir)
        val left = dir.listFiles().orEmpty()
        val total = left.sumOf { it.length() }
        assertTrue("the folder is still over budget: $total", total <= PendingReports.MAX_BYTES)
        assertTrue("the newest report was dropped", left.any { it.name == "2011.json" })
    }

    @Test
    fun `a folder already inside its budget is left alone`() {
        val dir = folder.newFolder("small")
        File(dir, "3000.json").writeText("{}")
        PendingReports.prune(dir)
        assertEquals(1, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `a folder that does not exist is not an error`() {
        PendingReports.prune(File(folder.root, "missing"))
    }

    @Test
    fun `turning the switch off throws away what is waiting`() {
        val dir = folder.newFolder("crash-reports")
        File(dir, "4000.json").writeText("{}")
        File(dir, "4001.json").writeText("{}")
        PendingReports.discard(dir)
        assertFalse("the folder survived the switch", dir.exists())
    }

    @Test
    fun `a report built with no context says unknown instead of a wrong number`() {
        val payload = khaled.hassan.tune13.data.crash.CrashReporter
            .report(context = null, stack = "java.lang.IllegalStateException: boom")
            .toJson()

        // The handler runs on the dying thread: it has no context to ask, and a
        // field it cannot fill has to read as unknown, never as a zero that
        // would be taken for a measurement.
        assertEquals("crash", payload.getString("kind"))
        assertEquals("unknown", payload.getString("deviceClass"))
        assertEquals(-1, payload.getInt("memoryClassMb"))
        assertEquals(-1, payload.getInt("freeMemoryMb"))
        assertEquals(false, payload.getBoolean("foreground"))
        assertEquals(-1L, payload.getLong("sessionAgeMs"))
    }
}
