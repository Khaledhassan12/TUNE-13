package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.Breadcrumbs
import khaled.hassan.tune13.data.crash.CrashFields
import khaled.hassan.tune13.data.crash.CrashReport
import khaled.hassan.tune13.data.crash.CrashScrubber
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a crash report may and may not carry.
 *
 * The promise is that a report is detailed enough to find a cause and carries
 * nothing personal. These tests are that promise in code: a stack with an
 * address and a file path in it goes in, and neither comes out.
 */
class CrashReportTest {

    private fun report(stack: String = "java.lang.IllegalStateException: boom\n\tat khaled.hassan.tune13.Playback.start(Playback.kt:42)") =
        CrashReport(
            stack = stack,
            breadcrumbs = listOf("opened settings", "started playback"),
            screen = "settings",
            appVersion = "1.19.1",
            versionCode = 87,
            device = "Xiaomi M2007J22G",
            osVersion = "Android 13 (API 33)",
            locale = "ar-EG",
            occurredAt = "2026-12-29T12:00:00Z",
        )

    @Test
    fun `a report carries exactly the allowed fields and nothing else`() {
        val json = report().toJson()
        val keys = json.keys().asSequence().toSet()
        assertEquals(CrashFields.all.toSet(), keys)
    }

    @Test
    fun `an address and a file path never survive in the stack`() {
        val dirty = "java.io.IOException: cannot read /storage/emulated/0/Music/private-track.mp3 " +
            "for khaled@example.com at file:///sdcard/secret.flac"
        val clean = CrashScrubber.scrub(dirty)
        assertFalse("address leaked: $clean", clean.contains("khaled@example.com"))
        assertFalse("path leaked: $clean", clean.contains("private-track.mp3"))
        assertFalse("path leaked: $clean", clean.contains("secret.flac"))
        assertTrue("the reason was lost: $clean", clean.contains("java.io.IOException"))
    }

    @Test
    fun `the stack is scrubbed on the way into the payload`() {
        val json = report("java.lang.RuntimeException: failed on khaled@example.com\n\tat /data/user/0/x.mp3")
            .toJson()
        val stack = json.getString(CrashFields.STACK)
        assertFalse(stack.contains("khaled@example.com"))
        assertFalse(stack.contains("x.mp3"))
    }

    @Test
    fun `breadcrumbs keep the last twenty and no more`() {
        val ring = Breadcrumbs(capacity = 20)
        repeat(30) { ring.add("action $it") }
        val kept = ring.snapshot()
        assertEquals(20, kept.size)
        assertEquals("action 10", kept.first())
        assertEquals("action 29", kept.last())
    }

    @Test
    fun `a stored report can be read back for sending`() {
        val original = report()
        val restored = CrashReport.fromJson(original.toJson().toString())
        assertEquals(original, restored)
    }

    @Test
    fun `a stored report with junk in it does not parse`() {
        assertEquals(null, CrashReport.fromJson(JSONObject().toString()))
        assertEquals(null, CrashReport.fromJson("not json"))
    }
}
