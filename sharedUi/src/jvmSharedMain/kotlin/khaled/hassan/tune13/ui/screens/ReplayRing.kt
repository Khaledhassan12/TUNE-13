package khaled.hassan.tune13.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.sharedui.resources.Res
import khaled.hassan.tune13.ui.player.PlayerSettings
import khaled.hassan.tune13.sharedui.resources.ic_logo
import khaled.hassan.tune13.ui.haptics.HapticsSettings
import khaled.hassan.tune13.ui.text.TextDirectional
import org.jetbrains.compose.resources.painterResource
import kotlin.math.PI

/**
 * What Home needs to offer the Replay year story: the year, how many chapters
 * its ring is cut into, how many of them are still unwatched, and what opening
 * it does. Null on Home means no entry, and the header is exactly what it was.
 */
@Immutable
class ReplayRing(
    val year: Int,
    /** Chapters the ring is cut into: one segment each, at most [MAX_SEGMENTS]. */
    val chapters: Int,
    /** Chapters not watched yet. The first ones on the ring are the watched ones. */
    val unwatched: Int,
    val contentDescription: String,
    /** The line beside the mark, or null when there is nothing left to say. */
    val hint: String?,
    val onOpen: () -> Unit,
)

/**
 * The TUNE 13 mark as the Replay entry, with the year's chapters drawn around
 * it as a segmented ring.
 *
 * A chapter is a group of the story's cards, not a single card: the ring is 35
 * dp across and the year tells up to thirteen cards, so one segment per card
 * would be a dashed circle with nothing to read in it. Six chapters is the
 * most that stays legible at the real size, and a chapter goes quiet once the
 * story has moved past its last card.
 *
 * ## Geometry
 *
 * The mark keeps the size it has in the header today: [markHeight] is the
 * icon's own box, 91% of which is the mark itself. The ring is drawn around
 * the mark's *art* with a 2 dp gap and a 1.5 dp stroke, so the whole element is
 * `markHeight * 0.91 + 2 * (2 + 1.5)` dp — about 35 dp at the header's 30.6 dp
 * mark. Nothing is drawn outside that box, so no parent can clip it.
 */
@Composable
fun ReplayRingButton(ring: ReplayRing, markHeight: Dp, modifier: Modifier = Modifier) {
    val element = replayRingHeight(markHeight)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.94f else 1f, tween(120), label = "replay-ring-press")
    val haptics = LocalHapticFeedback.current

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = press
                    scaleY = press
                }
                .size(element)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                    if (HapticsSettings.enabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    ring.onOpen()
                }
                .semantics { contentDescription = ring.contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            ReplayRingArcs(
                chapters = ring.chapters,
                unwatched = ring.unwatched,
                modifier = Modifier.fillMaxSize(),
            )
            // The icon's own box, unchanged: its 730 x 484 canvas holds the mark
            // at 91% of its height, which is the size the mark has today.
            Icon(
                painter = painterResource(Res.drawable.ic_logo),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .height(markHeight)
                    .aspectRatio(LOGO_VIEWPORT_ASPECT),
            )
        }
        ring.hint?.let { text ->
            Spacer(Modifier.width(9.dp))
            ReplayRingHint(text)
        }
    }
}

/** The whole element's height: the mark's art, the gap, and the stroke. */
fun replayRingHeight(markHeight: Dp): Dp =
    markHeight * MARK_SHARE_OF_BOX + (RING_GAP + RING_STROKE) * 2

/** How much taller the ring is than the mark's own box, so a caller can absorb it. */
fun replayRingGrowth(markHeight: Dp): Dp = replayRingHeight(markHeight) - markHeight

