package khaled.hassan.tune13

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.ui.screens.SettingsCategory
import khaled.hassan.tune13.ui.screens.SettingsScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The settings pages he photographed, drawn in Arabic.
 *
 * The component test next to this one proves the segmented control itself; this
 * one proves the screens it lives on, because that is what he looked at and
 * that is what he will look at again.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RtlSettingsRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private fun renderPage(section: SettingsCategory?, file: String) {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    SettingsScreen(
                        windowWidth = 411.dp,
                        signedIn = false,
                        account = null,
                        onSignIn = {},
                        onSignOut = {},
                        onAccountScrobbling = {},
                        onEqualizer = {},
                        onOpenReplay = {},
                        onDriveBackup = {},
                        onLyricsSources = {},
                        onCustomizeHome = {},
                        onTranslationLanguage = {},
                        onSources = {},
                        onListenTogether = {},
                        onWearOs = {},
                        onConnect = {},
                        onSpotifyCanvasAuth = {},
                        onAppLanguage = {},
                        onEditSignatureApi = {},
                        onEditProxy = {},
                        onOpenKhaLedHassan = {},
                        onCheckUpdates = {},
                        onConfirmBitPerfect = {},
                        onConfirmFixedVolume = {},
                        contentPadding = PaddingValues(0.dp),
                        section = section,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, file).path)
    }

    @Test
    fun `the appearance page renders in Arabic`() {
        renderPage(SettingsCategory.APPEARANCE, "rtl-settings-appearance.png")
    }

    @Test
    fun `the playback page renders in Arabic`() {
        renderPage(SettingsCategory.PLAYBACK, "rtl-settings-playback.png")
    }

    @Test
    fun `the language page renders in Arabic`() {
        renderPage(SettingsCategory.LANGUAGE, "rtl-settings-language.png")
    }
}
