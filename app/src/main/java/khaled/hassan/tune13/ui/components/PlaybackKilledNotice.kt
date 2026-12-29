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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.playback.background.BackgroundAccess
import khaled.hassan.tune13.ui.icons.SfIcons
import kotlinx.coroutines.delay

/** How long the line stays before it takes itself away, like the bar's other notices. */
private const val NOTICE_LIFETIME_MS = 12_000L

/**
 * The line above the bar that says why the music stopped last time, and where to stop it
 * happening again.
 *
 * The phone that closes the app in the background does it silently: the music stops, the
 * notification disappears, and nothing on the screen ever explains it. [PlaybackRecovery] picks
 * the queue up again on the next launch, and this is the one sentence that says what happened —
 * once, ever, because a line that returns every launch is a line that nags about a setting the
 * listener has already read. Tapping it opens the phone's own page for background use, which is
 * the row in Settings under a plainer name.
 */
object PlaybackKilledNotice {
    var asking by mutableStateOf(false)
}

@Composable
fun PlaybackKilledNoticeHost(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val asking = PlaybackKilledNotice.asking

    LaunchedEffect(asking) {
        if (!asking) return@LaunchedEffect
        delay(NOTICE_LIFETIME_MS)
        PlaybackKilledNotice.asking = false
    }

    AnimatedContent(
        targetState = asking,
        transitionSpec = {
            if (reduceAnimation) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn() + slideInVertically { height -> height / 2 }) togetherWith
                    (fadeOut() + slideOutVertically { height -> height / 2 })
            }
        },
        label = "playbackKilledNotice",
        modifier = modifier.fillMaxWidth(),
    ) { shown ->
        if (shown) {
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
                            PlaybackKilledNotice.asking = false
                            BackgroundAccess.openNextMissing(context)
                        }
                        .padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.playback_killed_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 14.dp),
                    )
                    IconButton(
                        onClick = { PlaybackKilledNotice.asking = false },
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
