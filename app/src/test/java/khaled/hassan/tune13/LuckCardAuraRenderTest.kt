package khaled.hassan.tune13

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import khaled.hassan.tune13.ui.screens.LuckCard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The card's violet aura, on the side the mark is on, in both languages.
 *
 * He circled a violet cloud sitting in the empty half of the Arabic card. It is
 * the mark's own aura: the one light on the card that is not centred, placed at
 * 16% of the width so it sits behind the mark at the card's leading edge — which
 * is the left in English and the right in Arabic. Drawn from a raw width
 * fraction it stayed on the left in both, so in Arabic the glow was stranded on
 * the side with nothing on it.
 *
 * These are the pictures of that: the same card in English, where the light has
 * always been behind the mark, and in Arabic, where it now is.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LuckCardAuraRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private fun render(
        name: String,
        language: String,
        direction: LayoutDirection,
        light: Boolean = false,
    ) {
        Locale.setDefault(Locale.forLanguageTag(language))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MaterialTheme(colorScheme = if (light) lightColorScheme() else darkColorScheme()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(vertical = 24.dp),
                    ) {
                        LuckCard(onOpen = {}, breathingMark = true, softMark = true)
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_500)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, name).path)
    }

    @Test
    fun `the aura behind the mark, in Arabic`() {
        render("luck-card-aura-ar.png", "ar-EG", LayoutDirection.Rtl)
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun `the aura behind the mark, in English`() {
        render("luck-card-aura-en.png", "en-US", LayoutDirection.Ltr)
    }

    @Test
    fun `the aura behind the mark, in Arabic, light theme`() {
        render("luck-card-aura-ar-light.png", "ar-EG", LayoutDirection.Rtl, light = true)
    }
}
