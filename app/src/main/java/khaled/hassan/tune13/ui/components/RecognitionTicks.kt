package khaled.hassan.tune13.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.data.settings.AppSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The listening ring: a circle of radial ticks that fill as the take grows,
 * with the take's own progress in the middle.
 *
 * It draws nothing that is not true. [progress] is how much of the twelve
 * seconds the microphone has actually handed over, so the fill and the
 * percentage are the take itself rather than a loop that happens to last as
 * long; [level] is the room's loudness, which lengthens the lit ticks, so the
 * ring answers a voice instead of ticking away beside one. Only the searching
 * state has no progress to show — the answer is not the app's to schedule — and
 * that is the one place a travelling window of ticks stands in for it, which is
 * the honest picture of waiting.
 *
 * Drawn with a handful of lines per tick and no blur, so a full ring costs one
 * canvas pass a frame: it holds its frame rate on a mid-range phone, and it
 * stops entirely when the sheet leaves the composition.
 */
@Composable
fun RecognitionTicks(
    progress: Float,
    level: Float,
    searching: Boolean,
    label: String,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    // The microphone reports about ten times a second; both of these are what
    // turn those steps into a moving ring.
    val fill by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            tween(durationMillis = 260, easing = LinearEasing)
        },
        label = "recognition-fill",
    )
    val live by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.8f)
        },
        label = "recognition-live",
    )
    val transition = rememberInfiniteTransition(label = "recognition-ticks")
    val travel = if (searching && !reduceMotion) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
            ),
            label = "recognition-travel",
        ).value
    } else {
        0f
    }
    val accent = MaterialTheme.colorScheme.primary
    val lit = recognitionLitTicks(fill, TICK_COUNT)
    val head = travel * TICK_COUNT

    Box(modifier = modifier.size(RING_SIZE), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val outer = size.minDimension / 2f * 0.96f
            val short = outer * 0.13f
            val long = outer * 0.29f
            val width = (outer * 0.042f).coerceAtLeast(1.4f)
            for (index in 0 until TICK_COUNT) {
                // How lit this tick is: a hard edge for the take's own fill,
                // with the last tick easing in so the head does not jump, and a
                // tail behind the travelling head while searching.
                val heat = if (searching) {
                    val behind = (head - index + TICK_COUNT) % TICK_COUNT
                    (1f - behind / SEARCH_TAIL_TICKS).coerceIn(0f, 1f)
                } else {
                    (lit - index).toFloat().coerceIn(0f, 1f)
                }
                val angle = (-90f + index * 360f / TICK_COUNT) * DEGREES
                val direction = Offset(cos(angle), sin(angle))
                val length = short + (long - short) * (0.30f + 0.70f * live) * (0.30f + 0.70f * heat)
                drawLine(
                    color = if (heat > 0f) {
                        lerp(accent, Color.White, 0.42f).copy(alpha = 0.16f + 0.84f * heat)
                    } else {
                        Color.White.copy(alpha = 0.11f)
                    },
                    start = center + direction * (outer - length),
                    end = center + direction * outer,
                    strokeWidth = width,
                    cap = StrokeCap.Round,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (!searching) {
                Text(
                    text = "${(fill * 100f).roundToInt()}%",
                    color = Color.White,
                    fontSize = 46.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = label,
                color = Color.White.copy(alpha = if (searching) 0.92f else 0.62f),
                fontSize = if (searching) 20.sp else 15.sp,
                fontWeight = if (searching) FontWeight.Medium else FontWeight.Normal,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Ticks around the ring: one per five degrees, which reads as a circle of them. */
private const val TICK_COUNT = 72

/** How many ticks the searching head drags behind it. */
private const val SEARCH_TAIL_TICKS = 16f

private val DEGREES = (PI / 180.0).toFloat()

private val RING_SIZE = 300.dp
