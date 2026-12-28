package khaled.hassan.tune13.download

import android.content.SharedPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * A download record that will not parse must read as *unknown*, never as
 * *empty*.
 *
 * An empty record is an instruction: the startup sweep deletes every offline
 * package no record names. So a corrupt or foreign value in the preference
 * file, read as "nothing is downloaded", deletes the whole offline library a
 * day later — and the next write makes it permanent. The value is kept beside
 * the app and the sweep stays off instead.
 */
class DownloadRecordReadTest {

    @get:Rule
    val temp = TemporaryFolder()

    @After
    fun leaveAReadableRecordBehind() {
        Downloads.initForTesting(FakePrefs().apply { edit().putString(Downloads.KEY_SAVED, "{}").apply() })
    }

    private fun prefsWithSaved(raw: String?): SharedPreferences =
        FakePrefs().apply {
            if (raw != null) edit().putString(Downloads.KEY_SAVED, raw).apply()
        }

    @Test
    fun `no record at all is empty and readable`() {
        val (saved, unreadable) = Downloads.readSavedRecord(null)

        assertTrue(saved.isEmpty())
        assertFalse("a fresh install has no record and nothing to protect", unreadable)
    }

    @Test
    fun `a record that reads back is not flagged`() {
        val (saved, unreadable) = Downloads.readSavedRecord("""{"abc":"file:///music/a.m4a"}""")

        assertEquals(mapOf("abc" to "file:///music/a.m4a"), saved)
        assertFalse(unreadable)
    }

    @Test
    fun `a record that is not JSON is unreadable rather than empty`() {
        val (saved, unreadable) = Downloads.readSavedRecord("{\"abc\":\"file:///music/a.m4a\"")

        assertTrue(saved.isEmpty())
        assertTrue("truncated JSON must not read as an empty record", unreadable)
    }

    @Test
    fun `a record whose values are not strings is unreadable rather than empty`() {
        val (saved, unreadable) = Downloads.readSavedRecord("""{"abc":12}""")

        assertTrue(saved.isEmpty())
        assertTrue(unreadable)
    }

    @Test
    fun `an unreadable record turns the sweep off`() {
        Downloads.initForTesting(prefsWithSaved("not json at all"))

        assertTrue(Downloads.saved.value.isEmpty())
        assertTrue(Downloads.savedRecordUnreadable)
        assertFalse(
            "an unreadable record says nothing about the files on disk; sweeping would delete them",
            Downloads.reclaimAllowed,
        )
    }

    @Test
    fun `a readable record leaves the sweep on`() {
        Downloads.initForTesting(prefsWithSaved("""{"abc":"file:///music/a.m4a"}"""))

        assertEquals(setOf("abc"), Downloads.saved.value.keys)
        assertTrue(Downloads.reclaimAllowed)
    }

    /**
     * The marker is the only way out of "the sweep is off forever", and the way
     * out must not throw the bytes away with it: they are the only copy of what
     * the record said, and the sweep keys on the file's presence, not on it.
     */
    @Test
    fun `setting the unreadable record aside frees the sweep and keeps the copy`() {
        val dir = temp.root
        val raw = "{\"abc\":\"file:///music/a.m4a\""
        assertTrue(Downloads.preserveUnreadableRecord(dir, raw))

        assertTrue("the marker has to go, or the sweep never runs again", Downloads.setAsideUnreadableRecord(dir))

        assertFalse(File(dir, Downloads.UNREADABLE_RECORD_FILE).exists())
        assertEquals(raw, File(dir, "download-record-unreadable.json.kept").readText())
        assertTrue("nothing left in the way, so this is a no-op", Downloads.setAsideUnreadableRecord(dir))
    }

    @Test
    fun `the unreadable record is kept once and never overwritten`() {
        val raw = "{\"abc\":\"file:///music/a.m4a\""
        val dir = temp.root

        assertTrue(Downloads.preserveUnreadableRecord(dir, raw))
        assertFalse("a second launch must not replace what the first kept", Downloads.preserveUnreadableRecord(dir, "{}"))

        assertEquals(raw, File(dir, Downloads.UNREADABLE_RECORD_FILE).readText())
    }
}
