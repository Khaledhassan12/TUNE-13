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

    @Test
    fun `an authorization header and its token never survive`() {
        val dirty = "java.io.IOException: 401 from the api\n" +
            "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U\n" +
            "\tat khaled.hassan.tune13.data.Http.get(Http.kt:88)"
        val clean = CrashScrubber.scrub(dirty)
        assertFalse("token leaked: $clean", clean.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue("the reason was lost: $clean", clean.contains("401"))
        assertTrue("the frame was lost: $clean", clean.contains("Http.kt:88"))
    }

    @Test
    fun `a token with only its scheme in front of it never survives`() {
        val clean = CrashScrubber.scrub("java.io.IOException: sent with Bearer abcdef1234567890 to the api")
        assertFalse("token leaked: $clean", clean.contains("abcdef1234567890"))
        assertTrue("the reason was lost: $clean", clean.contains("java.io.IOException"))
    }

    @Test
    fun `cookies never survive`() {
        val dirty = "java.lang.IllegalStateException: rejected\nCookie: SID=abc123def456; HSID=ghi789jkl012"
        val clean = CrashScrubber.scrub(dirty)
        assertFalse("cookie leaked: $clean", clean.contains("abc123def456"))
        assertFalse("cookie leaked: $clean", clean.contains("ghi789jkl012"))
        assertTrue("the reason was lost: $clean", clean.contains("rejected"))
    }

    @Test
    fun `a token in a query parameter loses its value and keeps its name`() {
        val dirty = "java.io.IOException: GET https://api.example.com/v1/items?access_token=ya29.a0AfH6SMBx&page=2"
        val clean = CrashScrubber.scrub(dirty)
        assertFalse("token leaked: $clean", clean.contains("ya29.a0AfH6SMBx"))
        assertTrue("the parameter was lost: $clean", clean.contains("access_token=[redacted]"))
        assertTrue("the rest of the query was lost: $clean", clean.contains("page=2"))
    }

    @Test
    fun `api keys of a known shape never survive`() {
        val dirty = "java.lang.IllegalStateException: rejected for AKIAIOSFODNN7EXAMPLE and " +
            "AIzaSyD-1234567890abcdefghijklmnopqrstu and ghp_1234567890abcdefghijklmnopqrstuvwxyz"
        val clean = CrashScrubber.scrub(dirty)
        assertFalse("aws key leaked: $clean", clean.contains("AKIAIOSFODNN7EXAMPLE"))
        assertFalse("google key leaked: $clean", clean.contains("AIzaSyD-1234567890abcdefghijklmnopqrstu"))
        assertFalse("github token leaked: $clean", clean.contains("ghp_1234567890abcdefghijklmnopqrstuvwxyz"))
        assertTrue("the reason was lost: $clean", clean.contains("rejected"))
    }

    @Test
    fun `credentials carried in a url never survive`() {
        val clean = CrashScrubber.scrub("java.io.IOException: refused https://khaled:hunter2@localhost:8080/feed")
        assertFalse("password leaked: $clean", clean.contains("hunter2"))
    }
}
