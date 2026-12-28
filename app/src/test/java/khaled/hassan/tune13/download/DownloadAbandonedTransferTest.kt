package khaled.hassan.tune13.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * What a killed transfer leaves behind, and what may be deleted without asking.
 *
 * A download killed mid-write leaves either a media store row still marked
 * pending or a `.part` file beside the name it was going to take. `abort()` is
 * what normally clears them, and a process kill never reaches it - so they stay
 * invisible to every player and to this app, holding storage, until something
 * sweeps them.
 *
 * The age guard is the whole safety of it: a `.part` file a minute old is a
 * download running right now.
 */
class DownloadAbandonedTransferTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val now = 1_700_000_000_000L
    private val day = DownloadStore.ORPHAN_MIN_AGE_MS

    private fun file(dir: File, name: String, ageMs: Long): File {
        val file = File(dir, name)
        file.writeBytes(ByteArray(64))
        assertTrue(file.setLastModified(now - ageMs))
        return file
    }

    @Test
    fun `a part file nobody came back for is swept`() {
        val folder = temp.newFolder("downloads")
        val abandoned = file(folder, "Song.flac.part", ageMs = 3 * day)

        val removed = DownloadStore.removeParts(DownloadStore.abandonedParts(listOf(folder), now))

        assertEquals(1, removed)
        assertFalse(abandoned.exists())
    }

    @Test
    fun `a part file being written right now is left alone`() {
        val folder = temp.newFolder("downloads")
        val running = file(folder, "Song.flac.part", ageMs = 0)

        val removed = DownloadStore.removeParts(DownloadStore.abandonedParts(listOf(folder), now))

        assertEquals(0, removed)
        assertTrue("a transfer in flight is not garbage", running.exists())
    }

    @Test
    fun `a finished file is never touched, however old`() {
        val folder = temp.newFolder("downloads")
        val finished = file(folder, "Song.flac", ageMs = 400 * day)

        val removed = DownloadStore.removeParts(DownloadStore.abandonedParts(listOf(folder), now))

        assertEquals(0, removed)
        assertTrue(finished.exists())
    }

    @Test
    fun `both folders a download can land in are swept`() {
        val privateDir = temp.newFolder("private-downloads")
        val musicDir = temp.newFolder("music")
        file(privateDir, ".Song.flac.part", ageMs = 2 * day)
        file(musicDir, "Other.flac.part", ageMs = 2 * day)

        assertEquals(2, DownloadStore.abandonedParts(listOf(privateDir, musicDir), now).size)
    }

    @Test
    fun `a missing folder is not a failure`() {
        assertTrue(DownloadStore.abandonedParts(listOf(File(temp.root, "gone")), now).isEmpty())
    }
}
