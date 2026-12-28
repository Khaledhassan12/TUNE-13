package khaled.hassan.tune13.download

import khaled.hassan.tune13.data.model.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cancelling a whole queue writes the journal once.
 *
 * The notification's Cancel used to call `cancel` per track, and every `cancel`
 * ends in `persistPendingLocked` — a JSON encode of the whole remaining queue
 * and a synchronous commit. On a 300-track queue that is 300 encodes and 300
 * commits on the service's main thread, which is a frozen app and, on slow
 * storage, an ANR. One pass and one write instead.
 */
class DownloadCancelAllTest {

    @After
    fun leaveAReadableRecordBehind() {
        Downloads.initForTesting(FakePrefs().apply { edit().putString(Downloads.KEY_SAVED, "{}").apply() })
    }

    // thumbnailUrl is required: Song's primary constructor has no default for
    // it. Naming it selects the primary constructor, the one every other test
    // in this package uses, rather than the legacy fromAutoplay one.
    private fun song(id: String) =
        Song(videoId = id, title = id, artist = "Artist", thumbnailUrl = null)

    @Test
    fun `a whole queue is written once, not once per track`() {
        val prefs = FakePrefs()
        Downloads.initForTesting(prefs)
        repeat(50) { Downloads.enqueueForTesting(song("v$it")) }
        val before = prefs.writes

        Downloads.cancelAll()

        assertEquals("one write for the queue, not one per track", 1, prefs.writes - before)
        assertFalse("nothing may be left queued", Downloads.busy())
        assertFalse(Downloads.hasPersistedJobs())
        assertTrue("the manager must not keep rows for work that was called off", Downloads.active.value.isEmpty())
    }

    @Test
    fun `the single write is not a synchronous commit`() {
        val prefs = FakePrefs()
        Downloads.initForTesting(prefs)
        repeat(10) { Downloads.enqueueForTesting(song("w$it")) }
        val commitsBefore = prefs.commits

        Downloads.cancelAll()

        assertEquals("the main thread must not wait on the disk for a cancel", commitsBefore, prefs.commits)
    }
}
