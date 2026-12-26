package khaled.hassan.tune13.playback.karaoke

import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Engine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether Karaoke's 26 MB stem model counts on this phone: it is what the Settings row
 * adds up and what a Download fetches.
 *
 * It is the stems' model, so only a phone that runs the stems has a use for it. A phone
 * that passed every hardware check and was then timed too slow has already had it deleted
 * and runs the vocals alone: counting it would show space it will never use and fetch it
 * back.
 */
class KaraokeStemModelTest {

    @Test
    fun aPhoneTimedTooSlowDoesNotCountTheStemModel() {
        // Capable hardware, timed too slow, Karaoke on: it runs the vocals.
        assertFalse(KaraokeDevice.wantsStems(karaokeOn = true, stemsEngine = false))
    }

    @Test
    fun aPhoneRunningTheStemsCountsIt() {
        assertTrue(KaraokeDevice.wantsStems(karaokeOn = true, stemsEngine = true))
    }

    @Test
    fun karaokeOffCountsNothingOfKaraokesWhateverTheEngine() {
        assertFalse(KaraokeDevice.wantsStems(karaokeOn = false, stemsEngine = true))
        assertFalse(KaraokeDevice.wantsStems(karaokeOn = false, stemsEngine = false))
    }
}
