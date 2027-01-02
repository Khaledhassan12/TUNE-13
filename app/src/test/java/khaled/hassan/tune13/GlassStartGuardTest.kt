package khaled.hassan.tune13

import khaled.hassan.tune13.ui.components.glassShouldSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that decides whether a glass surface samples its backdrop.
 *
 * Two terms, the same two upstream has: the switch, and a phone with RenderEffect.
 * There used to be a third - a global flag raised elsewhere once the backdrop had
 * been recorded - and with the writer deleted the glass drew its solid fallback for
 * three releases. It is gone: with the switch on the surface samples from the first
 * frame, as BitChord's does.
 */
class GlassStartGuardTest {

    @Test
    fun aSwitchThatIsOffNeverSamples() {
        assertFalse(glassShouldSample(enabled = false, supported = true))
    }

    @Test
    fun aPhoneThatCannotDoItNeverSamples() {
        assertFalse(glassShouldSample(enabled = true, supported = false))
    }

    @Test
    fun withTheSwitchOnAndAPhoneThatSupportsItItSamples() {
        assertTrue(glassShouldSample(enabled = true, supported = true))
    }
}
