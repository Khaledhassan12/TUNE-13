package khaled.hassan.tune13.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.settings.MaximumPerformance
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules
import khaled.hassan.tune13.ui.components.IosSwitch
import khaled.hassan.tune13.ui.icons.SfIcons

/**
 * Everything [MaximumPerformanceRow] draws, gathered from the engine's state by the page
 * rather than by the row. Keeping the device out of the row is what lets its three states be
 * drawn in a test on a machine that is neither weak nor able.
 */
internal data class MaximumPerformanceUi(
    /** False on a phone that carries everything: the switch is shown, dimmed, and will not move. */
    val eligible: Boolean,
    /** Why it will not move; the engine always names one when it refuses. */
    val reason: MaximumPerformanceRules.Eligibility.Reason? = null,
    /** Whether the switch is on. */
    val on: Boolean = false,
    /** The sentence under the switch after it has run. */
    val note: MaximumPerformanceRules.Note? = null,
    /** How many settings it changed, counted the way the listener counts them. */
    val count: Int = 0,
    /** True for the rest of the visit once the switch has been turned off again. */
    val justReverted: Boolean = false,
)

/**
 * Maximum Performance, as a row in Settings → Performance.
 *
 * One switch, and under it the truth about what it did: how many settings it changed, or why
 * it left the refresh rate alone, or that nothing needed changing. On a phone that carries
 * everything the switch stays where it is, dimmed, with the reason under it in full strength,
 * because a setting that will not move should say why rather than disappear.
 *
 * Turning it off puts back exactly what it changed, and the row says so, because a switch that
 * silently rearranges the app is the thing this row exists to avoid.
 */
@Composable
internal fun MaximumPerformanceRow(
    state: MaximumPerformanceUi,
    title: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Column {
        SettingsRow(
            icon = SfIcons.Performance,
            title = title,
            // The reason takes the line under the row instead of the subtitle: the control is
            // what is dimmed, not the sentence explaining why it will not move.
            subtitle = when {
                !state.eligible -> null
                state.on -> noteText(state.note, state.count)
                state.justReverted -> stringResource(R.string.maximum_performance_reverted)
                else -> stringResource(R.string.maximum_performance_subtitle)
            },
            enabled = state.eligible,
            trailing = {
                IosSwitch(
                    checked = state.on,
                    onCheckedChange = onCheckedChange,
                    enabled = state.eligible,
                )
            },
            onClick = if (state.eligible) {
                ({ onCheckedChange(!state.on) })
            } else {
                null
            },
        )
        if (!state.eligible) {
            SettingsNoteRow(reasonText(state.reason))
        }
    }
}

/** Why the switch will not move, in his words: the phone carries the app already. */
@Composable
private fun reasonText(reason: MaximumPerformanceRules.Eligibility.Reason?): String = when (reason) {
    MaximumPerformanceRules.Eligibility.Reason.DEVICE_HANDLES_IT ->
        stringResource(R.string.max_perf_reason_capable, stringResource(R.string.app_name))
    // A refusal without a sentence would be a switch that explains nothing, so the one reason
    // that exists reads the same here as it does there.
    null -> stringResource(R.string.max_perf_reason_capable, stringResource(R.string.app_name))
}

/** The line under the switch once it has run, in the sentence the engine chose. */
@Composable
private fun noteText(note: MaximumPerformanceRules.Note?, count: Int): String = when (note) {
    MaximumPerformanceRules.Note.UNKNOWN -> stringResource(R.string.max_perf_note_unknown)
    MaximumPerformanceRules.Note.MEMORY_LIMITED -> stringResource(R.string.max_perf_note_memory)
    MaximumPerformanceRules.Note.BATTERY_SAVER -> stringResource(R.string.max_perf_note_battery)
    MaximumPerformanceRules.Note.TOO_HOT -> stringResource(R.string.max_perf_note_hot)
    MaximumPerformanceRules.Note.LOW_STORAGE -> stringResource(R.string.max_perf_note_storage)
    MaximumPerformanceRules.Note.NOTHING -> stringResource(R.string.max_perf_note_nothing)
    MaximumPerformanceRules.Note.APPLIED -> stringResource(R.string.max_perf_note_applied, count)
    null -> stringResource(R.string.maximum_performance_subtitle)
}

/**
 * The row wired to the engine, as the Performance page draws it.
 *
 * The switch goes through [MaximumPerformance] and never through an [AppSettings] setter: the
 * engine writes the whole batch itself and pushes the values into the settings flows, and a
 * setter beside it would write twice and record the change as the listener's own.
 */
@Composable
internal fun MaximumPerformanceSettingsRow() {
    // The engine reads the phone lazily now, so the row asks for its verdict the
    // first time the group is drawn rather than waiting for a tap: on a phone
    // that carries everything, the dimmed switch and its reason have to be right
    // before anybody touches anything.
    LaunchedEffect(Unit) { MaximumPerformance.refresh() }
    val engine by MaximumPerformance.state.collectAsStateWithLifecycle()
    var justReverted by rememberSaveable { mutableStateOf(false) }

    MaximumPerformanceRow(
        state = MaximumPerformanceUi(
            eligible = engine.eligibility.eligible,
            reason = engine.eligibility.reason,
            on = engine.on,
            note = engine.note,
            count = engine.count,
            justReverted = justReverted,
        ),
        title = stringResource(R.string.maximum_performance),
        onCheckedChange = { wanted ->
            if (wanted) {
                MaximumPerformance.enable()
                justReverted = false
            } else {
                MaximumPerformance.disable()
                justReverted = true
            }
        },
    )
}

/**
 * A row's own line, plus one saying the app set it rather than the person reading it. Null
 * where it did not, so the row reads exactly as it always has.
 *
 * The same shape as the line [SettingsSheet] already draws under the effects the app turns off
 * for a phone by itself: one sentence more, at the smaller size, saying who made the change.
 * [MaximumPerformance.owns] answers it, so a value somebody has changed since stops wearing the
 * line the moment they change it.
 */
@Composable
internal fun performanceSubtitle(
    subtitle: String,
    setByPerformance: Boolean,
): (@Composable () -> Unit)? = if (!setByPerformance) {
    null
} else {
    {
        Column {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.max_perf_owner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
