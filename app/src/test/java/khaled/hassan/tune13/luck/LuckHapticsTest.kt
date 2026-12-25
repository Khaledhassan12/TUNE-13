package khaled.hassan.tune13.luck

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ceremony's haptics go through the app's own motor.
 *
 * `LocalHapticFeedback` asks the window for one of the platform's named effects,
 * and the platform is free to refuse that request without telling anyone: the
 * call answers with a boolean that Compose discards, so a buzz that never
 * happened looks exactly like one that did. That is how 1.18.1 shipped a
 * ceremony with no vibration at all — every other haptic in the app goes
 * through [khaled.hassan.tune13.ui.haptics.Haptics], which compiles an effect
 * the vibrator is known to support and says whether it played.
 *
 * This pins the routing, not the motor: it cannot prove the phone buzzes, but
 * it does prove the ceremony is asking the thing that can.
 */
class LuckHapticsTest {

    private fun reveal(): String = File(
        "src/main/java/khaled/hassan/tune13/ui/components/LuckReveal.kt",
    ).readText()

    @Test
    fun theCeremonyAsksTheAppsOwnHaptics() {
        val source = reveal()
        assertFalse(
            "the view's haptics can be refused in silence — use Haptics.play",
            source.contains("performHapticFeedback"),
        )
        assertTrue(
            "the reveal should hold the app's haptics handle",
            source.contains("rememberHaptics()"),
        )
        assertTrue("the landing should be the app's thud", source.contains("Haptic.Slam"))
        assertTrue("the ticks should be the app's lightest beat", source.contains("Haptic.Tick"))
    }

    @Test
    fun theCeremonyIsAMomentAndNotTouchFeedback() {
        val source = reveal()
        assertFalse(
            "the ceremony must not go through the path that returns early on the " +
                "system touch-feedback switch",
            source.contains("haptics.play("),
        )
        assertTrue(
            "the landing and the ticks should be moments",
            source.contains("haptics.playMoment(Haptic.Slam)") &&
                source.contains("haptics.playMoment(Haptic.Tick)"),
        )
    }

    @Test
    fun theTicksAreStillRareAndBelongToTheWindDown() {
        val source = reveal()
        assertTrue(
            "one tick per quarter turn, and no closer than the cap",
            source.contains("LUCK_TICK_TURNS = 0.25f") &&
                source.contains("LUCK_TICK_MIN_GAP_MILLIS = 120L"),
        )
        assertTrue(
            "nothing ticks during the climb",
            source.contains("if (progress.value < HOLD_SHARE) continue"),
        )
    }
}
