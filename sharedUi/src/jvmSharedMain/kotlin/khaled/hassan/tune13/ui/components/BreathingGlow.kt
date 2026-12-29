package khaled.hassan.tune13.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The light that breathes behind a picture: one blurred circle, rising and
 * fading on two periods that never quite line up.
 *
 * Written for the Listen Together landing screen, where it is the whole of the
 * decoration behind the listener's own face, and shared from there so the luck
 * card's mark is lit by the same light rather than by a lookalike.
 *
 * It breathes on an offset pair of animations so the rise and the fade do not
 * turn over together, which is what a single looping scale reads as: a pulse
 * rather than something lit.
 *
 * [glowSize] is the circle itself, which is meant to be larger than the thing
 * it lights; [clipToBounds] cuts it back to [modifier]'s own box for a caller
 * that cannot let it spill — a card's corner, an icon's edge.
 */
@Composable
fun BreathingGlow(
    glow: Color,
    modifier: Modifier = Modifier,
    glowSize: Dp? = null,
    spreadFrom: Float = 0.92f,
    spreadTo: Float = 1.14f,
    alphaFrom: Float = 0.35f,
    alphaTo: Float = 0.6f,
    /** Null draws the gradient alone: no blur pass, and so no edge to cut. */
    blur: Dp? = 28.dp,
    clipToBounds: Boolean = false,
) {
    val breathe = rememberInfiniteTransition(label = "breathingGlow")
    val spread by breathe.animateFloat(
        initialValue = spreadFrom,
        targetValue = spreadTo,
        animationSpec = infiniteRepeatable(
            animation = tween(2_600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathingGlowSpread",
    )
    val intensity by breathe.animateFloat(
        initialValue = alphaFrom,
        targetValue = alphaTo,
        animationSpec = infiniteRepeatable(
            // Deliberately not the spread's period: equal periods make the
            // brightest frame always the widest one, which reads as one object
            // throbbing instead of light moving.
            animation = tween(3_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathingGlowIntensity",
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val circle = Modifier
            .then(if (glowSize != null) Modifier.size(glowSize) else Modifier.fillMaxSize())
            .scale(spread)
            .then(if (blur != null) Modifier.blur(blur, BlurredEdgeTreatment.Unbounded) else Modifier)
            // Blurred as well as faded to transparent: a radial gradient alone
            // bands visibly on a dark background at this size.
            //
            // Unbounded, which is the whole point: the default edge treatment
            // clips the blur to the layout rectangle, so a glow that grows past
            // its own box gets a straight edge sliced across it — a round light
            // inside a visible square, breathing in and out of its own corners.
            // A caller that cannot have it spill clips the whole thing instead.
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glow.copy(alpha = intensity),
                        glow.copy(alpha = intensity * 0.35f),
                        Color.Transparent,
                    ),
                ),
                shape = CircleShape,
            )
        Box(modifier = if (clipToBounds) Modifier.fillMaxSize().clip(CircleShape) else Modifier.fillMaxSize()) {
            Box(circle)
        }
    }
}
