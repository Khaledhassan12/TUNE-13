package khaled.hassan.tune13.playback

import khaled.hassan.tune13.ui.player.KaraokeStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The table behind the Karaoke button. This logic misled him twice tonight - a label that never
 * changed because nothing bounded the wait, and the same label flickering on every gap between
 * windows on a path that was working - so each branch is pinned here, without a service.
 */
class KaraokeStatusTest {

    private fun status(
        failed: Boolean = false,
        ready: Boolean = false,
        started: Boolean = false,
        silentTicks: Int = 0,
        awaitingModel: Boolean = false,
    ) = karaokeStatusFor(failed, ready, started, silentTicks, awaitingModel)

    @Test
    fun `a track that could not be read says so`() {
        assertEquals(KaraokeStatus.Failed, status(failed = true))
        // Even while it is also silent: the reason he needs is the one about the track.
        assertEquals(KaraokeStatus.Failed, status(failed = true, silentTicks = 9))
    }

    @Test
    fun `karaoke running with no audio cut is the output, not the song`() {
        assertEquals(KaraokeStatus.NotOnThisOutput, status(silentTicks = 3))
        assertEquals(KaraokeStatus.Preparing, status(silentTicks = 2))
    }

    @Test
    fun `a mask under the playhead is singing`() {
        assertEquals(KaraokeStatus.Singing, status(ready = true, started = true))
    }

    @Test
    fun `a started track between windows is not preparing again`() {
        // The flicker: ready is false for a moment, and the label must stay off.
        assertEquals(KaraokeStatus.Singing, status(ready = false, started = true))
    }

    @Test
    fun `a track that has not started yet is preparing`() {
        // ready implies started - a window under the playhead is a window - so there is no
        // "ready but not started" state to pin here.
        assertEquals(KaraokeStatus.Preparing, status())
        assertEquals(KaraokeStatus.Preparing, status(started = false, ready = false, silentTicks = 0))
    }

    @Test
    fun `a model still downloading is preparing, however far the track got`() {
        assertEquals(KaraokeStatus.Preparing, status(started = true, awaitingModel = true))
        assertEquals(KaraokeStatus.Preparing, status(ready = true, started = true, awaitingModel = true))
    }
}
