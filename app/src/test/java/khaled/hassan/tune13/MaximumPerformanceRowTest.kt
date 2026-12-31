package khaled.hassan.tune13

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules
import khaled.hassan.tune13.ui.screens.MaximumPerformanceRow
import khaled.hassan.tune13.ui.screens.MaximumPerformanceUi
import khaled.hassan.tune13.ui.screens.SettingsGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The row's own behaviour, without the engine behind it: a phone that cannot
 * have the switch is told why and cannot move it, a phone that can moves it,
 * and a phone the switch has already set says how much it changed.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class MaximumPerformanceRowTest {

    @get:Rule
    val compose = createComposeRule()

    private fun draw(state: MaximumPerformanceUi, onCheckedChange: (Boolean) -> Unit = {}) {
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                SettingsGroup {
                    MaximumPerformanceRow(
                        state = state,
                        title = "Maximum Performance",
                        onCheckedChange = onCheckedChange,
                    )
                }
            }
        }
    }

    @Test
    fun aPhoneThatCarriesEverythingCannotTurnItOnAndIsToldWhy() {
        var asked: Boolean? = null
        draw(MaximumPerformanceUi(
                eligible = false,
                reason = MaximumPerformanceRules.Eligibility.Reason.DEVICE_HANDLES_IT,
            )) { asked = it }

        compose.onNodeWithText("Maximum Performance").performClick()

        assertNull("a switch that cannot move must not ask for anything", asked)
        compose
            .onNodeWithText("does not need Maximum Performance", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun tappingTheRowTurnsItOn() {
        var asked: Boolean? = null
        draw(MaximumPerformanceUi(eligible = true, on = false)) { asked = it }

        compose.onNodeWithText("Maximum Performance").performClick()

        assertEquals(true, asked)
    }

    @Test
    fun onceOnItSaysHowMuchItChanged() {
        draw(MaximumPerformanceUi(
            eligible = true,
            on = true,
            note = MaximumPerformanceRules.Note.APPLIED,
            count = 6,
        ))

        compose
            .onNodeWithText("6 of the settings changed", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun withNothingToChangeItSaysSo() {
        draw(MaximumPerformanceUi(
            eligible = true,
            on = true,
            note = MaximumPerformanceRules.Note.NOTHING,
        ))

        compose
            .onNodeWithText("Nothing needed changing", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun turningItOffSaysEverythingWentBack() {
        draw(MaximumPerformanceUi(eligible = true, on = false, justReverted = true))

        compose
            .onNodeWithText("back the way it was", substring = true)
            .assertIsDisplayed()
    }
}
