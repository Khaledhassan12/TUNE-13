package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.HeavyEffectsRules
import khaled.hassan.tune13.data.settings.HeavyEffectsRules.Facts
import khaled.hassan.tune13.data.settings.HeavyEffectsRules.Reason
import khaled.hassan.tune13.data.settings.HeavyEffectsRules.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the app decides a phone cannot carry its heavy effects, and — more to the point — when
 * it must not.
 *
 * The second half matters more than the first. A phone that is turned light for no reason is
 * a phone whose owner has lost the app's look without being asked, so most of these cases are
 * phones that report nothing unusual and have to be left alone.
 */
class HeavyEffectsRulesTest {

    private fun facts(lowRam: Boolean = false, memoryGb: Double = 8.0, heapMb: Int = 512) =
        Facts(
            lowRamDevice = lowRam,
            totalMemoryBytes = (memoryGb * 1_000_000_000).toLong(),
            memoryClassMb = heapMb,
        )

    @Test
    fun aPhoneAndroidCallsLowOnMemoryIsTurnedLight() {
        assertEquals(listOf(Reason.LOW_RAM), HeavyEffectsRules.reasonsFor(facts(lowRam = true)))
    }

    @Test
    fun aTwoGigabytePhoneIsTurnedLightAndIsSaidWithItsFigure() {
        assertEquals(listOf(Reason.MEMORY), HeavyEffectsRules.reasonsFor(facts(memoryGb = 1.9, heapMb = 192)))
    }

    /**
     * The phone this is for: four gigabytes, eight cores, a current Android, and no memory
     * fact that says anything at all. The memory pass must leave it alone — its frames are the
     * only honest evidence about it.
     */
    @Test
    fun aFourGigabytePhoneFrom2020IsNotJudgedOnItsMemory() {
        assertEquals(emptyList<Reason>(), HeavyEffectsRules.reasonsFor(facts(memoryGb = 3.7, heapMb = 256)))
    }

    @Test
    fun aBuildThatHandsAppsLessRoomThanItsMemorySuggestsIsTurnedLight() {
        assertEquals(listOf(Reason.HEAP), HeavyEffectsRules.reasonsFor(facts(memoryGb = 4.0, heapMb = 128)))
    }

    @Test
    fun everyFactThatAppliesIsKeptSoTheLineCanQuoteIt() {
        assertEquals(
            listOf(Reason.LOW_RAM, Reason.MEMORY, Reason.HEAP),
            HeavyEffectsRules.reasonsFor(facts(lowRam = true, memoryGb = 1.0, heapMb = 128)),
        )
    }

    @Test
    fun aWindowThatDropsAThirdOfItsFramesIsSlow() {
        assertTrue(HeavyEffectsRules.isSlow(Sample(frames = 240, late = 84)))
    }

    @Test
    fun aWindowThatKeepsThePaceIsNot() {
        assertFalse(HeavyEffectsRules.isSlow(Sample(frames = 240, late = 83)))
    }

    @Test
    fun aWindowTooShortToJudgeIsNotSlow() {
        // A handful of frames is one heavy moment, not a phone that cannot draw.
        assertFalse(HeavyEffectsRules.isSlow(Sample(frames = 20, late = 20)))
    }

    @Test
    fun oneSlowStretchIsNotEnoughToTakeTheEffectsAway() {
        assertFalse(HeavyEffectsRules.leansLight(strikes = 1, sittings = 1))
        assertFalse(HeavyEffectsRules.leansLight(strikes = 2, sittings = 1))
    }

    @Test
    fun threeSlowStretchesInOneSittingAre() {
        assertTrue(HeavyEffectsRules.leansLight(strikes = 3, sittings = 1))
    }

    @Test
    fun andSoIsOneInEachOfTwoSittings() {
        assertTrue(HeavyEffectsRules.leansLight(strikes = 2, sittings = 2))
    }
}
