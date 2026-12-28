package khaled.hassan.tune13.download

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Forgetting a missing file must not cost the caller a whole-record write.
 *
 * `verifiedSavedUri` is reached from the player-state path once per item of a
 * queue, and forgetting re-encodes the entire record and commits it. Doing that
 * on the thread that is building a queue is a stall that grows with the size of
 * the library - and a cleared download folder reports every row at once, which
 * is exactly when it happens.
 *
 * The answer is unchanged: the uri is missing, so the caller gets null
 * immediately and the record is tidied up afterwards.
 */
class DownloadForgetOffThreadTest {

    @After
    fun leaveAReadableRecordBehind() {
        Downloads.initForTesting(FakePrefs().apply { edit().putString(Downloads.KEY_SAVED, "{}").apply() })
    }

    @Test
    fun `a missing file is recorded without writing the record on the caller's thread`() {
        val prefs = FakePrefs()
        prefs.edit()
            .putString(Downloads.KEY_SAVED, """{"gone":"file:///music/definitely-not-here.flac"}""")
            .apply()
        Downloads.initForTesting(prefs)
        val caller = Thread.currentThread().name

        // The file is gone; the seam is what a plain JVM test can answer,
        // because android.net.Uri does not parse here. See verifiedSavedUri.
        assertNull(
            "the caller still gets 'missing' straight away",
            Downloads.verifiedSavedUri("gone") { true },
        )

        val deadline = System.currentTimeMillis() + 5_000
        while (prefs.commits == 0 && System.currentTimeMillis() < deadline) Thread.sleep(10)

        assertTrue("the record was never tidied up", prefs.commits > 0)
        assertFalse(
            "the whole record must not be re-encoded on the thread that builds the queue",
            prefs.commitThreads.contains(caller),
        )
        assertFalse(
            "the missing row is gone from the record",
            Downloads.readSavedRecord(prefs.getString(Downloads.KEY_SAVED, null)).first.containsKey("gone"),
        )
    }
}
