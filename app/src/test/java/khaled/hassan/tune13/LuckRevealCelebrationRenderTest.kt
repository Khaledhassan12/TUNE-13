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
 * thrown for it, caught at three moments of each of the five moods.
 *
 * One picture of a burst is not enough to judge it: a spray that looks thin in
 * the frame it was caught may have been at its thinnest, and one that looks
 * full may be caught at the only instant it ever is. So each variant is drawn
 * three times — as it hits, at its peak, and as it settles — and the fifteen
 * are looked at together.
 *
 * The clock is run past the entrance and the whole spin, then stopped at each
 * of those moments, which is when the pieces are in the air and the card has
 * come to rest.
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

    private fun capture(name: String, extraMs: Long, treatment: Int) {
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
                            revealTreatment = treatment,
                            haze = null,
                        )
                    }
                }
            }
        }
        // The entrance, then the whole spin, then this moment of the celebration.
        compose.mainClock.advanceTimeBy(31_000 + extraMs)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, name).path)
    }

    // Eclipse: waits 650ms, lives 2.6s of visible pieces.
    @Test
    fun `eclipse - as it hits`() = capture("luck-reveal-eclipse-hit.png", 800, 0)

    @Test
    fun `eclipse - at its peak`() = capture("luck-reveal-eclipse-peak.png", 1_400, 0)

    @Test
    fun `eclipse - as it settles`() = capture("luck-reveal-eclipse-settle.png", 2_800, 0)

    // Fracture: no wait, empties in 180ms, lives 5s.
    @Test
    fun `fracture - as it hits`() = capture("luck-reveal-fracture-hit.png", 300, 1)

    @Test
    fun `fracture - at its peak`() = capture("luck-reveal-fracture-peak.png", 1_200, 1)

    @Test
    fun `fracture - as it settles`() = capture("luck-reveal-fracture-settle.png", 2_700, 1)

    // Veil: waits 200ms, empties over 900ms, lives 7.6s.
    @Test
    fun `veil - as it hits`() = capture("luck-reveal-veil-hit.png", 600, 2)

    @Test
    fun `veil - at its peak`() = capture("luck-reveal-veil-peak.png", 1_500, 2)

    @Test
    fun `veil - as it settles`() = capture("luck-reveal-veil-settle.png", 2_900, 2)

    // Ember: waits 320ms, empties over 550ms, lives 7s.
    @Test
    fun `ember - as it hits`() = capture("luck-reveal-ember-hit.png", 600, 3)

    @Test
    fun `ember - at its peak`() = capture("luck-reveal-ember-peak.png", 1_300, 3)

    @Test
    fun `ember - as it settles`() = capture("luck-reveal-ember-settle.png", 2_800, 3)

    // Shards: waits 120ms, empties in 140ms, lives 4.2s.
    @Test
    fun `shards - as it hits`() = capture("luck-reveal-shards-hit.png", 250, 4)

    @Test
    fun `shards - at its peak`() = capture("luck-reveal-shards-peak.png", 1_100, 4)

    @Test
    fun `shards - as it settles`() = capture("luck-reveal-shards-settle.png", 2_600, 4)
}
