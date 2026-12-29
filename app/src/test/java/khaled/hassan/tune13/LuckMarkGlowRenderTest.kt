package khaled.hassan.tune13

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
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
 * The luck card's mark, lit the new way and the old way, side by side.
 *
 * He asked for the light that breathes behind the account picture on the Listen
 * Together page to sit behind this mark instead, smaller and cut to the icon so
 * nothing spills past it. One picture of each, drawn by the card itself, so the
 * size can be judged before anything ships.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LuckMarkGlowRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private fun render(
        name: String,
        breathingMark: Boolean,
        tightMark: Boolean = false,
        softMark: Boolean = false,
    ) {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(vertical = 24.dp),
                    ) {
                        LuckCard(
                            onOpen = {},
                            breathingMark = breathingMark,
                            tightMark = tightMark,
                            softMark = softMark,
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_500)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, name).path)
    }

    @Test
    fun `the mark with the Listen Together glow behind it`() {
        render("luck-mark-glow.png", breathingMark = true)
    }

    @Test
    fun `the mark as it was before, for comparison`() {
        render("luck-mark-before.png", breathingMark = false)
    }

    @Test
    fun `the mark with the light held inside its own bounds`() {
        render("luck-mark-tight.png", breathingMark = true, tightMark = true)
    }

    /**
     * The tight light with no blur and no clip: the gradient fades to nothing
     * inside the mark's box, so there is no cut edge on one side and no smear
     * on the other.
     */
    @Test
    fun `the mark with the soft tight light`() {
        render("luck-mark-soft.png", breathingMark = true, softMark = true)
    }
}
