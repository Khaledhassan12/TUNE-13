package khaled.hassan.tune13.download

import khaled.hassan.tune13.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A tap that lands while the journal is being restored keeps its place.
 *
 * `Downloads.init` runs on its own thread from `Application.onCreate`, and
 * enqueue puts a job in the queue maps the moment it is asked for. Restoring by
 * clearing those maps first threw that job away, and because the tap had not
 * reached the journal either — the preferences it writes to are opened by the
 * same function — the row sat on "Queued" with nothing behind it and nothing to
 * recover.
 */
class DownloadQueueRestoreTest {

    private fun song(id: String) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist $id",
        thumbnailUrl = null,
    )

    private fun job(id: String) = PendingDownload.from(song(id), null)

    @Test
    fun `a tap that landed first is not thrown away by the restore`() {
        val pending = linkedMapOf("tapped" to song("tapped"))
        val jobs = linkedMapOf("tapped" to job("tapped"))

        val added = Downloads.mergeRestoredJobs(
            restored = listOf(job("tapped"), job("journaled")),
            pending = pending,
            pendingJobs = jobs,
        )

        assertEquals(listOf("journaled"), added.map { it.videoId })
        assertEquals("the tap must still be queued", setOf("tapped", "journaled"), pending.keys)
        assertEquals(setOf("tapped", "journaled"), jobs.keys)
    }

    @Test
    fun `journal order is kept for what it restores`() {
        val pending = linkedMapOf<String, Song>()
        val jobs = linkedMapOf<String, PendingDownload>()

        Downloads.mergeRestoredJobs(
            restored = listOf(job("a"), job("b"), job("c")),
            pending = pending,
            pendingJobs = jobs,
        )

        assertEquals(listOf("a", "b", "c"), pending.keys.toList())
        assertEquals(listOf("a", "b", "c"), jobs.keys.toList())
    }

    @Test
    fun `restoring the same journal twice adds nothing the second time`() {
        val pending = linkedMapOf<String, Song>()
        val jobs = linkedMapOf<String, PendingDownload>()
        val restored = listOf(job("a"), job("b"))

        assertEquals(2, Downloads.mergeRestoredJobs(restored, pending, jobs).size)
        assertTrue(Downloads.mergeRestoredJobs(restored, pending, jobs).isEmpty())
        assertEquals(2, pending.size)
    }
}
