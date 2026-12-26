package khaled.hassan.tune13.haptics

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A moment of the app's own reaches the motor as a moment on every version.
 *
 * Below API 33 there is no `VibrationAttributes` to send, so the `AudioAttributes`
 * is all the platform reads — and it translates `USAGE_ASSISTANCE_SONIFICATION`
 * into `USAGE_TOUCH`, which the system's touch-feedback switch turns off
 * outright. A landing sent that way is dropped in silence on a phone whose
 * touch feedback is off: the same "no buzz and no crash" as 1.18.1, reached
 * from the other side. This pins the two classes apart where they are written,
 * because the module has no device to buzz on.
 */
class HapticsMomentAttributesTest {

    private val source = File(
        "../sharedUi/src/androidMain/kotlin/khaled/hassan/tune13/ui/haptics/Haptics.android.kt",
    ).readText()

    @Test
    fun aMomentIsSentAsMediaAndNeverAsSonification() {
        assertTrue(
            "a moment must go out as media below API 33: $source",
            source.contains("if (asTouch) TOUCH_ATTRIBUTES else MOMENT_ATTRIBUTES"),
        )
        assertTrue(
            "the moment's attribute must be USAGE_MEDIA",
            source.contains("AudioAttributes.USAGE_MEDIA"),
        )
        assertFalse(
            "one attribute for both paths is what made a moment touch feedback",
            source.contains("LEGACY_ATTRIBUTES"),
        )
    }

    @Test
    fun aFingerTapIsStillSonification() {
        assertTrue(
            "a tap is touch feedback and keeps its own usage",
            source.contains("AudioAttributes.USAGE_ASSISTANCE_SONIFICATION"),
        )
    }
}
