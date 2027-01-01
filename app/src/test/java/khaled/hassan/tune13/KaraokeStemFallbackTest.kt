package khaled.hassan.tune13

import khaled.hassan.tune13.playback.karaoke.KaraokeDevice
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Engine
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Shortfall
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A phone that could run the four stems but cannot get the stem model: Karaoke
 * goes back to the vocals rather than sitting on "getting ready" for a model no
 * release carries, and the reason it gives is the model, not the phone.
 *
 * Both functions are pure, so this is the decision itself rather than the object
 * around it: [KaraokeDevice.engineFor] picks what runs, [KaraokeDevice.shortfallsFor]
 * picks what Settings says under the row.
 */
class KaraokeStemFallbackTest {

    @Test
    fun aPhoneThatCouldRunTheStemsRunsTheVocalsWhenTheModelIsNotHere() {
        assertEquals(
            Engine.Vocals,
            KaraokeDevice.engineFor(mayRun = true, verdict = Verdict.Capable, stemModelMissing = true),
        )
    }

    @Test
    fun hisSaySoCannotOverrideAModelThatIsNotThere() {
        // The force row is his own say-so, and it is enough for a phone the checks
        // turned down. It is not enough for a model that was never fetched: there
        // would be nothing to run.
        assertEquals(
            Engine.Vocals,
            KaraokeDevice.engineFor(
                mayRun = true,
                verdict = Verdict.Capable,
                force = true,
                stemModelMissing = true,
            ),
        )
    }

    @Test
    fun withTheModelInPlaceTheStemsRunAsBefore() {
        assertEquals(
            Engine.Stems,
            KaraokeDevice.engineFor(mayRun = true, verdict = Verdict.Capable, stemModelMissing = false),
        )
    }

    @Test
    fun theReasonIsTheModelNotASpeedFigure() {
        // A phone that passed every check has no speed figure worth printing, and
        // a missing model is not a reason to invent one: the row says the model
        // is missing and nothing else.
        assertEquals(
            emptyList<Shortfall>(),
            KaraokeDevice.shortfallsFor(
                engine = Engine.Vocals,
                hardware = emptyList(),
                bestSpeed = null,
                bestThreads = 4,
                stemModelMissing = true,
            ),
        )
    }

    @Test
    fun aPhoneThatAlsoFailsAHardwareCheckStillSaysSo() {
        // Both are true, so both are said: the model is missing and this phone is
        // also short of what the stems want.
        val hardware = listOf<Shortfall>(Shortfall.LowRamDevice)
        assertEquals(
            hardware,
            KaraokeDevice.shortfallsFor(
                engine = Engine.Vocals,
                hardware = hardware,
                bestSpeed = null,
                bestThreads = 4,
                stemModelMissing = true,
            ),
        )
    }
}
