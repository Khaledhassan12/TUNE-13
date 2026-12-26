package khaled.hassan.tune13.ui.haptics

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which effect a phone gets, from what it says about itself.
 *
 * The case that matters is the third test: an ERM phone that claims primitive
 * support. It accepts a composition and then plays nothing at all, which is
 * exactly "no buzz and no crash" on the phones that report it.
 */
class HapticTierTest {

    @Test
    fun aResonantActuatorThatSupportsPrimitivesGetsTheComposition() {
        assertEquals(
            HapticTier.COMPOSITION,
            hapticTier(sdkInt = 33, hasAmplitudeControl = true, primitivesSupported = true),
        )
    }

    @Test
    fun anActuatorWithoutPrimitivesGetsTheAmplitudeWaveform() {
        assertEquals(
            HapticTier.WAVEFORM,
            hapticTier(sdkInt = 33, hasAmplitudeControl = true, primitivesSupported = false),
        )
    }

    @Test
    fun aPhoneWithoutAmplitudeControlNeverGetsPrimitives() {
        // Xiaomi and MediaTek ERM boards answer "all primitives supported" and
        // then stay still: there is no actuator to render them on. Whatever the
        // HAL claims, this phone gets the waveform every vibrator can play.
        assertEquals(
            HapticTier.PLAIN_WAVEFORM,
            hapticTier(sdkInt = 31, hasAmplitudeControl = false, primitivesSupported = true),
        )
        assertEquals(
            HapticTier.PLAIN_WAVEFORM,
            hapticTier(sdkInt = 34, hasAmplitudeControl = false, primitivesSupported = true),
        )
    }

    @Test
    fun belowThirtyThereIsNoCompositionToAskFor() {
        assertEquals(
            HapticTier.WAVEFORM,
            hapticTier(sdkInt = 29, hasAmplitudeControl = true, primitivesSupported = true),
        )
        assertEquals(
            HapticTier.PLAIN_WAVEFORM,
            hapticTier(sdkInt = 26, hasAmplitudeControl = false, primitivesSupported = false),
        )
    }
}
