package khaled.hassan.tune13.playback.karaoke

import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Engine
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Shortfall
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What Karaoke decides about this phone: the engine it runs, and every check it failed
 * for the four stems, with what it measured.
 *
 * The readings come from Android ([KaraokeDevice.install] asks the system), but the
 * decisions do not: they are pure functions of those readings, and they are what the
 * player's column and the Settings row say. Tested here without a phone.
 */
class KaraokeDeviceTest {

    /** What an 8 GB phone reports once the system has kept its share. */
    private val eightGb = 7_800_000_000L

    @Test
    fun capablePhoneRunsTheStemsAndHasNothingToReport() {
        val hardware = KaraokeDevice.hardwareShortfalls(
            managerMissing = false,
            lowRam = false,
            totalMem = eightGb,
            cores = 8,
            is64Bit = true,
        )
        assertTrue("a flagship reports no shortfall, got $hardware", hardware.isEmpty())

        val engine = KaraokeDevice.engineFor(mayRun = true, verdict = Verdict.Capable)
        assertEquals(Engine.Stems, engine)
        assertTrue(KaraokeDevice.shortfallsFor(engine, hardware, bestSpeed = null, bestThreads = 2).isEmpty())
    }

    @Test
    fun lowRamDeviceRunsTheVocalsAndSaysWhy() {
        val hardware = KaraokeDevice.hardwareShortfalls(false, lowRam = true, eightGb, 8, is64Bit = true)
        assertEquals(listOf<Shortfall>(Shortfall.LowRamDevice), hardware)

        val engine = KaraokeDevice.engineFor(mayRun = false, verdict = Verdict.Unknown)
        assertEquals(Engine.Vocals, engine)
        assertEquals(hardware, KaraokeDevice.shortfallsFor(engine, hardware, bestSpeed = null, bestThreads = 2))
    }

    @Test
    fun shortOfMemorySaysHowMuchItHas() {
        val hardware = KaraokeDevice.hardwareShortfalls(false, false, 5_600_000_000L, 8, is64Bit = true)
        assertEquals(listOf<Shortfall>(Shortfall.Memory(5_600_000_000L)), hardware)
    }

    @Test
    fun shortOfCoresSaysHowManyItHas() {
        val hardware = KaraokeDevice.hardwareShortfalls(false, false, eightGb, cores = 6, is64Bit = true)
        assertEquals(listOf<Shortfall>(Shortfall.Cores(6)), hardware)
    }

    @Test
    fun thirtyTwoBitOnlySaysSo() {
        val hardware = KaraokeDevice.hardwareShortfalls(false, false, eightGb, 8, is64Bit = false)
        assertEquals(listOf<Shortfall>(Shortfall.Not64Bit), hardware)
    }

    @Test
    fun timedTooSlowRunsTheVocalsAndSaysItsSpeedAndThreads() {
        val engine = KaraokeDevice.engineFor(mayRun = true, verdict = Verdict.TooSlow)
        assertEquals(Engine.Vocals, engine)

        val shortfalls = KaraokeDevice.shortfallsFor(engine, emptyList(), bestSpeed = 1.2, bestThreads = 4)
        assertEquals(listOf<Shortfall>(Shortfall.TooSlow(1.2, 4)), shortfalls)
    }

    @Test
    fun aPhoneTimedBeforeTheSpeedWasKeptStillSaysSomething() {
        val engine = KaraokeDevice.engineFor(mayRun = true, verdict = Verdict.TooSlow)
        val shortfalls = KaraokeDevice.shortfallsFor(engine, emptyList(), bestSpeed = null, bestThreads = 2)
        assertEquals(listOf<Shortfall>(Shortfall.TooSlow(null, 2)), shortfalls)
    }

    @Test
    fun aVerdictReachedByOlderRulesIsDropped() {
        assertTrue("no stored rules at all: timed afresh", KaraokeDevice.dropsStoredVerdict(0))
        assertTrue("one rules revision older: timed afresh", KaraokeDevice.dropsStoredVerdict(1))
        assertFalse("reached by these rules: kept", KaraokeDevice.dropsStoredVerdict(2))
    }
}
