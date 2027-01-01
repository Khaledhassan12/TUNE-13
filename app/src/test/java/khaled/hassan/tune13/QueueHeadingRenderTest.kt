package khaled.hassan.tune13

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import khaled.hassan.tune13.ui.player.QueueHeadingsForRender
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The queue's headings, photographed from the composables the queue itself uses.
 *
 * What this is evidence for, and nothing else: where the "Continue playing" line and the
 * album it belongs to sit, and where the actions sit relative to them - the geometry of the
 * fixed action line. It is not evidence for anything that needs a GPU or a real clip: the
 * glass, the blur and the live mesh do not render here, and a picture from this test must
 * never be read as one of those.
 *
 * Both headings are drawn with `reduceAnimation = true`, so every element is in its resting
 * place and the picture is the same on every run.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class QueueHeadingRenderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the queue headings, drawn by the queue itself`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                QueueHeadingsForRender(Modifier.fillMaxSize())
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        val dir = File("build/outputs/queue-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, "queue-headings.png").path)
    }
}
