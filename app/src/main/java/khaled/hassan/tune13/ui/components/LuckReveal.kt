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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.compose.rememberKonfettiState
import nl.dionsegijn.konfetti.core.Angle
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.Spread
import nl.dionsegijn.konfetti.core.emitter.Emitter
import nl.dionsegijn.konfetti.core.models.Shape
import nl.dionsegijn.konfetti.core.models.Size
import khaled.hassan.tune13.ui.replay.year.easeOutCubic
import khaled.hassan.tune13.ui.replay.year.window
import khaled.hassan.tune13.data.luck.LuckPick
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.playback.QueueSource
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.ui.haptics.Haptic
import khaled.hassan.tune13.ui.haptics.HapticsSettings
import khaled.hassan.tune13.ui.haptics.rememberHaptics
import khaled.hassan.tune13.ui.screens.LUCK_ASSEMBLE_MILLIS
import khaled.hassan.tune13.ui.screens.LuckResultFace
import khaled.hassan.tune13.ui.screens.LuckSpinningFace
import khaled.hassan.tune13.ui.theme.rememberArtworkPalette
import khaled.hassan.tune13.ui.screens.luckCardGlass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * cached draw — both deferred reads, so a frame turns the card and repaints the
 * smoke without recomposing anything and without allocating: the brushes are
 * built in the cache phase (see the smoke below), the puffs are a list made
 * once, and both faces of the card are composed rather than swapped in and
 * out.
 *
 * ## The way out
 *
 * A tap does nothing while the card is spinning: the stop is the card's to
 * make, not the listener's. Once it has landed, a tap on the dimmed page around
 * it or the back gesture closes the reveal, and Home is as it was — the card
 * there holds no pick, so nothing is left behind to give the answer away. The
 * card's own two actions are live: play, which closes it, and another, which
 * deals the next pick here rather than sending the listener back to Home to
 * draw. Reduce motion — the app's setting or the system's — skips the arc and
 * shows the landed card.
 */
