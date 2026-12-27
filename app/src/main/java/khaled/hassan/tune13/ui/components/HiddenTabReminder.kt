package khaled.hassan.tune13.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.data.settings.nextHiddenTabReminder
import khaled.hassan.tune13.ui.icons.SfIcons
import khaled.hassan.tune13.ui.navigation.BOTTOM_TAB_SPECS
import kotlinx.coroutines.delay

/** How long the strip stays before it takes itself away, like the queue's own notice. */
private const val REMINDER_LIFETIME_MS = 12_000L

/** A beat after the page is up, so the line does not land on top of the launch. */
private const val REMINDER_GRACE_MS = 2_000L

/**
 * The line above the bar that says a tab somebody switched off is still there.
 *
 * Switching a tab off is silent, and nothing else in the app ever mentions that
 * page again — so the Radio or Library that was parked on purpose is the one
 * that cannot be found months later. This names it once the tab has been gone
 * a week, spaces any second mention a month out, and stops after two: the
 * rules, and why, are in [khaled.hassan.tune13.data.settings.HiddenTabReminder].
 *
 * Tapping it opens Settings' own Bottom bar page, which is where the switch is;
 * the close button ends the reminders for that tab for good. One tab per run of
 * the app, at most, and it draws itself in the same strip, in the same
 * charcoal, as the queue's notices.
 *
 * [shown] is the app saying the page under the bar is one of the tabs at rest:
 * not a Settings page, a release page or the player, where a reminder about the
 * bar would be answering a question nobody asked.
 */
@Composable
fun HiddenTabReminderHost(
    shown: Boolean,
    onOpenTabBar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hidden by AppSettings.hiddenTabs.collectAsStateWithLifecycle()
    val records by AppSettings.hiddenTabRecords.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    var reminding by remember { mutableStateOf<String?>(null) }
    // One mention per run of the app: two in one sitting reads as nagging, and
    // the spacing rules are measured in weeks, not in visits.
    var mentionedThisRun by remember { mutableStateOf(false) }

    LaunchedEffect(shown, hidden, records) {
        if (!shown || mentionedThisRun) return@LaunchedEffect
        delay(REMINDER_GRACE_MS)
        val tab = nextHiddenTabReminder(hidden, records, System.currentTimeMillis())
            ?: return@LaunchedEffect
        mentionedThisRun = true
        reminding = tab
        AppSettings.noteTabReminderShown(tab)
    }

    LaunchedEffect(reminding, hidden) {
        val tab = reminding ?: return@LaunchedEffect
        // Put back on the bar while the line was up: nothing left to remind.
        if (tab !in hidden) {
            reminding = null
            return@LaunchedEffect
        }
        delay(REMINDER_LIFETIME_MS)
        if (reminding == tab) reminding = null
    }

    val spec = reminding?.let { tab -> BOTTOM_TAB_SPECS.firstOrNull { it.key == tab } }

    AnimatedContent(
        targetState = spec,
        transitionSpec = {
            if (reduceAnimation) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn() + slideInVertically { height -> height / 2 }) togetherWith
                    (fadeOut() + slideOutVertically { height -> height / 2 })
            }
        },
        contentKey = { it?.key },
        label = "hiddenTabReminder",
        modifier = modifier.fillMaxWidth(),
    ) { current ->
        if (current != null) {
            val message = stringResource(R.string.tab_reminder_off_bar, stringResource(current.label))
            Surface(
                color = Color(0xFF282828),
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(
                    modifier = Modifier
                        .clickable {
                            reminding = null
                            onOpenTabBar()
                        }
                        .padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 14.dp),
                    )
                    IconButton(
                        onClick = {
                            AppSettings.dismissTabReminder(current.key)
                            reminding = null
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            SfIcons.Close,
                            contentDescription = stringResource(R.string.tab_reminder_dismiss),
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
