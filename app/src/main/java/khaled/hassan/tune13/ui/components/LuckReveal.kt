/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.ui.components

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.data.luck.LuckPick
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.playback.QueueSource
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.ui.haptics.HapticsSettings
import khaled.hassan.tune13.ui.screens.LuckResultFace
import khaled.hassan.tune13.ui.screens.LuckSpinningFace
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The reveal: the card spins itself up, holds, winds down and lands on the
 * pick, over the page it was started from.
 *
 * ## The same surface as the recognition screen
 *
 * Rendered in the composition rather than in a window of its own, exactly as
 * the song-recognition screen is: the page behind stays visible and keeps its
 * layout, the dim is only as deep as white text over a busy page needs it, and
 * nothing back there answers a touch while this is up. One implementation of
 * that shape rather than a second one invented beside it.
 *
 * ## The arc, and why it is one curve
 *
 * A wheel that starts fast reads as a spinner — a wait. This one starts from
 * rest, climbs for [ACCEL_SHARE] of the time, keeps climbing gently through the
 * hold, and gives the last of the arc to an ease-out, which is the part that
 * makes the stop feel decided rather than cut. All of it is one monotonic
 * curve, so there is no seam where two animations meet and no frame where the
 * card jumps.
 *
 * ## Nothing is decided here
 *
 * [pick] arrives already chosen. The spin reveals it; it waits for nothing and
 * holds nothing open while it runs. The history, the picker and the player are
 * all finished with before this is shown.
 *
 * ## No per-frame work
 *
 * The clock is one [Animatable] read inside `graphicsLayer` and inside a single
 * `Canvas` draw — both deferred reads, so a frame turns the card and repaints
 * the smoke without recomposing anything and without allocating: the brush and
 * the puffs are made once, and both faces of the card are composed rather than
 * swapped in and out.
 *
 * ## The way out
 *
 * A tap does nothing while the card is spinning: the stop is the card's to
 * make, not the listener's. Once it has landed, a tap on the dimmed page around
 * it or the back gesture closes the reveal and leaves the pick on Home, and the
 * card's own two actions are live. Reduce motion — the app's setting or the
 * system's — skips the arc and shows the landed card.
 */