@Composable
fun LuckReveal(
    pick: LuckPick,
    onDismiss: () -> Unit,
    onPlay: (LuckPick) -> Unit,
    onAnother: () -> Unit,
    /** The seed the pick was drawn with, which the card's wording is chosen from. */
    seed: Int = 0,
    /**
     * Which of the three treatments of the landing moment to play: 0 Eclipse,
     * 1 Fracture, 2 Veil. Drawn for him to choose between; one of them stays.
     */
    revealTreatment: Int = AUTO_TREATMENT,
    /**
     * The page's own haze, so the card is frosted glass over it. Null where the
     * app has dynamic blur off — the card is a translucent surface then, and
     * never the solid slab it used to be.
     */
    haze: HazeState? = null,
) {
    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = appReduceAnimation || systemAnimationsOff
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    // The app's own motor, not the view's. [Haptics] is what every other buzz in
    // the app goes through, and it builds an effect this phone's vibrator is
    // known to support; `LocalHapticFeedback` asks the window for one of the
    // platform's named effects instead, and the platform may refuse that
    // without telling anyone — the call returns a boolean Compose discards.
    val haptics = rememberHaptics()
    // The smoke is drawn in the page's own ink, so it reads over a dark page and
    // over a light one: white smoke on a white page is not smoke at all.
    // Two colours and nothing built here: the smoke's brushes belong to the
    // draw that uses them (see the cache block below), so no brush is made in
    // composition and none can be made on a frame.
    val surface = MaterialTheme.colorScheme.surface
    val smokeInk = MaterialTheme.colorScheme.onSurface
    // The artwork's own colour, which the smoke takes once the card has landed.
    val palette = rememberArtworkPalette(pick.candidate.artworkUrl)
    // The cloud's second colour: in the last stretch of the wind-down it takes
    // the artwork's own, so it becomes his song's cloud before it thins away.
    val resultInk = palette.accent
    // What the celebration throws: the artwork's own colour, the app's accent
    // and white, so it belongs to the song that just landed.
    // -1 means "work it out": the day's ring position, shifted by the genre of
    // what came up, so the show changes daily and changes with the song.
    val treatment = remember(revealTreatment, pick) {
        val index = if (revealTreatment >= 0) {
            revealTreatment
        } else {
            LuckCelebration.variantFor(
                dayNumber = System.currentTimeMillis() / 86_400_000L,
                genre = pick.candidate.subtitle,
            )
        }
        LandingTreatment.of(index)
    }
    val celebrateColors = remember(palette) {
        // Gold first, because that is what he filmed and what a celebration
        // looks like; then the artwork's own colour and white, so a few pieces
        // belong to the song that just landed rather than to the party.
        listOf(
            Color(0xFFFFD479),
            Color(0xFFFFB347),
            Color(0xFFE8A33D),
            palette.accent,
            Color.White,
        )
    }


    val entrance = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }
    // The celebration's own clock, started the moment the card lands.
    val celebrate = remember { Animatable(0f) }
    // The variant's palette, read here rather than in the effect: the theme is a
    // composition value, and the effect that starts the party is not one.
    val celebrationColours = treatment.colours(palette.accent, MaterialTheme.colorScheme.primary)
    // The celebration itself: the library's particle system, started once when
    // the card lands and left to run out on its own.
    val confetti = rememberKonfettiState()
    val settle = remember { Animatable(0f) }
    // The hand-over from the spinning face to the result, and then the result
    // being dealt: two clocks rather than one, because the card has to be
    // there before its pieces can arrive on it.
    val arrive = remember { Animatable(0f) }
    val assemble = remember { Animatable(0f) }
    // The card's own colour, which arrives after the spin and stays: a tint in
    // the glass, so the page behind still shows through it.
    val tint = remember(palette.accent, pick.candidate.artworkUrl, surface) {
        luckTint(
            accent = palette.accent,
            surface = surface,
            hasArtwork = pick.candidate.artworkUrl != null,
        )
    }
    val tintMix = remember { Animatable(0f) }
    // Read as a step rather than as a number: the colour arrives in a handful of
    // shades instead of one per frame, so half a second of crossfade costs a
    // dozen recompositions rather than thirty, and no frame of it rebuilds the
    // glass without changing it.
    val tintStep by remember { derivedStateOf { (tintMix.value * LUCK_TINT_STEPS).toInt() } }
    val tintMixFraction = tintStep / LUCK_TINT_STEPS.toFloat()
    var landed by remember { mutableStateOf(false) }
    // Whether this card has already been through the ceremony. A pick arriving
    // while the card is up is not a second ceremony — the card is a card
    // already — so only what it holds is dealt again.
    var dealt by remember { mutableStateOf(false) }

    LaunchedEffect(pick, reduceMotion) {
        if (dealt) {
            // A tap is a tap whether or not the app is drawing the deal: this
            // one belongs to the finger, so it is played before the early
            // return that reduce motion takes.
            haptics.play(Haptic.Select)
            if (reduceMotion) {
                tintMix.snapTo(1f)
                assemble.snapTo(1f)
                return@LaunchedEffect
            }
            // A choice landing, not a reveal: the heavy beat belongs to the
            // ceremony, and this one is a tap on a card that is already here.
            tintMix.snapTo(0f)
            assemble.snapTo(0f)
            launch { tintMix.animateTo(1f, tween(durationMillis = LUCK_TINT_MILLIS, easing = LinearOutSlowInEasing)) }
            assemble.animateTo(1f, tween(durationMillis = LUCK_ASSEMBLE_MILLIS, easing = LinearEasing))
            return@LaunchedEffect
        }
        dealt = true
        if (reduceMotion) {
            entrance.snapTo(1f)
            progress.snapTo(1f)
            settle.snapTo(1f)
            arrive.snapTo(1f)
            assemble.snapTo(1f)
            tintMix.snapTo(1f)
            landed = true
            // The card still lands, so the landing still has its moment:
            // reduce motion takes the arc away, not the beat at the end of it.
            // Without this the ceremony was silent on any phone with the
            // system's animations switched off.
            haptics.playMoment(Haptic.Slam)
            return@LaunchedEffect
        }
        entrance.animateTo(1f, tween(durationMillis = LUCK_ENTRANCE_MILLIS, easing = LinearOutSlowInEasing))
        progress.animateTo(1f, tween(durationMillis = LUCK_SPIN_MILLIS, easing = LinearEasing))
        landed = true
        // The card has come to rest under the listener's eyes: the one moment a
        // haptic belongs to, and the app's heaviest one.
        haptics.playMoment(Haptic.Slam)
        // And the one moment the celebration belongs to: the story's own burst,
        // thrown for the card that has just landed.
        launch {
            celebrate.snapTo(0f)
            celebrate.animateTo(1f, tween(durationMillis = LUCK_CELEBRATE_MILLIS.toInt(), easing = LinearEasing))
        }
        // The hand-over and the deal run beside the smoke's own wind-down: the
        // card is a card within a fifth of a second, and its contents arrive
        // over the half-second after that, while the smoke is still thinning.
        launch { arrive.animateTo(1f, tween(durationMillis = LUCK_ARRIVE_MILLIS, easing = LinearOutSlowInEasing)) }
        launch { assemble.animateTo(1f, tween(durationMillis = LUCK_ASSEMBLE_MILLIS, easing = LinearEasing)) }
        // Last of the settle, and slower than the deal: the colour comes up
        // under words that are already there, so the card is read first and
        // then takes the record's colour.
        launch { tintMix.animateTo(1f, tween(durationMillis = LUCK_TINT_MILLIS, easing = LinearOutSlowInEasing)) }
        settle.animateTo(1f, tween(durationMillis = LUCK_SETTLE_MILLIS, easing = LinearOutSlowInEasing))
    }

    // The celebration: the card has landed, so the pieces go. It is started once
    // per pick rather than driven frame by frame, because the library keeps its
    // own clock and asks for frames only while a party is running.
    LaunchedEffect(landed, pick, treatment) {
        if (!landed || reduceMotion) return@LaunchedEffect
        // The wait before the pieces go is ours, not the library's: its own delay
        // field is documented but nothing in its loop reads it.
        if (treatment.holdMs > 0L) delay(treatment.holdMs)
        confetti.start(luckConfettiParty(treatment, celebrationColours))
    }

    // The phone taps along with the card as it comes to rest: one light tick for
    // each quarter turn of the wind-down, and never more than one every
    // [LUCK_TICK_MIN_GAP_MILLIS], so the count stays small enough to count.
    // Nothing during the climb — a card spinning at full speed has no beat a
    // hand could follow, and a tick per quarter turn up there is a buzz rather
    // than a rhythm. The thinning comes from the card's own deceleration.
    // Reduce motion has no arc to follow, so it has no ticks at all.
    LaunchedEffect(pick, reduceMotion) {
        if (reduceMotion || !HapticsSettings.enabled) return@LaunchedEffect
        var ticked = 0
        var sinceLast = 0L
        while (progress.value < 1f) {
            delay(LUCK_TICK_POLL_MILLIS)
            sinceLast += LUCK_TICK_POLL_MILLIS
            if (progress.value < HOLD_SHARE) continue
            val due = (spinTurns(progress.value) / LUCK_TICK_TURNS).toInt()
            if (due <= ticked || sinceLast < LUCK_TICK_MIN_GAP_MILLIS) continue
            ticked = due
            sinceLast = 0L
            haptics.playMoment(Haptic.Tick)
        }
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
            //
            // Its four brushes are built in the cache phase, once per colour
            // and size, and the draw behind reads the two clocks — so a frame
            // of the spin allocates nothing at all, by construction rather than
            // by care.
            Spacer(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val shadow = shadowBrush()
                        val ink = puffBrush(smokeInk)
                        val result = puffBrush(resultInk)
                        onDrawBehind {
                            drawLuckSmoke(
                                shadow = shadow,
                                ink = ink,
                                result = result,
                                progress = progress.value,
                                settle = settle.value,
                            )
                            drawLuckLandingDust(ink = ink, settle = settle.value)
                        }
                    },
            )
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
                    }
            ) {
                // The card's material, in a layer of its own rather than on the
                // card itself: the glass clips to the card's shape, and as a
                // modifier on the card it would clip the celebration too, which
                // is what kept the grains from spilling past its edge onto the
                // page. Here it is one sheet of frost under everything the card
                // says, and nothing else is cut.
                Box(
                    Modifier
                        .matchParentSize()
                        .luckCardGlass(
                            haze = haze.takeUnless { reduceDynamicBlur },
                            tint = tint,
                            tintMix = tintMixFraction,
                        ),
                )
            // The year story's celebration, over the smoke and under the card:
            // more pieces than the story throws, bigger, and spread evenly
            // round the ring so it reads as arranged rather than shaken out.
            // One ring of the artwork's own light, opened out from behind the
            // card as it lands and gone in a beat: the card catching its own
            // colour, which is the quietest thing that can still read as a
            // moment.
            Spacer(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val p = celebrate.value.coerceIn(0f, 1f)
                        val open = easeOutCubic(window(p * LUCK_CELEBRATE_MILLIS.toFloat(), 0L, LUCK_RING_MILLIS))
                        if (open <= 0f) return@drawBehind
                        val radius = size.minDimension * (0.18f + 0.42f * open)
                        drawCircle(
                            color = resultInk.copy(alpha = 0.30f * (1f - open)),
                            radius = radius,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                        )
                    },
            )
            // The celebration is the library's now: its pieces have drag, they
            // slow as they go and they fade where they are instead of being cut
            // off at the edge of the band they are not allowed into. What is ours
            // is the mood around it: the wait before it starts, the palette, and
            // the ring that opens out from behind the card as it lands.
            // The whole card, and a little of the page either side of it. The
            // grains fall from just above the card's top edge and through it, and
            // the words and the buttons are drawn after them rather than around
            // them: the card fills, and what it says stays readable because the
            // text is on top of the celebration rather than beside it.
            //
            // The view is wider and taller than the card on purpose. Its bounds
            // are the area the pieces are drawn in, so a view the size of the card
            // would stop the spill at the card's edge: a grain that leaves the
            // card has to still be inside the view to be drawn at all.
            BoxWithConstraints(Modifier.matchParentSize()) {
                KonfettiView(
                    state = confetti,
                    modifier = Modifier
                        .requiredSize(maxWidth * 1.30f, maxHeight * 1.10f)
                        // Centred on the card, and its top just above the card's
                        // own ceiling.
                        .offset(x = -maxWidth * 0.15f, y = -maxHeight * 0.04f),
                )
            }

                // Both faces of the spinning card, so a turn shows a card
                // rather than the back of one. Whichever is turned away is
                // drawn at no alpha; neither is added or removed per frame.
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val angle = spinTurns(progress.value) * 360f
                        alpha = (1f - arrive.value) * (if (cos(Math.toRadians(angle.toDouble())) >= 0.0) 1f else 0f)
                    },
                ) {
                    LuckSpinningFace()
                }
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val angle = spinTurns(progress.value) * 360f + 180f
                        alpha = (1f - arrive.value) * (if (cos(Math.toRadians(angle.toDouble())) >= 0.0) 1f else 0f)
                    },
                ) {
                    LuckSpinningFace()
                }
                // A band of light crossing the glass as the card slows: the
                // highlight a real card catches as it turns, so the surface
                // reads as something with a front and a back rather than as a
                // picture being rotated. Inside the turn and inside the card's
                // own clip, so it is light on the card and not a lamp over it.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val sweep = sweepAt(progress.value)
                            alpha = if (sweep <= 0f || sweep >= 1f) {
                                0f
                            } else {
                                sin(PI.toFloat() * sweep) * LUCK_SWEEP_ALPHA
                            }
                            translationX = (sweep * 2f - 1f) * size.width
                            rotationZ = LUCK_SWEEP_TILT
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Spacer(
                        Modifier
                            .fillMaxWidth(LUCK_SWEEP_WIDTH_SHARE)
                            // Full height of the reveal: fillMaxHeight takes a 0..1
                            // fraction and clamps anything above it, so the 1.6 this
                            // used to pass was already being read as 1.0.
                            .fillMaxHeight()
                            .drawWithCache {
                                val band = Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    0.5f to smokeInk.copy(alpha = 0.55f),
                                    1f to Color.Transparent,
                                )
                                onDrawBehind { drawRect(band) }
                            },
                    )
                }
                // The card lands on a whole number of turns, so the result face
                // is upright when it arrives.
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = arrive.value }) {
                    LuckResultFace(
                        pick = pick,
                        onPlay = onPlay,
                        onAnother = onAnother,
                        seed = seed,
                        assemble = { assemble.value },
                    )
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

/**
 * How long the card takes to take the record's colour, once it has stopped.
 *
 * Long enough to read as the glass settling into a colour rather than as a cut,
 * and slow enough that it is still arriving while the eye is on the title.
 */
private const val LUCK_TINT_MILLIS = 520

/**
 * How many shades the colour arrives in.
 *
 * Sixteen over the half second: enough that the eye reads a fade, few enough
 * that the glass is not rebuilt on every frame for a colour that has barely
 * moved. The slab's alpha never changes, so the page behind is untouched
 * whatever the step.
 */
private const val LUCK_TINT_STEPS = 16f

/** How long the card takes to become the result face once it has stopped. */
private const val LUCK_ARRIVE_MILLIS = 200

/** How often the tick loop looks at how far round the card has got. */
private const val LUCK_TICK_POLL_MILLIS = 40L

/** One tick for each of these turns of the card, through the wind-down. */
private const val LUCK_TICK_TURNS = 0.25f

/** The closest two ticks may ever be: one per semantic moment, never a buzz. */
private const val LUCK_TICK_MIN_GAP_MILLIS = 120L

/** How far the page behind is dimmed — the recognition screen's own depth. */
private const val LUCK_SCRIM_ALPHA = 0.34f

/** How much of the screen's width the card takes. */
private const val LUCK_CARD_WIDTH_SHARE = 0.86f

/** How bright the band of light on the glass is, at the middle of its pass. */
private const val LUCK_SWEEP_ALPHA = 0.30f

/** How far the band leans, so it crosses the card rather than sliding over it. */
private const val LUCK_SWEEP_TILT = 22f

/** The band's width, as a share of the card's. */
private const val LUCK_SWEEP_WIDTH_SHARE = 0.45f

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

/**
 * How far the band of light has crossed the glass at [t] of the arc: nothing
 * until the card starts to slow, then one pass that ends as it stops.
 */
private fun sweepAt(t: Float): Float =
    ((t.coerceIn(0f, 1f) - HOLD_SHARE) / (1f - HOLD_SHARE)).coerceIn(0f, 1f)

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
    Puff(0.00f, 1.02f, 1.30f, 0.85f),
    Puff(0.06f, 1.22f, 0.95f, 0.60f),
    Puff(0.14f, 1.10f, 1.15f, 0.75f),
    Puff(0.22f, 1.34f, 1.05f, 0.70f),
    Puff(0.29f, 0.99f, 1.25f, 0.80f),
    Puff(0.36f, 1.26f, 1.00f, 0.65f),
    Puff(0.44f, 1.06f, 1.35f, 0.90f),
    Puff(0.52f, 1.30f, 0.90f, 0.60f),
    Puff(0.59f, 1.00f, 1.20f, 0.80f),
    Puff(0.67f, 1.18f, 1.10f, 0.70f),
    Puff(0.76f, 1.36f, 1.00f, 0.65f),
    Puff(0.84f, 1.08f, 1.30f, 0.85f),
    Puff(0.91f, 1.24f, 0.95f, 0.60f),
    Puff(0.97f, 1.04f, 1.15f, 0.75f),
)

