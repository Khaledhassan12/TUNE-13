package khaled.hassan.tune13

import khaled.hassan.tune13.ui.components.glassShouldSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that keeps the glass from drawing a pane with nothing behind it.
 *
 * A glass surface samples a backdrop that is recorded during a draw pass. With the
 * switch off nothing records it, and for the first frames after it comes on the
 * recording has not happened yet: either way the surface is the theme tint at the
 * transparency alpha, which is the see-through bar he photographed. The surface
 * draws the solid one until all three hold, and this is that rule.
 */
class GlassStartGuardTest {

    @Test
    fun aSwitchThatIsOffNeverSamples() {
        assertFalse(glassShouldSample(enabled = false, supported = true, backdropReady = true))
    }

    @Test
    fun aPhoneThatCannotDoItNeverSamples() {
        assertFalse(glassShouldSample(enabled = true, supported = false, backdropReady = true))
    }

    @Test
    fun theFirstFramesAfterTheSwitchHaveNoBackdropAndDoNotSample() {
        assertFalse(glassShouldSample(enabled = true, supported = true, backdropReady = false))
    }

    @Test
    fun withTheSwitchOnAndABackdropRecordedItSamples() {
        assertTrue(glassShouldSample(enabled = true, supported = true, backdropReady = true))
    }
}
