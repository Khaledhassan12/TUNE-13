package khaled.hassan.tune13

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules
import khaled.hassan.tune13.ui.screens.MaximumPerformanceRow
import khaled.hassan.tune13.ui.screens.MaximumPerformanceUi
import khaled.hassan.tune13.ui.screens.SettingsGroup
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Maximum Performance row in the three states it can be in, drawn from the
 * real composable inside a real settings card.
 *
 * He asked to see the row before it ships, and the state that matters most is
 * the one he will not see on a phone that carries everything: the switch shown,
 * dimmed, and unable to move, with the reason under it. Drawing that state on a
 * machine that is neither weak nor able is the point of hoisting the state out
 * of the row — the pictures are of the row itself, not a mock-up of it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class MaximumPerformanceRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private fun render(file: String, state: MaximumPerformanceUi, rtl: Boolean = false) {
        if (rtl) Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    SettingsGroup {
                        MaximumPerformanceRow(
                            state = state,
                            title = if (rtl) "الأداء الأقصى" else "Maximum Performance",
                            onCheckedChange = {},
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        val dir = File("build/outputs/maximum-performance-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, file).path)
    }

    /** A phone that needs it, switch off: the row as it reads before anything is set. */
    @Test
    fun off() = render(
        "mp-1-off.png",
        MaximumPerformanceUi(eligible = true, on = false),
    )

    /** The same phone after the switch went on: the count of what it changed. */
    @Test
    fun on() = render(
        "mp-2-on.png",
        MaximumPerformanceUi(
            eligible = true,
            on = true,
            note = MaximumPerformanceRules.Note.APPLIED,
            count = 6,
        ),
    )

    /** A phone that carries everything: the switch is there, dimmed, and says why. */
    @Test
    fun notEligible() = render(
        "mp-3-not-eligible.png",
        MaximumPerformanceUi(
            eligible = false,
            reason = MaximumPerformanceRules.Eligibility.Reason.DEVICE_HANDLES_IT,
        ),
    )

    /** The same three, in the language he reads. */
    @Test
    @Config(qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
    fun onInArabic() = render(
        "mp-4-on-ar.png",
        MaximumPerformanceUi(
            eligible = true,
            on = true,
            note = MaximumPerformanceRules.Note.APPLIED,
            count = 6,
        ),
        rtl = true,
    )

    @Test
    @Config(qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
    fun notEligibleInArabic() = render(
        "mp-5-not-eligible-ar.png",
        MaximumPerformanceUi(
            eligible = false,
            reason = MaximumPerformanceRules.Eligibility.Reason.DEVICE_HANDLES_IT,
        ),
        rtl = true,
    )
}
