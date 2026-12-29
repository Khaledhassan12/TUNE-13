package khaled.hassan.tune13

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.Locale
import khaled.hassan.tune13.data.settings.OutputPcmMode
import khaled.hassan.tune13.ui.screens.SegmentedControl
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The segmented control in Arabic, drawn on the JVM.
 *
 * This exists because a real defect shipped: in a right-to-left layout the
 * control showed one option and hid the rest, and the hidden segments could not
 * be tapped either. It was invisible to every test the project had, because
 * none of them ever laid the component out in Arabic.
 *
 * So this test does two things: it asserts that every option of every control is
 * actually on screen, and it writes the render to build/outputs/rtl-render so
 * there is an image to look at rather than a claim about one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RtlSegmentedControlRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun label(res: Int): String = context.getString(res)

    /** The three controls he photographed, with the labels their rows use. */
    private fun controls(): List<Pair<String, List<String>>> = listOf(
        "theme" to listOf(R.string.system, R.string.light, R.string.dark).map(::label),
        "player theme" to listOf(
            R.string.player_theme_default,
            R.string.player_theme_legacy,
            R.string.player_theme_simple,
        ).map(::label),
        "audio quality" to OutputPcmMode.entries.map(OutputPcmMode::label),
    )

    @Test
    fun `every option of every segmented control is on screen in Arabic`() {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        val controls = controls()
        val seen = StringBuilder()

        // The pill slides on a spring, so waiting for the composition to go
        // idle waits forever. Freeze the clock, compose, then step it forward
        // far enough that every animation has landed.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        controls.forEach { (title, options) ->
                            Text(title, Modifier.padding(top = 12.dp, bottom = 6.dp))
                            SegmentedControl(
                                options = options,
                                selectedIndex = options.lastIndex,
                                onSelect = {},
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        compose.mainClock.advanceTimeBy(2_000)

        controls.forEach { (title, options) ->
            seen.append(title).append(": ")
            options.forEach { option ->
                compose.onNodeWithText(option).assertIsDisplayed()
                seen.append(option).append(" | ")
            }
            seen.append('\n')
        }
        // Says in the log which catalogue answered, so a run that silently fell
        // back to English cannot pass for the Arabic render.
        println("RTL render, resolved labels:\n$seen")
        assertTrue(
            "the render did not resolve Arabic labels: $seen",
            seen.contains("داكن") || seen.contains("النظام") || seen.contains("فاتح"),
        )

        // Capturing needs a real frame, and a frozen clock never produces one:
        // the capture helper waits two seconds for a redraw that cannot happen.
        // Hand the clock back before the screenshot.
        compose.mainClock.autoAdvance = true
        compose.mainClock.advanceTimeByFrame()

        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        val png = File(dir, "rtl-segmented-controls.png")
        compose.onRoot().captureToImage().asAndroidBitmap()
            .compress(Bitmap.CompressFormat.PNG, 100, png.outputStream())
        println("RTL render written to ${png.absolutePath} (${png.length()} bytes)")
        assertTrue("the render is empty", png.length() > 1000)
    }
}
