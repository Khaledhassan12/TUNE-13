package khaled.hassan.tune13

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import khaled.hassan.tune13.playback.PlaybackStopRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * What the record has to get right for the next stop to be explained: a session that ended says
 * how it ended, and a session whose process was taken says that instead — which is the case it
 * exists for and the one nothing else can report.
 */
@RunWith(RobolectricTestRunner::class)
// Pinned like the rest of the Robolectric tests here: without it the runner
// picks the app's target SDK, which this Robolectric cannot provide, and every
// test in the class fails before it runs.
@Config(sdk = [34])
class PlaybackStopRecordTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val file = File(context.getExternalFilesDir(null) ?: context.filesDir, "playback-stops.txt")

    private var now = 1_767_000_000_000L

    @Before
    fun startFromAnEmptyFile() {
        file.delete()
        now = 1_767_000_000_000L
        PlaybackStopRecord.clock = { now }
    }

    /** A fresh process opening the record it left behind. */
    private fun restart() = PlaybackStopRecord.install(context)

    @Test
    fun aSessionThatEndedSaysHowItEnded() {
        restart()
        PlaybackStopRecord.started()
        PlaybackStopRecord.ended("the service ended while music was playing")

        restart()

        val lines = PlaybackStopRecord.read(context)
        assertTrue(lines.any { it.contains("ended: the service ended while music was playing") })
        assertFalse("a session that ended is not one the phone took", lines.any { it.contains("died") })
    }

    /**
     * The whole point: nothing wrote an end, so the process went away. The next start is what
     * finds it, and it says which start it was that never finished.
     */
    @Test
    fun aSessionNothingClosedIsReportedAsTheProcessGoingAway() {
        restart()
        PlaybackStopRecord.started()
        now += 90_000L

        restart()

        val lines = PlaybackStopRecord.read(context)
        val died = lines.last()
        assertTrue("the next start says the process went away: $died", died.contains("died"))
        assertTrue("and which start it was", died.contains("started"))
    }

    /** Said once: the line that reports a death is not itself mistaken for an open session. */
    @Test
    fun aDeathIsReportedOnceAndNotAgain() {
        restart()
        PlaybackStopRecord.started()
        restart()
        restart()

        val lines = PlaybackStopRecord.read(context)
        assertEquals(1, lines.count { it.contains("died") })
    }

    /** Nothing to hand over yet is a null, which is what the settings row turns into its line. */
    @Test
    fun thereIsNothingToShareBeforeAnythingHasStopped() {
        restart()
        assertEquals(null, PlaybackStopRecord.copyFor(context))
    }

    /**
     * The copy the share sheet receives goes to the one cache folder the app's FileProvider is
     * allowed to hand out, and it carries the record with it.
     */
    @Test
    fun theRecordIsCopiedWhereAnotherAppCanReadIt() {
        restart()
        PlaybackStopRecord.started()
        PlaybackStopRecord.ended("the service ended while music was playing")

        val copy = PlaybackStopRecord.copyFor(context)

        assertTrue("a copy is made once there is something in the record", copy != null && copy.isFile)
        assertTrue(copy!!.readText().contains("ended: the service ended while music was playing"))
        assertEquals(File(File(context.cacheDir, "shared"), "playback-stops.txt"), copy)
    }

    /** Left running for months, the file stays a page long. */
    @Test
    fun theFileKeepsTheLastSessionsOnly() {
        restart()
        repeat(80) {
            PlaybackStopRecord.started()
            PlaybackStopRecord.ended("the service ended while nothing was playing")
        }

        assertTrue(PlaybackStopRecord.read(context).size <= 60)
    }
}