@Composable
fun LuckReveal(
    pick: LuckPick,
    onDismiss: () -> Unit,
    onPlay: (LuckPick) -> Unit,
    onAnother: () -> Unit,
) {
    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = appReduceAnimation || systemAnimationsOff
    val haptics = LocalHapticFeedback.current

    val entrance = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }
    val settle = remember { Animatable(0f) }
    var landed by remember { mutableStateOf(false) }

    LaunchedEffect(pick, reduceMotion) {
        if (reduceMotion) {
            entrance.snapTo(1f)
            progress.snapTo(1f)
            settle.snapTo(1f)
            landed = true
            return@LaunchedEffect
        }
        entrance.animateTo(1f, tween(durationMillis = LUCK_ENTRANCE_MILLIS, easing = LinearOutSlowInEasing))
        progress.animateTo(1f, tween(durationMillis = LUCK_SPIN_MILLIS, easing = LinearEasing))
        landed = true
        // The card has come to rest under the listener's eyes: the one moment a
        // haptic belongs to.
        if (HapticsSettings.enabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        settle.animateTo(1f, tween(durationMillis = LUCK_SETTLE_MILLIS, easing = LinearOutSlowInEasing))
    }

    BackHandler(enabled = true) { if (landed) onDismiss() }

    Box(Modifier.fillMaxSize()) {
        // The page's own dim, at the depth the recognition screen uses: enough
        // to read a card against, not enough to hide where it came from. It is
        // also the tap target that closes the reveal once it has landed, and it
        // swallows what it does not use so nothing behind it answers.
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = LUCK_SCRIM_ALPHA * entrance.value))
                .pointerInput(landed) {
                    detectTapGestures { if (landed) onDismiss() }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Final).changes.forEach { it.consume() }
                        }
                    }
                },
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // The smoke is drawn on the screen rather than on the card: air
            // around a spinning card, not a pattern painted on it.
            Canvas(Modifier.fillMaxSize()) {
                drawLuckSmoke(progress.value, settle.value)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(LUCK_CARD_WIDTH_SHARE)
                    .widthIn(max = LUCK_CARD_MAX_WIDTH)
                    .aspectRatio(LUCK_CARD_RATIO)
                    // A touch on the card itself is the listener waiting, not
                    // asking for anything: it is taken here so it neither
                    // reaches the page nor closes the reveal.
                    .pointerInput(Unit) { detectTapGestures { } }
                    .graphicsLayer {
                        val scale = LUCK_ENTRANCE_SCALE + (1f - LUCK_ENTRANCE_SCALE) * entrance.value
                        scaleX = scale
                        scaleY = scale
                        rotationY = spinTurns(progress.value) * 360f
                        cameraDistance = LUCK_CAMERA_DISTANCE * density
                    },
            ) {
                // Both faces of the spinning card, so a turn shows a card
                // rather than the back of one. Whichever is turned away is
                // drawn at no alpha; neither is added or removed per frame.
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val angle = spinTurns(progress.value) * 360f
                        alpha = (1f - settle.value) * (if (cos(Math.toRadians(angle.toDouble())) >= 0.0) 1f else 0f)
                    },
                ) {
                    LuckSpinningFace()
                }
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val angle = spinTurns(progress.value) * 360f + 180f
                        alpha = (1f - settle.value) * (if (cos(Math.toRadians(angle.toDouble())) >= 0.0) 1f else 0f)
                    },
                ) {
                    LuckSpinningFace()
                }
                // The card lands on a whole number of turns, so the result face
                // is upright when it fades in.
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = settle.value }) {
                    LuckResultFace(pick = pick, onPlay = onPlay, onAnother = onAnother)
                }
            }
        }
    }
}

// ── The arc ────────────────────────────────────────────────────────────────

/**
 * How long the card spins before it lands, in milliseconds. One number on
 * purpose: the whole ceremony is this plus [LUCK_SETTLE_MILLIS], so shortening
 * it is a change here and nowhere else.
 */
private const val LUCK_SPIN_MILLIS = 30_000

/** How long the card takes to appear before the spin starts. */
private const val LUCK_ENTRANCE_MILLIS = 240

/**
 * How long the last of the smoke takes to thin out once the card has stopped.
 *
 * The smoke's strength is the card's own speed, so it is already thinning
 * through the wind-down; this is only the tail of it, and it is deliberately
 * slower than the wind-down so nothing disappears on the frame the card stops.
 */
private const val LUCK_SETTLE_MILLIS = 1_400

/** Whole turns of the card over the arc. Whole, so it lands the way up it started. */
private const val LUCK_TURNS = 26f

/** The share of the arc spent getting up to speed. */
private const val ACCEL_SHARE = 0.14f

/** Where the hold ends and the wind-down begins. */
private const val HOLD_SHARE = 0.68f

/** Speed at the top of the climb, in turns per unit of the shared profile. */
private const val TOP_SPEED = 1f

/** Speed the hold climbs to: the card is still picking up when it starts to slow. */
private const val HOLD_SPEED = 1.12f

/** How far the page behind is dimmed — the recognition screen's own depth. */
private const val LUCK_SCRIM_ALPHA = 0.34f

/** How much of the screen's width the card takes. */
private const val LUCK_CARD_WIDTH_SHARE = 0.86f

/** The card's width over its height. */
private const val LUCK_CARD_RATIO = 0.72f

/** How small the card starts before it settles to its own size. */
private const val LUCK_ENTRANCE_SCALE = 0.92f

/** Perspective for the turn: lower is a wider lens, and more of an edge-on card. */
private const val LUCK_CAMERA_DISTANCE = 14f

private val LUCK_CARD_MAX_WIDTH = 380.dp