/**
 * Smoke that builds with the spin and settles as the card does.
 *
 * Its strength is the card's own speed, so it thickens through the climb, stays
 * up through the hold and thins out with the wind-down; [settle] then carries
 * the last of it outwards and away once the card has stopped.
 */
private fun DrawScope.drawLuckSmoke(
    shadow: Brush,
    ink: Brush,
    result: Brush,
    progress: Float,
    settle: Float,
) {
    val strength = (spinSpeed(progress) / HOLD_SPEED).coerceIn(0f, 1f)
    val centre = Offset(size.width / 2f, size.height / 2f)
    // The card's own box, measured from the same constants the card is, so the
    // cloud is laid round its edge. Sized to the screen instead, every puff sat
    // behind a card that fills most of the width: the smoke was drawn, at a
    // tenth of the alpha it needed, where nobody could see it.
    val cardWidth = min(size.width * LUCK_CARD_WIDTH_SHARE, LUCK_CARD_MAX_WIDTH.toPx())
    val cardHeight = cardWidth / LUCK_CARD_RATIO
    val reach = maxOf(cardWidth, cardHeight)

    // The card's shadow, deepest at full speed: it lifts off the page while it
    // turns and comes back down to rest on it.
    drawCircle(
        brush = shadow,
        radius = reach * (LUCK_SHADOW_RADIUS + LUCK_SHADOW_GROWTH * strength),
        center = centre,
        alpha = LUCK_SHADOW_ALPHA + LUCK_SHADOW_LIFT * strength,
    )

    if (strength <= 0.01f && settle >= 1f) return
    // The cloud turns with the card, lagging it so it reads as air rather than
    // as a second disc.
    val swirl = spinTurns(progress) * 2f * PI.toFloat() * SMOKE_SWIRL
    val drift = 1f + settle * SMOKE_SETTLE_DRIFT
    // Once the card has landed the cloud takes the artwork's colour, so the
    // last of it is the colour of the thing it just gave him, not the page's.
    // Early in the settle, while there is still a cloud to colour: left to run
    // through the whole of it, the change finished when four fifths of the
    // smoke had already gone and the colour was never seen.
    val recolour = (settle * LUCK_RECOLOUR_SHARE).coerceIn(0f, 1f)
    val fade = 1f - settle
    for (puff in SMOKE_PUFFS) {
        val angle = puff.phase * 2f * PI.toFloat() + swirl
        val x = centre.x + cos(angle) * cardWidth * 0.5f * puff.reach * drift
        val y = centre.y + sin(angle) * cardHeight * 0.5f * puff.reach * drift
        val radius = cardWidth * (SMOKE_MIN_RADIUS + SMOKE_GROWTH * strength) * puff.size *
            (1f + settle * SMOKE_SETTLE_GROWTH)
        val alpha = (SMOKE_MIN_ALPHA + SMOKE_ALPHA * strength) * puff.density * fade
        // The artwork's colour is drawn at the strength the cloud had while it
        // was turning, not at the speed it no longer has: the card has stopped
        // by the time the colour changes, so the strength term — the one that
        // makes the smoke visible at all — is already zero. Carried through the
        // same alpha as the ink, the recoloured puffs topped out around four per
        // cent, a fifth of what the grey ones had, which is why the cover's
        // colour never appeared.
        val coloured = (SMOKE_MIN_ALPHA + SMOKE_ALPHA) * puff.density * fade
        if (alpha <= 0.002f && coloured <= 0.002f) continue
        val centreOf = Offset(x, y)
        if (recolour < 1f) {
            drawCircle(brush = ink, radius = radius, center = centreOf, alpha = alpha * (1f - recolour))
        }
        if (recolour > 0f) {
            drawCircle(brush = result, radius = radius, center = centreOf, alpha = coloured * recolour)
        }
    }
}