@Composable
private fun ReplayRingArcs(chapters: Int, unwatched: Int, modifier: Modifier) {
    Canvas(modifier) {
        val segments = chapters.coerceIn(1, MAX_SEGMENTS)
        val stroke = RING_STROKE.toPx()
        val diameter = size.minDimension
        val radius = (diameter - stroke) / 2f
        // A 3 dp gap at the ring's own radius, as an angle.
        val gap = (RING_SEGMENT_GAP.toPx() / (2f * PI.toFloat() * radius)) * 360f
        val each = 360f / segments
        val sweep = (each - gap).coerceAtLeast(1f)
        val topLeft = Offset((size.width - diameter) / 2f + stroke / 2f, (size.height - diameter) / 2f + stroke / 2f)
        val arcSize = Size(diameter - stroke, diameter - stroke)
        // The mark's own gradient, top to bottom, so the ring belongs to it.
        val lit = Brush.linearGradient(
            colors = listOf(RING_VIOLET, RING_BLUE),
            start = Offset(0f, 0f),
            end = Offset(0f, size.height),
        )
        val watched = (chapters - unwatched).coerceIn(0, segments)
        for (i in 0 until segments) {
            val start = -90f + i * each + gap / 2f
            if (i < watched) {
                drawArc(
                    color = RING_QUIET,
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
            } else {
                // The glow is the same arc, wider and faint, drawn under it: a
                // second pass rather than a blur, which is not on every API.
                drawArc(
                    brush = lit,
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    alpha = 0.18f,
                    style = Stroke(width = stroke * 2.8f, cap = StrokeCap.Butt),
                )
                drawArc(
                    brush = lit,
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
            }
        }
    }
}

/**
 * The line beside the mark, rolled in a piece at a time.
 *
 * This is the motion the REPLAY'26 pill had, moved onto the words rather than
 * dropped with the pill: odd pieces drop in from above, even ones rise from
 * below, a beat apart, landing with a small overshoot. The bubble clips them,
 * so nothing is ever drawn outside it.
 *
 * Two things it has to get right that the pill did not have to:
 *
 * **The words change.** The line says something different once chapters start
 * being watched, so the roll is keyed on the text itself — a new line rolls in
 * once, and a recomposition (a press, a theme change, a scroll) never starts it
 * again.
 *
 * **The line is not always Latin.** Arabic letters join inside a word, so one
 * `Text` per letter would break every join and render the word as loose
 * isolated shapes. Arabic therefore rolls a word at a time, Latin a letter at a
 * time, and [TextDirectional] lays the pieces out in the direction the line
 * itself reads — the same helper the Replay pill needed to stop reading
 * "62'YALPER" in Arabic.
 */
@Composable
private fun ReplayRingHint(text: String) {
    val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val pieces = remember(text) { hintPieces(text) }
    val rollIn = remember(text) { Animatable(0f) }
    val span = pieces.size * GLYPH_STAGGER + GLYPH_MS

    LaunchedEffect(text, reduceMotion) {
        if (reduceMotion) {
            rollIn.snapTo(span)
            return@LaunchedEffect
        }
        rollIn.snapTo(0f)
        rollIn.animateTo(span, tween(span.toInt(), easing = LinearEasing))
    }

    TextDirectional(text) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(HINT_FILL)
                .border(1.dp, HINT_BORDER, RoundedCornerShape(9.dp))
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            pieces.forEachIndexed { index, piece ->
                // Odd pieces (counting from one) come from above, even from below.
                val from = if (index % 2 == 0) -1f else 1f
                Text(
                    text = piece,
                    style = HINT_STYLE,
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer {
                        val travel = size.height + 4.dp.toPx()
                        val p = window(rollIn.value, index * GLYPH_STAGGER, GLYPH_MS)
                        translationY = from * travel * (1f - backOut(p))
                    },
                )
            }
        }
    }
}

/**
 * The pieces the line rolls in.
 *
 * Latin rolls a character at a time, as the pill did. Arabic rolls a word at a
 * time: its letters join, and one composable per letter would break every join.
 * A space is a piece of its own in both, so the gaps between words arrive with
 * the words.
 */
private fun hintPieces(text: String): List<String> {
    if (!text.any { it.isJoiningScript() }) return text.map { it.toString() }
    return text.split(' ').flatMapIndexed { index, word ->
        if (index == 0) listOf(word) else listOf(" ", word)
    }.filter { it.isNotEmpty() }
}

/** Arabic, Syriac, and the presentation forms: scripts whose letters join. */
private fun Char.isJoiningScript(): Boolean =
    this in '\u0600'..'\u06FF' || this in '\u0750'..'\u077F' ||
        this in '\uFB50'..'\uFDFF' || this in '\uFE70'..'\uFEFF'

private fun window(t: Float, start: Float, duration: Float): Float =
    ((t - start) / duration).coerceIn(0f, 1f)

private fun backOut(x: Float): Float {
    val c1 = 1.9f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}

private const val GLYPH_STAGGER = 45f
private const val GLYPH_MS = 380f

/** ic_logo's viewport, 730 x 484. */
private const val LOGO_VIEWPORT_ASPECT = 730f / 484f

/** How much of ic_logo's canvas height the mark itself fills. */
private const val MARK_SHARE_OF_BOX = 0.91f

/** Segments stop being readable past this: the gaps eat the ring. */
const val MAX_SEGMENTS = 6

private val RING_GAP = 2.dp
private val RING_STROKE = 1.5.dp
private val RING_SEGMENT_GAP = 3.dp

/** The mark's own two stops. */
private val RING_VIOLET = Color(0xFFA855F7)
private val RING_BLUE = Color(0xFF3B82F6)

/**
 * A watched chapter. Light enough to be found on black (about 4.8:1) and
 * plainly quieter than the gradient beside it.
 */
private val RING_QUIET = Color(0xFF78787F)

private val HINT_FILL = Color(0xFF141418)
private val HINT_BORDER = Color(0xFF383840)
private val HINT_TEXT = Color(0xFFEEEEF2)

/** The line's own type, so every piece of it measures the same. */
private val HINT_STYLE = TextStyle(
    fontSize = 12.sp,
    lineHeight = 15.sp,
    fontWeight = FontWeight.Medium,
    color = HINT_TEXT,
)
