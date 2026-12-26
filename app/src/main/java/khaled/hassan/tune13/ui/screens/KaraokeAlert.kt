package khaled.hassan.tune13.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.playback.karaoke.KaraokeDevice
import khaled.hassan.tune13.ui.components.ConfirmationAlert
import dev.chrisbanes.haze.HazeState

/**
 * Settings' question before Karaoke (beta) goes on: Automix stops, the phone may run hot,
 * and a slower phone may not manage it. Raised from Settings, drawn at the app's root where
 * the frosted alerts are; an object rather than state in the root composable, which is as
 * large as the JVM lets a method be.
 */
object KaraokeAlert {
    var asking by mutableStateOf(false)
}

@Composable
fun KaraokeAlertHost(hazeState: HazeState) {
    if (!KaraokeAlert.asking) return
    ConfirmationAlert(
        hazeState = hazeState,
        title = stringResource(R.string.karaoke_enable_title),
        description = stringResource(R.string.karaoke_enable_warning),
        confirmLabel = stringResource(R.string.karaoke_enable),
        onConfirm = {
            KaraokeAlert.asking = false
            AppSettings.setKaraokeFeature(true)
        },
        onDismiss = { KaraokeAlert.asking = false },
    )
}

/**
 * The question before Karaoke runs the four stems on a phone its checks turned down: what it
 * costs, said once, in the words of the thing that costs it. Asked from the switch under the
 * Karaoke row and drawn at the root, the way the row's own question is.
 */
object KaraokeForceAlert {
    var asking by mutableStateOf(false)
}

@Composable
fun KaraokeForceAlertHost(hazeState: HazeState) {
    if (!KaraokeForceAlert.asking) return
    ConfirmationAlert(
        hazeState = hazeState,
        title = stringResource(R.string.karaoke_force_title),
        description = stringResource(R.string.karaoke_force_warning),
        confirmLabel = stringResource(R.string.karaoke_force_action),
        onConfirm = {
            KaraokeForceAlert.asking = false
            KaraokeDevice.sawForceWarning()
            KaraokeDevice.setForceStems(true)
        },
        // Declined or accepted, it has been said: the row stays, so he can change his mind
        // without being told the same thing again.
        onDismiss = {
            KaraokeForceAlert.asking = false
            KaraokeDevice.sawForceWarning()
        },
    )
}