/**
 * Fine dust kicked out from under the card the instant it lands.
 *
 * The cloud above it belongs to the whole ceremony — it builds with the spin,
 * hangs through the hold and thins out through the settle. This is the other
 * half of the same instant: the card touching down, and the air under it going
 * sideways. So it lives along the card's bottom edge rather than around it,
 * travels out over the first third of the settle, and is gone in half a second,
 * while the cloud is still drifting.
 */
private fun DrawScope.drawLuckLandingDust(ink: Brush, settle: Float) {
    if (settle <= 0f || settle >= LUCK_DUST_SHARE) return
    val cardWidth = min(size.width * LUCK_CARD_WIDTH_SHARE, LUCK_CARD_MAX_WIDTH.toPx())
    val cardHeight = cardWidth / LUCK_CARD_RATIO
    val centre = Offset(size.width / 2f, size.height / 2f)
    val ground = centre.y + cardHeight * 0.5f
    val spread = (settle / LUCK_DUST_SHARE).coerceIn(0f, 1f)
    // Squared, so the dust thins fast and the last of it is a whisper rather
    // than a ring left sitting on the page.
    val fade = (1f - spread) * (1f - spread)
    for (index in 0 until LUCK_DUST_COUNT) {
        val across = (index / (LUCK_DUST_COUNT - 1f)) * 2f - 1f
        // Fixed per particle, so the dust is laid out once rather than scattered
        // anew on every frame.
        val jitter = sin(index * 12.9898f) * 0.5f + 0.5f
        val travel = cardWidth * LUCK_DUST_REACH * spread * (0.55f + 0.45f * jitter)
        val x = centre.x + across * cardWidth * 0.5f + across * travel
        val y = ground + (jitter - 0.35f) * cardHeight * 0.05f * spread
        val radius = cardWidth * (LUCK_DUST_RADIUS + LUCK_DUST_GROWTH * spread) *
            (0.5f + jitter * 0.5f)
        val alpha = LUCK_DUST_ALPHA * fade * (0.35f + 0.65f * jitter)
        if (alpha <= 0.004f) continue
        drawCircle(brush = ink, radius = radius, center = Offset(x, y), alpha = alpha)
    }
}

