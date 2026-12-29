package khaled.hassan.tune13

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import khaled.hassan.tune13.ui.replay.formatDay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The two lines from the Replay year story he photographed, in Arabic.
 *
 * The whole slide needs a year of listening behind it, so this renders the two
 * lines themselves, built from the app's own strings and its own date
 * formatter - which is where both defects were.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RtlReplayTextRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `the year opener and the biggest day line in Arabic`() {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        val opener = context.getString(R.string.replay_year_opener_start) + " 2026 " +
            context.getString(R.string.replay_year_opener_end)
        val busiest = context.getString(R.string.replay_year_busiest_start)
        val day = formatDay("2026-12-19T00:00:00", Locale.forLanguageTag("ar-EG"))
        val minutes = context.getString(R.string.replay_year_busiest_minutes, "296")

        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Column(
                        Modifier.fillMaxWidth().background(Color(0xFF1B1023)).padding(24.dp),
                    ) {
                        Text(opener, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(busiest, fontSize = 22.sp, color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.padding(top = 28.dp))
                        Text(day, fontSize = 52.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE0A6FF))
                        Text(minutes, fontSize = 18.sp, color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.padding(top = 18.dp))
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, "rtl-replay-lines.png").path)
    }
}
