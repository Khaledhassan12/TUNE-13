package khaled.hassan.tune13.playback.karaoke

import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Engine
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Running the four stems on his say-so, on a phone the checks turned down.
 *
 * His phone is short of memory, so no speed and no core count will ever unlock the four
 * parts for it: the only way in is his own choice. What it must not do is override a phone
 * that was timed and could not keep up, which is the case that stalls a song.
 */
class KaraokeForceStemsTest {

    @Test
    fun aPhoneShortOfMemoryRunsTheStemsWhenHeAsksAnyway() {
        val engine = KaraokeDevice.engineFor(mayRun = false, verdict = Verdict.Unknown, force = true)
        assertEquals(Engine.Stems, engine)
    }

    @Test
    fun withoutHisSaySoThatPhoneStaysOnTheVocals() {
        val engine = KaraokeDevice.engineFor(mayRun = false, verdict = Verdict.Unknown, force = false)
        assertEquals(Engine.Vocals, engine)
    }

    @Test
    fun aPhoneTimedTooSlowIsNeverOverridden() {
        val engine = KaraokeDevice.engineFor(mayRun = true, verdict = Verdict.TooSlow, force = true)
        assertEquals(Engine.Vocals, engine)
    }

    @Test
    fun aPhoneThatPassesRunsTheStemsWithOrWithoutIt() {
        assertEquals(Engine.Stems, KaraokeDevice.engineFor(true, Verdict.Capable, force = true))
        assertEquals(Engine.Stems, KaraokeDevice.engineFor(true, Verdict.Capable, force = false))
    }

    @Test
    fun hisChoiceIsKeptAndCanBeTakenBack() {
        try {
            KaraokeDevice.setForceStems(true)
            assertTrue("asking for the stems is remembered", KaraokeDevice.forceStems.value)
            assertEquals("and it is what the engine runs on", Engine.Stems, KaraokeDevice.engine.value)
            assertFalse("nothing has given up yet", KaraokeDevice.gaveUp.value)

            KaraokeDevice.setForceStems(false)
            assertFalse(KaraokeDevice.forceStems.value)
            assertEquals("back where the checks put this phone", Engine.Vocals, KaraokeDevice.engine.value)
        } finally {
            KaraokeDevice.setForceStems(false)
        }
    }

    @Test
    fun askingAgainForgetsWhatWasMeasuredBefore() {
        try {
            // A phone that was timed too slow: asking again times it afresh rather than
            // refusing on the old figure, which is the only way back for a phone that has
            // been updated since.
            KaraokeDevice.setForceStems(true)
            assertEquals(Verdict.Unknown, KaraokeDevice.verdict.value)
        } finally {
            KaraokeDevice.setForceStems(false)
        }
    }
}