/** The card's shadow: soft, wide, and only ever as deep as the card's speed. */
private fun shadowBrush(): Brush = Brush.radialGradient(
    0f to Color.Black.copy(alpha = 0.45f),
    0.6f to Color.Black.copy(alpha = 0.18f),
    1f to Color.Transparent,
)

/** A puff's own brush: a soft disc, scaled by each circle's radius. */
private fun puffBrush(ink: Color): Brush = Brush.radialGradient(
    0f to ink.copy(alpha = 0.90f),
    0.55f to ink.copy(alpha = 0.35f),
    1f to Color.Transparent,
)

/**
 * How much of the wind-down it takes for the cloud to change colour.
 *
 * A sixth of it, so the change lands about a fifth of a second after the card
 * stops — on the moment, while the cloud is still at most of its strength.
 */
private const val LUCK_RECOLOUR_SHARE = 6f

/** The card's shadow at rest, and how much more of it there is at full speed. */
private const val LUCK_SHADOW_ALPHA = 0.10f
private const val LUCK_SHADOW_LIFT = 0.24f
private const val LUCK_SHADOW_RADIUS = 0.50f
private const val LUCK_SHADOW_GROWTH = 0.10f

/** How far the cloud turns for each turn of the card. */
private const val SMOKE_SWIRL = 0.12f

