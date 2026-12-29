package khaled.hassan.tune13.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import khaled.hassan.tune13.ui.rememberLiveBackground
import khaled.hassan.tune13.ui.rememberReduceMotion

/** One breath, out and gone: four seconds, which is slow enough to read as breathing. */
private const val BREATH_MS = 4_000

/** How far past the mark the ring travels, as a share of the mark's own size. */
private const val BREATH_REACH = 0.22f

/** The faintest it ever is, at the far end of the breath. */
private const val BREATH_ALPHA = 0.16f

/**
 * A soft ring breathing out from the app's mark while something is playing.
 *
 * The only continuous animation in this set, so it is also the one that has to
 * be able to disappear completely: with "Reduce animation" on, with Live
 * background off, or with nothing playing, this is the modifier it was handed —
 * no transition, no draw, no frames.
 */
@Composable
internal fun Modifier.headerBreath(playing: Boolean): Modifier {
    val reduceMotion = rememberReduceMotion()
    val liveBackground = rememberLiveBackground()
    if (!playing || reduceMotion || !liveBackground) return this
    val colour = MaterialTheme.colorScheme.primary
    val breath = rememberInfiniteTransition(label = "header-breath")
    val phase by breath.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = BREATH_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "header-breath-phase",
    )
    return drawBehind {
        // Drawn behind the mark and past its bounds, so it reads as light coming
        // out from under it rather than as a border on it.
        drawCircle(
            color = colour,
            radius = size.minDimension * (0.5f + BREATH_REACH * phase),
            alpha = (1f - phase) * BREATH_ALPHA,
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}
