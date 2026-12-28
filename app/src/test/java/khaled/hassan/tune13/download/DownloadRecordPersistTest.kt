package khaled.hassan.tune13.download

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * What reaches disk is what is in memory, however many downloads finish at once.
 *
 * Four workers finish tracks concurrently, and the main thread prunes a stale
 * record from `Song.toMediaItem` while they do. The snapshot that is written has
 * to include every update made before it: taking it outside the write's lock let
 * two writers land in the opposite order, and the file stayed a write behind
 * memory until the next record — one download missing from Downloads after the
 * next cold start, and its offline package swept a day later.
 */
class DownloadRecordPersistTest {

    @After
    fun leaveAReadableRecordBehind() {
        Downloads.initForTesting(FakePrefs().apply { edit().putString(Downloads.KEY_SAVED, "{}").apply() })
    }

    /**
     * A record that is only queued behind the process is a record a kill can
     * take with it. The journal next to it has always been written with
     * `commit()`; this is the same rule for the record that says a file is
     * wanted, whose loss turns a finished download into an orphan the startup
     * sweep deletes a day later.
     */
    @Test
    fun `the record reaches disk before the call returns`() {
        val prefs = FakePrefs()
        Downloads.initForTesting(prefs)
        val before = prefs.commits

        Downloads.record(saved = { it + ("x" to "file:///music/x.m4a") }, meta = { it })

        assertEquals("apply() leaves the write in memory, where a kill loses it", before + 1, prefs.commits)
    }

    @Test
    fun `every record written from several threads reaches disk`() {
        val prefs = FakePrefs()
        Downloads.initForTesting(prefs)

        val threads = 4
        val each = 100
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        repeat(threads) { t ->
            Thread {
                start.await()
                repeat(each) { i ->
                    val id = "t$t-$i"
                    Downloads.record(
                        saved = { it + (id to "file:///music/$id.m4a") },
                        meta = { it },
                    )
                }
                done.countDown()
            }.start()
        }
        start.countDown()

        assertTrue("the writers did not finish", done.await(60, TimeUnit.SECONDS))

        val (persisted, unreadable) = Downloads.readSavedRecord(prefs.getString(Downloads.KEY_SAVED, null))
        assertFalse("the record this test wrote must be readable", unreadable)
        assertEquals("a write was lost on disk", threads * each, persisted.size)
        assertEquals(
            "disk and memory disagree, so the next cold start sees fewer downloads",
            Downloads.saved.value.keys,
            persisted.keys,
        )
    }
}