/** A puff's radius at rest and at full speed, as a share of the card's width. */
private const val SMOKE_MIN_RADIUS = 0.10f
private const val SMOKE_GROWTH = 0.18f

/**
 * A puff's alpha at rest and at full speed.
 *
 * Enough to be seen: the card covers most of the screen, so what does show is
 * the edge of the cloud, and the edge of a gradient at four per cent is
 * nothing at all.
 */
private const val SMOKE_MIN_ALPHA = 0.08f
private const val SMOKE_ALPHA = 0.14f
private const val SMOKE_SETTLE_DRIFT = 0.34f
private const val SMOKE_SETTLE_GROWTH = 0.55f

/**
 * The dust the landing kicks out from under the card.
 *
 * [LUCK_DUST_SHARE] is the part of the settle it lives in: the first third,
 * which is about half a second of the 1.4s settle — long enough to see, short
 * enough that it belongs to the instant of touching down rather than to the
 * settling that follows. Reach, radius and growth are all shares of the card's
 * width, so the dust keeps its proportion on any screen.
 */
private const val LUCK_DUST_SHARE = 0.35f
private const val LUCK_DUST_COUNT = 16
private const val LUCK_DUST_REACH = 0.30f
private const val LUCK_DUST_RADIUS = 0.006f
private const val LUCK_DUST_GROWTH = 0.012f
private const val LUCK_DUST_ALPHA = 0.22f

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
    /** The page's own haze, which the card is frosted from. */
    haze: HazeState? = null,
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
            seed = controller.actions.seed,
            haze = haze,
            // Draws where the card already is. The reveal is the only place
            // the pick exists, so closing it to draw again on Home would take
            // the answer away from the surface that is showing it: the card
            // stays up and deals the next pick in its own hand.
            onAnother = { controller.another() },
        )
    }
}

