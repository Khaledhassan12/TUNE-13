package khaled.hassan.tune13

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import khaled.hassan.tune13.data.settings.HeavyEffects
import khaled.hassan.tune13.data.settings.MaximumPerformanceFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The reader, on a device that answers and on one that does not.
 *
 * The memory figures are the same call [HeavyEffects] makes, and they have to be: both features
 * judge a phone by the same three numbers, and a profile that read them differently would put
 * the app's two opinions of one phone against each other.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MaximumPerformanceFactsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theMemoryFiguresAreTheOnesHeavyEffectsReads() {
        val heavy = HeavyEffects.readFacts(context)
        val facts = MaximumPerformanceFacts.read(context)

        assertEquals(heavy?.totalMemoryBytes, facts.totalMemoryBytes)
        assertEquals(heavy?.memoryClassMb, facts.memoryClassMb)
        assertEquals(heavy?.lowRamDevice, facts.lowRamDevice)
    }

    @Test
    fun aPhoneThatWillNotAnswerLeavesTheFactsUnknownAndSaysSo() {
        val facts = MaximumPerformanceFacts.read(context, manager = null)

        assertFalse("nothing is claimed about a phone that did not answer", facts.memoryKnown)
        assertEquals(0L, facts.totalMemoryBytes)
        assertTrue("the cores are still there to be read", facts.cores >= 1)
    }

    @Test
    fun theTopRateIsEitherZeroOrOneThePanelOffers() {
        val rate = MaximumPerformanceFacts.read(context).highestRefreshRate

        assertTrue("a rate outside the panel's range would be a rate it cannot select", rate == 0 || rate in 50..240)
    }
}