/**
 * How far round the card is at [t] of the arc, in turns.
 *
 * The integral of [spinSpeed] in closed form. Integrating it per frame instead
 * would mean carrying the angle from frame to frame, which drifts when frames
 * are dropped and cannot be asked what it is at a given time — and it would
 * make where the card lands depend on how fast the phone happened to be.
 */
private fun spinTurns(t: Float): Float {
    val time = t.coerceIn(0f, 1f)
    val accelArea = TOP_SPEED * ACCEL_SHARE / 2f
    val holdArea = (TOP_SPEED + HOLD_SPEED) / 2f * (HOLD_SHARE - ACCEL_SHARE)
    val downArea = HOLD_SPEED * (1f - HOLD_SHARE) / 2f
    val travelled = when {
        time < ACCEL_SHARE -> {
            val u = time / ACCEL_SHARE
            TOP_SPEED * ACCEL_SHARE * (u * u * u - u * u * u * u / 2f)
        }
        time < HOLD_SHARE -> {
            val d = time - ACCEL_SHARE
            accelArea + TOP_SPEED * d + (HOLD_SPEED - TOP_SPEED) * d * d / (2f * (HOLD_SHARE - ACCEL_SHARE))
        }
        else -> {
            val w = (time - HOLD_SHARE) / (1f - HOLD_SHARE)
            accelArea + holdArea + HOLD_SPEED * (1f - HOLD_SHARE) * (w - w * w * w + w * w * w * w / 2f)
        }
    }
    return LUCK_TURNS * travelled / (accelArea + holdArea + downArea)
}

/** The card's speed at [t], which is what the smoke is drawn from. */
private fun spinSpeed(t: Float): Float {
    val time = t.coerceIn(0f, 1f)
    return when {
        time < ACCEL_SHARE -> {
            val u = time / ACCEL_SHARE
            TOP_SPEED * (3f * u * u - 2f * u * u * u)
        }
        time < HOLD_SHARE -> TOP_SPEED + (HOLD_SPEED - TOP_SPEED) * (time - ACCEL_SHARE) / (HOLD_SHARE - ACCEL_SHARE)
        else -> {
            val w = (time - HOLD_SHARE) / (1f - HOLD_SHARE)
            HOLD_SPEED * (1f - (3f * w * w - 2f * w * w * w))
        }
    }
}

// ── The smoke ──────────────────────────────────────────────────────────────

/** One puff: where it sits round the card, how far out, and how thick it is. */
private class Puff(val phase: Float, val reach: Float, val size: Float, val density: Float)

/**
 * The puffs, laid out once. Fixed positions with fixed phases: smoke that moved
 * by itself would read as a second animation, and this one is only ever the
 * card's speed made visible.
 */
private val SMOKE_PUFFS = listOf(
    Puff(0.00f, 0.62f, 1.00f, 1.00f),
    Puff(0.08f, 0.48f, 0.70f, 0.70f),
    Puff(0.17f, 0.66f, 0.85f, 0.80f),
    Puff(0.25f, 0.52f, 1.10f, 0.95f),
    Puff(0.33f, 0.70f, 0.75f, 0.65f),
    Puff(0.42f, 0.44f, 0.95f, 0.85f),
    Puff(0.50f, 0.64f, 0.80f, 0.75f),
    Puff(0.58f, 0.50f, 1.05f, 0.90f),
    Puff(0.67f, 0.68f, 0.72f, 0.60f),
    Puff(0.75f, 0.46f, 0.88f, 0.80f),
    Puff(0.83f, 0.60f, 1.02f, 0.90f),
    Puff(0.92f, 0.54f, 0.78f, 0.70f),
)

/** One brush for every puff: a soft disc, scaled by each circle's own radius. */
private val SmokeBrush = Brush.radialGradient(
    0f to Color.White.copy(alpha = 0.9f),
    0.55f to Color.White.copy(alpha = 0.35f),
    1f to Color.Transparent,
)

