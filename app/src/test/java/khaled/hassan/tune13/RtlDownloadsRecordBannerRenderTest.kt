package khaled.hassan.tune13

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import khaled.hassan.tune13.ui.screens.DownloadRecordBanner
import khaled.hassan.tune13.ui.theme.ArtworkPalette
import khaled.hassan.tune13.ui.theme.rememberArtworkPalette
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The banner the Downloads page shows when it cannot read the record that names
 * the files on disk, drawn in Arabic on the page's own background.
 *
 * This is the card as the page draws it, not the whole page: what surrounds it
 * is the ordinary Downloads screen, and the card is the new thing on it. Both
 * forms are drawn, because the page shows the button only where it can act on
 * the answer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RtlDownloadsRecordBannerRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private fun render(name: String, action: Boolean) {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    val palette: ArtworkPalette = rememberArtworkPalette(null)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(palette.background)
                            .padding(top = 24.dp),
                    ) {
                        DownloadRecordBanner(
                            palette = palette,
                            onStartNewList = if (action) ({}) else null,
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, name).path)
    }

    @Test
    fun `the unreadable record banner with its way out, in Arabic`() {
        render("rtl-downloads-record-banner.png", action = true)
    }

    @Test
    fun `the unreadable record banner where the page cannot act, in Arabic`() {
        render("rtl-downloads-record-banner-no-action.png", action = false)
    }
}
