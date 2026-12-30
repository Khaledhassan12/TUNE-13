package khaled.hassan.tune13

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import khaled.hassan.tune13.data.settings.HeavyEffects
import khaled.hassan.tune13.data.settings.HeavyEffectsRules
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The two edges of [HeavyEffects] that are not arithmetic: what it says on a start where the
 * system will not answer, and which activity it counts frames on after the app is handed a new
 * one. The rules themselves are checked in [HeavyEffectsRulesTest], without a phone.
 */
@RunWith(RobolectricTestRunner::class)
// Pinned like the rest of the Robolectric tests here: without it the runner
// picks the app's target SDK, which this Robolectric cannot provide, and every
// test in the class fails before it runs.
@Config(sdk = [34])
class HeavyEffectsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The settings file the switches live in; the name only has to be one nothing else writes. */
    private val prefs: SharedPreferences =
        context.getSharedPreferences("heavy_effects_test", Context.MODE_PRIVATE)

    @Before
    fun startFromNothing() {
        prefs.edit().clear().commit()
        HeavyEffects.factsOf = { null }
        HeavyEffects.install(context, prefs)
        HeavyEffects.reasons.value.forEach { (switch, _) -> HeavyEffects.forget(switch) }
    }

    @After
    fun leaveTheRealReader() {
        HeavyEffects.factsOf = HeavyEffects::readFacts
    }

    /** A phone the facts alone call small: 2 GB, which is the MEMORY reason and not the others. */
    private fun smallPhone() {
        HeavyEffects.factsOf = {
            HeavyEffectsRules.Facts(lowRamDevice = false, totalMemoryBytes = 2_000_000_000, memoryClassMb = 256)
        }
    }

    /**
     * The defect this closes: a start where the system will not answer used to return before
     * anything was read back, so the three lines under the switches disappeared from a phone
     * that had already been told why they were off.
     */
    @Test
    fun theLinesSurviveAStartTheSystemWillNotAnswer() {
        smallPhone()
        HeavyEffects.install(context, prefs)
        assertEquals(3, HeavyEffects.reasons.value.size)

        // The next start: the same phone, and ActivityManager gives it nothing this time.
        HeavyEffects.factsOf = { null }
        HeavyEffects.install(context, prefs)

        assertEquals("the three lines are still there", 3, HeavyEffects.reasons.value.size)
        val memory = HeavyEffects.reasons.value[HeavyEffects.Switch.LIVE_BACKGROUND]
        assertEquals(HeavyEffectsRules.Reason.MEMORY, memory?.reason)
        assertEquals("the figure the sentence quotes came back with it", "2.0", memory?.args?.first())
    }

    /** A line that came back is still only for a switch the app turned off. */
    @Test
    fun aLineGoesWhenSomebodySetsTheSwitchThemselves() {
        smallPhone()
        HeavyEffects.install(context, prefs)
        assertTrue(HeavyEffects.reasons.value.containsKey(HeavyEffects.Switch.LIVE_BACKGROUND))

        HeavyEffects.forget(HeavyEffects.Switch.LIVE_BACKGROUND)
        HeavyEffects.install(context, prefs)

        assertFalse(
            "a choice somebody made is not one the app explains",
            HeavyEffects.reasons.value.containsKey(HeavyEffects.Switch.LIVE_BACKGROUND),
        )
        assertEquals(2, HeavyEffects.reasons.value.size)
    }

    /**
     * The order a rotation actually happens in: the new activity starts before the old one
     * stops. The new window's watching must survive the old one's stop, or a phone that has been
     * rotated once is never measured again.
     */
    @Test
    fun theOldWindowStoppingDoesNotEndTheNewOnesWatching() {
        val first = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val second = Robolectric.buildActivity(ComponentActivity::class.java).create()

        HeavyEffects.watch(first.get())
        first.start()
        assertTrue(HeavyEffects.isCounting())

        // The order a rotation really happens in: the new activity starts first.
        HeavyEffects.watch(second.get())
        second.start()
        first.stop()

        assertTrue("the window on screen is still being counted", HeavyEffects.isCounting())
        assertTrue(HeavyEffects.isWatching(second.get()))

        second.stop()
        assertFalse("and the one going away still stops it", HeavyEffects.isCounting())
    }

    /**
     * The second defect: `watch` took the first activity it was given and ignored every one
     * after it, so after a rotation nobody counted the frames of the window on screen.
     */
    @Test
    fun theActivityThatReplacedTheFirstOneIsTheOneWatched() {
        val first = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val second = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

        HeavyEffects.watch(first)
        assertTrue(HeavyEffects.isWatching(first))

        HeavyEffects.watch(second)
        assertTrue("the new window is the one on screen", HeavyEffects.isWatching(second))
        assertFalse("and the one that went away is not", HeavyEffects.isWatching(first))
    }
}