/** How long the landing celebration runs, in milliseconds. */
/**
 * The band of the card the celebration keeps out of, as fractions of its
 * height: everything from the title down, including the two buttons.
 */
private val LUCK_CELEBRATE_KEEP_OUT = 0.52f..1f

/** The default: let the day and the genre choose. */
internal const val AUTO_TREATMENT = -1

/**
 * How long the celebration's clock runs, which has to be longer than the longest
 * variant's wait plus its own life.
 *
 * The clock is a 0 to 1 animation rather than a stopwatch, so a piece whose life
 * outlasts it does not disappear: the elapsed time stops moving and the piece
 * stays drawn, frozen, on a card the listener is still looking at. Eclipse waited
 * 650ms and lived 7s, Veil 200 and 8s, Ember 320 and 6.5s, so three of the five
 * left a cloud of frozen pieces on the card for as long as it was up.
 */
private const val LUCK_CELEBRATE_MILLIS = 9_000L

/** Pieces thrown at the landing: more than the year story's 56. */
private const val LUCK_CELEBRATE_COUNT = 180

/** Piece sizes in dp: bigger than the story's 4 to 11. */
private const val LUCK_CELEBRATE_SIZE_FROM = 4f
private const val LUCK_CELEBRATE_SIZE_TO = 18f

/** How long the fountain takes to empty itself: the rest is the settle. */
private const val LUCK_CELEBRATE_EMIT_MILLIS = 600L

/**
 * One variant's celebration, as a party for the library to run.
 *
 * It is a pour, not a burst. He described it as a man holding spices and
 * sprinkling them over food: the grains start just above the card's top edge,
 * come down in small pieces over the whole of it rather than in one band across
 * the middle, and a few of them drift past its sides onto the page. So the
 * emitter sits on the top edge, the spread is wide and the pieces are small.
 *
 * A grain has almost no drag and very little mass, which is what makes it fall:
 * the library adds gravity to a particle's acceleration every frame, so a light
 * piece starts slowly and speeds up, crossing the whole card in about two
 * seconds. Its own time runs out well after that, so nothing is left hanging.
 *
 * The five variants keep their palettes and their day and genre mapping; what
 * each one changes here is how many grains it pours, how fine they are, how long
 * the pour lasts and how fast they fall.
 */
private fun luckConfettiParty(
    treatment: LandingTreatment,
    colours: List<Color>,
): Party {
    val from = treatment.sizeFrom.toInt().coerceIn(1, 4)
    val to = treatment.sizeTo.toInt().coerceIn(from + 1, 6)
    return Party(
        // Straight down, and wide enough that the grains spread over the card's
        // whole width as they fall instead of dropping in one column.
        angle = Angle.BOTTOM,
        spread = if (treatment.fountain) 150 else 200,
        // Barely any push: the fall is the gravity, not the throw.
        speed = 2f,
        maxSpeed = 7f,
        // No drag at all, so a grain keeps going once it starts.
        damping = 1f,
        size = listOf(
            Size(sizeInDp = from, mass = 0.5f),
            Size(sizeInDp = (from + to) / 2, mass = 0.7f),
            Size(sizeInDp = to, mass = 0.9f),
        ),
        colors = colours.map { it.toArgb() },
        shapes = listOf(Shape.Square, Shape.Circle),
        timeToLive = treatment.durationMs,
        // A grain thins out where it is when its time runs out.
        fadeOutEnabled = true,
        // The card's top edge, across its whole width: the pour starts above the
        // card's ceiling rather than at the top of the screen, and a single point
        // in the middle would read as a column down the card rather than as spice
        // over food. One emitter spread across the edge covers the width.
        position = Position.Relative(0.06, 0.0).between(Position.Relative(0.94, 0.0)),
        emitter = Emitter(treatment.emitMs.coerceAtLeast(600L)).max(treatment.count),
    )
}

