package khaled.hassan.tune13

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import khaled.hassan.tune13.data.luck.LuckCandidate
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckPick
import khaled.hassan.tune13.data.luck.LuckReason
import khaled.hassan.tune13.ui.components.LuckReveal
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The ceremony at the moment the pick lands, with the year story's celebration
 * thrown for it.
 *
 * The clock is run past the entrance and the whole spin, then stopped a beat
 * into the celebration, which is when the pieces are in the air and the card
 * has come to rest.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LuckRevealCelebrationRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private val pick = LuckPick(
        candidate = LuckCandidate(
            kind = LuckKind.SONG,
            id = "one",
            title = "دبل زوكش",
            subtitle = "خالو",
        ),
        reason = LuckReason.OFTEN,
    )

    private fun render(name: String, extraMs: Long) {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        LuckReveal(
                            pick = pick,
                            onDismiss = {},
                            onPlay = {},
                            onAnother = {},
                            seed = 7,
                            haze = null,
                        )
                    }
                }
            }
        }
        // The entrance, then the whole spin, then a beat of the celebration.
        compose.mainClock.advanceTimeBy(31_000 + extraMs)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, name).path)
    }

    @Test
    fun `the landed card with the celebration in the air`() {
        render("luck-reveal-celebration.png", extraMs = 700)
    }

    @Test
    fun `the celebration a moment later, on its way down`() {
        render("luck-reveal-celebration-later.png", extraMs = 1_500)
    }
}