/**
 * Smoke that builds with the spin and settles as the card does.
 *
 * Its strength is the card's own speed, so it thickens through the climb, stays
 * up through the hold and thins out with the wind-down; [settle] then carries
 * the last of it outwards and away once the card has stopped.
 */
private fun DrawScope.drawLuckSmoke(progress: Float, settle: Float) {
    val strength = (spinSpeed(progress) / HOLD_SPEED).coerceIn(0f, 1f)
    if (strength <= 0.01f && settle >= 1f) return
    val centre = Offset(size.width / 2f, size.height / 2f)
    val reach = min(size.width, size.height)
    // The cloud turns with the card, lagging it so it reads as air rather than
    // as a second disc.
    val swirl = spinTurns(progress) * 2f * PI.toFloat() * SMOKE_SWIRL
    val drift = 1f + settle * SMOKE_SETTLE_DRIFT
    for (puff in SMOKE_PUFFS) {
        val angle = puff.phase * 2f * PI.toFloat() + swirl
        val x = centre.x + cos(angle) * reach * puff.reach * drift
        val y = centre.y + sin(angle) * reach * puff.reach * SMOKE_FLATTEN * drift
        val radius = reach * (SMOKE_MIN_RADIUS + SMOKE_GROWTH * strength) * puff.size * (1f + settle * SMOKE_SETTLE_GROWTH)
        val alpha = (SMOKE_MIN_ALPHA + SMOKE_ALPHA * strength) * puff.density * (1f - settle)
        if (alpha > 0.002f) {
            drawCircle(brush = SmokeBrush, radius = radius, center = Offset(x, y), alpha = alpha)
        }
    }
}

/** How far the cloud turns for each turn of the card. */
private const val SMOKE_SWIRL = 0.12f

/** Smoke spreads sideways more than it does up and down, so it hugs the card. */
private const val SMOKE_FLATTEN = 0.72f

private const val SMOKE_MIN_RADIUS = 0.10f
private const val SMOKE_GROWTH = 0.18f
private const val SMOKE_MIN_ALPHA = 0.04f
private const val SMOKE_ALPHA = 0.14f
private const val SMOKE_SETTLE_DRIFT = 0.34f
private const val SMOKE_SETTLE_GROWTH = 0.55f

/**
 * Everything "your luck today" needs from the app's body, in one call.
 *
 * The card's wiring lives here rather than at the call site for two reasons: the
 * app's body is its largest method and every line in it counts, and the
 * controller has to be handed the app's *current* ways to play on every
 * recomposition — the player connection is built asynchronously, so a copy
 * captured once would never play anything.
 *
 * Renders the ceremony over whatever the card drew. The card on Home reads the
 * same controller through [LuckCardController.actions].
 */
@Composable
fun LuckHost(
    controller: LuckCardController,
    nowPlayingId: String?,
    playRadio: (Song, QueueSource) -> Unit,
    playList: (List<Song>, Int, QueueSource) -> Unit,
    playBook: (List<Song>, Int, Long) -> Unit,
    openAlbum: (browseId: String, title: String, subtitle: String, artworkUrl: String?) -> Unit,
    openBooks: () -> Unit,
) {
    SideEffect {
        controller.update(nowPlayingId, playRadio, playList, playBook, openAlbum, openBooks)
    }
    // The card's first face. Nothing is revealed here: the ceremony belongs to
    // the tap, and every tap draws again.
    LaunchedEffect(Unit) { controller.draw() }

    val pick by controller.pick.collectAsStateWithLifecycle()
    val revealed = pick
    if (controller.revealing && revealed != null) {
        LuckReveal(
            pick = revealed,
            onDismiss = controller::close,
            onPlay = controller.actions.onPlay,
            // Closes first: the action itself only draws, and a new pick
            // swapping in under a scrim that never came down is not the
            // ceremony ending. The card's own pill on Home needs none of this
            // — nothing is open there.
            onAnother = {
                controller.close()
                controller.actions.onAnother()
            },
        )
    }
}