/** The ring of the artwork's colour that opens out as the card lands. */
private const val LUCK_RING_MILLIS = 900L

/**
 * One of the three readings of the landing moment, as numbers rather than code.
 *
 * Eclipse holds the card in the dark first and then opens one slow, heavy
 * bloom; Fracture hits hard and breaks; Veil lets a long curtain of fine gold
 * come down. They differ only in palette, count, size, whether the pieces come
 * from the floor or the middle, how long the fountain takes to empty, how long
 * the whole thing lives, and how long it waits before starting - which is what
 * makes them three moods from one engine.
 */
private data class LandingTreatment(
    val count: Int,
    val sizeFrom: Float,
    val sizeTo: Float,
    val fountain: Boolean,
    val emitMs: Long,
    val durationMs: Long,
    val holdMs: Long,
    val palette: (androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color) -> List<androidx.compose.ui.graphics.Color>,
) {
    fun colours(accent: androidx.compose.ui.graphics.Color, primary: androidx.compose.ui.graphics.Color) =
        palette(accent, primary)

    companion object {
        /** The dark one: a held breath, then one slow bloom of embers. */
        private val ECLIPSE = LandingTreatment(
            count = 300,
            sizeFrom = 7f,
            sizeTo = 26f,
            fountain = false,
            emitMs = 1_600L,
            durationMs = 4_500L,
            holdMs = 500L,
        ) { accent, _ ->
            listOf(
                androidx.compose.ui.graphics.Color(0xFFFFC96B),
                androidx.compose.ui.graphics.Color(0xFFB07A2A),
                accent,
                androidx.compose.ui.graphics.Color(0xFF2A1B3D),
            )
        }

        /** The hard one: a flash and a shockwave, pieces thrown fast and short. */
        private val FRACTURE = LandingTreatment(
            count = 700,
            sizeFrom = 3f,
            sizeTo = 13f,
            fountain = true,
            emitMs = 2_000L,
            durationMs = 3_800L,
            holdMs = 0L,
        ) { accent, primary ->
            listOf(
                androidx.compose.ui.graphics.Color.White,
                androidx.compose.ui.graphics.Color(0xFFFFE3A8),
                androidx.compose.ui.graphics.Color(0xFFB3242B),
                accent,
                primary,
            )
        }

        /** The quiet one: a long curtain of fine gold, and nothing thrown. */
        private val VEIL = LandingTreatment(
            count = 620,
            sizeFrom = 2f,
            sizeTo = 7f,
            fountain = true,
            emitMs = 2_600L,
            durationMs = 6_000L,
            holdMs = 200L,
        ) { accent, _ ->
            listOf(
                androidx.compose.ui.graphics.Color(0xFFFFD479),
                androidx.compose.ui.graphics.Color(0xFFFFE9B8),
                accent,
            )
        }

        /** The fourth: embers climbing, warm and heavy. */
        private val EMBER = LandingTreatment(
            count = 460,
            sizeFrom = 4f,
            sizeTo = 18f,
            fountain = true,
            emitMs = 1_800L,
            durationMs = 5_000L,
            holdMs = 300L,
        ) { accent, _ ->
            listOf(
                androidx.compose.ui.graphics.Color(0xFFFF9E3D),
                androidx.compose.ui.graphics.Color(0xFFC7521B),
                androidx.compose.ui.graphics.Color(0xFFFFD9A0),
                accent,
            )
        }

        /** The fifth: cold shards, quick and sharp. */
        private val SHARDS = LandingTreatment(
            count = 650,
            sizeFrom = 2f,
            sizeTo = 11f,
            fountain = true,
            emitMs = 1_800L,
            durationMs = 3_200L,
            holdMs = 100L,
        ) { accent, primary ->
            listOf(
                androidx.compose.ui.graphics.Color(0xFFDCE9FF),
                androidx.compose.ui.graphics.Color.White,
                accent,
                primary,
            )
        }

        fun of(index: Int): LandingTreatment = when (index) {
            1 -> FRACTURE
            2 -> VEIL
            3 -> EMBER
            4 -> SHARDS
            else -> ECLIPSE
        }

        const val COUNT = 5
    }
}
