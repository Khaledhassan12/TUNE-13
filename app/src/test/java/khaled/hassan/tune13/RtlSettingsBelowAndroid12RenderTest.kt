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
import khaled.hassan.tune13.ui.screens.SettingsCategory
import khaled.hassan.tune13.ui.screens.SettingsScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The appearance page on a phone that cannot do Liquid Glass at all: Android 11.
 *
 * His rule is that nothing is hidden, so the glass rows must still be there,
 * dimmed, with one line saying why - not absent, which is what this page did
 * before. This is the same page the other render draws, on the other side of the
 * Android 12 line.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RtlSettingsBelowAndroid12RenderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the appearance page on Android 11 still shows the glass rows, dimmed`() {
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
                        section = SettingsCategory.APPEARANCE,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, "rtl-settings-appearance-android11.png").path)
    }
}
