package khaled.hassan.tune13.playback.karaoke

import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Reason
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice.Shortfall
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/**
 * Which of the six reasons Settings says for each shortfall, and the figures it quotes in
 * it. The words live in the resources (checked with them, in KaraokeStringsTest); this is
 * the mapping from what the phone measured to the reason it is told.
 */
class KaraokeShortfallTextTest {

    /** The locale this JVM was running in, put back after each case. */
    private lateinit var jvmLocale: Locale

    @Before
    fun numbersAreWrittenTheSameEverywhere() {
        // "%.1f" follows the phone's locale, which is right on the phone and unhelpful here.
        jvmLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreTheLocaleTheJvmHad() {
        // One JVM runs every test class: leaving US behind would reformat the numbers of
        // whatever runs next, and this app has Arabic and Turkish resources that read them.
        Locale.setDefault(jvmLocale)
    }

    @Test
    fun everyShortfallHasAReasonOfItsOwn() {
        val reasons = listOf(
            Shortfall.LowRamDevice,
            Shortfall.Memory(5_600_000_000L),
            Shortfall.Cores(6),
            Shortfall.Not64Bit,
            Shortfall.TooSlow(1.2, 4),
            Shortfall.TooSlow(null, 2),
        ).map { KaraokeDevice.said(it).reason }

        assertEquals(Reason.entries.toList(), reasons)
    }

    @Test
    fun shortOfMemoryQuotesWhatItHasAndWhatIsNeeded() {
        val said = KaraokeDevice.said(Shortfall.Memory(5_600_000_000L))
        assertEquals(Reason.Memory, said.reason)
        assertEquals(listOf("5.6", 8), said.args)
    }

    @Test
    fun shortOfCoresQuotesBothCounts() {
        val said = KaraokeDevice.said(Shortfall.Cores(6))
        assertEquals(Reason.Cores, said.reason)
        assertEquals(listOf(6, 8), said.args)
    }

    @Test
    fun timedTooSlowQuotesItsSpeedItsThreadsAndWhatIsNeeded() {
        val said = KaraokeDevice.said(Shortfall.TooSlow(1.2, 4))
        assertEquals(Reason.TooSlow, said.reason)
        assertEquals(listOf("1.20", 4, "1.8"), said.args)
    }

    @Test
    fun aPhoneTimedBeforeTheSpeedWasKeptStillSaysSomething() {
        val said = KaraokeDevice.said(Shortfall.TooSlow(null, 2))
        assertEquals(Reason.TooSlowUntimed, said.reason)
        assertTrue("no figures to quote", said.args.isEmpty())
    }

    @Test
    fun theTwoReasonsWithoutFiguresCarryNone() {
        assertTrue(KaraokeDevice.said(Shortfall.LowRamDevice).args.isEmpty())
        assertTrue(KaraokeDevice.said(Shortfall.Not64Bit).args.isEmpty())
    }
}
