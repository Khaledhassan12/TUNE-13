package khaled.hassan.tune13.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionAuthorizationTest {

    @Test
    fun `own app and system media controllers are allowed`() {
        assertTrue(isControllerAllowed("khaled.hassan.tune13", "khaled.hassan.tune13", false, false, false))
        assertTrue(isControllerAllowed("com.android.systemui", "khaled.hassan.tune13", false, false, false))
        assertTrue(isControllerAllowed("com.google.android.projection.gearhead", "khaled.hassan.tune13", false, false, false))
    }

    @Test
    fun `automotive and trusted controllers keep working`() {
        assertTrue(isControllerAllowed("vendor.car", "khaled.hassan.tune13", false, true, false))
        assertTrue(isControllerAllowed("vendor.companion", "khaled.hassan.tune13", false, false, true))
        assertTrue(isControllerAllowed("vendor.trusted", "khaled.hassan.tune13", true, false, false))
    }

    @Test
    fun `an app granted media control by the user is allowed`() {
        // Dynamic Island / game-booster apps with notification access, which
        // Media3 reports as untrusted under package visibility.
        assertTrue(isControllerAllowed("app.island", "khaled.hassan.tune13", false, false, false, mediaControlGranted = true))
    }

    @Test
    fun `an unknown third-party app is rejected`() {
        assertFalse(isControllerAllowed("com.example.malware", "khaled.hassan.tune13", false, false, false))
    }
}
