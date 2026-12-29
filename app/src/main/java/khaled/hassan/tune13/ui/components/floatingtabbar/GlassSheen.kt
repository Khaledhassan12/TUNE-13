package khaled.hassan.tune13.ui.components.floatingtabbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** How long the light takes to cross the bar, and how wide the band is as it goes. */
private const val SHEEN_MS = 220
private const val SHEEN_WIDTH_FRACTION = 0.45f

/** The brightest the band gets over the glass: a reflection, not a flash. */
private const val SHEEN_ALPHA = 0.10f

private val SHEEN_EDGE = Color.White.copy(alpha = 0f)
private val SHEEN_PEAK = Color.White.copy(alpha = SHEEN_ALPHA)

/**
 * One pass of light across the glass bar, on the tap that changes tab.
 *
 * The band starts past the leading edge and leaves past the trailing one, so
 * what is seen is a reflection travelling over the bar rather than the bar
 * lighting up. It runs once per selection and then stops dead: at rest the
 * band is off the end of the bar and nothing is animating, so an idle bar asks
 * for no frames at all, and with the motion switch off it is never started.
 */
@Composable
internal fun GlassSheen(
    selection: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val travel = remember { Animatable(1f) }
    LaunchedEffect(selection, enabled) {
        if (!enabled || selection < 0) return@LaunchedEffect
        travel.snapTo(0f)
        travel.animateTo(1f, tween(durationMillis = SHEEN_MS, easing = LinearEasing))
    }
    Canvas(modifier = modifier) {
        val progress = travel.value
        // At rest the band has left the bar: nothing is drawn, and nothing is
        // invalidated until the next selection.
        if (progress >= 1f) return@Canvas
        val band = size.width * SHEEN_WIDTH_FRACTION
        val centre = -band + progress * (size.width + band * 2f)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(SHEEN_EDGE, SHEEN_PEAK, SHEEN_EDGE),
                startX = centre - band / 2f,
                endX = centre + band / 2f,
            ),
        )
    }
}
