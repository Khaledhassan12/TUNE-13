package khaled.hassan.tune13.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import khaled.hassan.tune13.ui.components.BreathingGlow
import khaled.hassan.tune13.data.luck.LuckCopy
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckPicker
import khaled.hassan.tune13.data.luck.LuckPick
import khaled.hassan.tune13.data.luck.LuckReason
import khaled.hassan.tune13.data.model.TopPick
import khaled.hassan.tune13.sharedui.resources.*
import khaled.hassan.tune13.ui.components.MOTION_FRAME_GAP_MS
import khaled.hassan.tune13.ui.components.PAGE_GUTTER
import khaled.hassan.tune13.ui.components.liveMenuFrost
import khaled.hassan.tune13.ui.rememberReduceMotion
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.sin

/**
 * What the Home card does when it is used, and the state it shows: what the
 * last draw was made with, and whether there was anything to draw.
 *
 * One object rather than a handful of parameters, so the app's body threads a
 * single argument instead of five — that body is the largest method in the app
 * and has been over the JVM's 64 KB ceiling twice for adding arguments to it.
 * The card on Home already receives this object, so the rest of its state
 * travels with it and the body does not grow.
 */
@Stable
class LuckCardActions(
    /** Tapped anywhere on the card: draws again and opens the ceremony. */
    val onOpen: () -> Unit,
    /** The pick's own play action. */
    val onPlay: (LuckPick) -> Unit,
    /**
     * What Home has already loaded, handed over by the page that has it, so a
     * listener with no history still has something to draw from.
     */
    val onFeed: (List<TopPick>) -> Unit,
) {
    /**
     * The seed the last draw was made with. The card's own wording is chosen
     * from it — the empty face's line here, the reason under a title on the
     * reveal — so a sentence belongs to the pick it is shown with and moves on
     * with the next one.
     */
    var seed: Int by mutableStateOf(0)
        private set

    /**
     * Whether a draw has finished and come back with nothing to offer at all:
     * no history, and nothing on Home to fall back on either. That is the one
     * state the card says so in, rather than inviting a tap that cannot land.
     */
    var empty: Boolean by mutableStateOf(false)
        private set

    /**
     * The page's haze. The card on Home no longer frosts from it — it has no
     * surface to frost (see [LuckCard]) — so this is what the ceremony's own
     * card blurs with. Set by the card's controller, which is the one place
     * that knows both the page and the setting.
     */
    var haze: HazeState? by mutableStateOf(null)
        private set

    /** Told by the card's controller after every draw. */
    fun drawn(seed: Int, empty: Boolean) {
        this.seed = seed
        this.empty = empty
    }

    /** Told by the card's controller whenever what it may blur with changes. */
    fun frostedFrom(haze: HazeState?) {
        this.haze = haze
    }
}

/**
 * "Your luck today": the way into the draw, and nothing about what it will be.
 *
 * Two faces — the mark at the card's leading edge with the tap prompt beside it
 * and the card's two actions under them, and a quiet line for a listener there
 * is nothing to offer yet. The card never carries the pick. Showing it here is
 * what spoiled the ceremony: the card sits on Home all day, so a pick on it is
 * the answer before the question, and the reveal is left with nothing to
 * reveal. The pick exists on the reveal card and nowhere else, and every tap
 * draws a fresh one.
 *
 * ## No surface
 *
 * The card is not a panel: it has no fill, no frost and no outline. What it
 * has instead is light — the mark's own colours around it; in dark theme, a
 * blue pool and shade under the card, and in light theme, a soft violet halo
 * against the bare page. The glass it used to be frosted from is the ceremony's
 * alone; on Home a slab under a mark made the card read as another shelf tile
 * rather than as the one thing on the page that is alive. Nothing here may paint
 * a background, and [haze] is left for the caller only.
 */
@Composable
fun LuckCard(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    /** The seed the last draw was made with, which the card's wording is chosen from. */
    seed: Int = 0,
    /** A draw has finished and found nothing at all to offer — see `LuckCardActions.empty`. */
    empty: Boolean = false,
    /**
     * The page's haze, kept for the caller and unused here: the card has no
     * surface to frost (see the note above). The controller still hands it over
     * and the ceremony still frosts its own card with it, so the parameter
     * stays until that plumbing is tidied in one go.
     */
    @Suppress("UNUSED_PARAMETER") haze: HazeState? = null,
    /**
     * The mark lit by the breathing glow from the Listen Together page. False
     * draws the halo the card carried before it, which is only for the render
     * that puts the two side by side for him to choose.
     */
    breathingMark: Boolean = true,
    /**
     * The same light held inside the mark's own bounds: it does not grow past
     * the icon at all, which is the tighter of the two variants drawn for him
     * to choose between.
     */
    tightMark: Boolean = false,
    /**
     * The tight light drawn as a gradient alone, with no blur and no clip: it
     * fades to nothing inside the mark's own box, so there is no cut edge to
     * see and nothing to spill.
     */
    softMark: Boolean = false,
) {
    Column(modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.luck_title), large = true)
        // Nothing to offer: said plainly, and asking for nothing. A tap there
        // would open a ceremony over an empty hand.
        if (empty) LuckNothing(seed) else LuckInvitation(onOpen, breathingMark, tightMark, softMark)
    }
}

/**
 * Nothing to offer yet: no history, and nothing on Home to fall back on either.
 *
 * Not a button and not an invitation. The line is one of several and changes
 * with the draw, because the one thing a card can do in this state is talk to
 * the person rather than wait for them to notice it has nothing.
 *
 * The same no-surface rule as the invitation, and the same inset, so the two
 * faces sit on the page in the same place.
 */
@Composable
private fun LuckNothing(seed: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER + 16.dp, end = PAGE_GUTTER + 16.dp, top = 18.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Casino,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = emptyLine(seed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The way in: the app's mark at the card's leading edge, the prompt beside it,
 * and the card's two actions under them.
 *
 * Nothing of the pick is on it, and nothing of the reason — the card is the
 * door to the ceremony, and everything the ceremony is for stays behind it.
 *
 * The two pills are here rather than only on the card that lands because they
 * are the feature's controls, not the pick's: 1.18.3 hid the pick from Home
 * and the actions went with it, which left the card with a mark and no way to
 * do anything but tap the whole of it. With nothing revealed yet, both of them
 * open the ceremony, and they only part company on the card it lands on, where
 * play starts the song and another deals the next one.
 *
 * The shape is the one the card had before the ceremony took the pick off Home:
 * the mark at the side, its line beside it, the two actions on their own row
 * under the mark's edge — rather than everything stacked and centred, which is
 * a poster, not a row of a feed. The whole card is the tap; the pills are the
 * two things it can do.
 *
 * Both pills keep to the card's plain leading edge, where nothing of the glow
 * reaches: "Another" is the quieter of the two and is drawn in a 10% wash of
 * the page's ink, legible on the page but not over the mark's colour.
 */
@Composable
private fun LuckInvitation(
    onOpen: () -> Unit,
    breathingMark: Boolean = true,
    tightMark: Boolean = false,
    softMark: Boolean = false,
) {
    // One clock for the whole card: the light breathes, the mark breathes with
    // it and leans on a slower period, and the two are never quite in step, so
    // the card reads as alive rather than as a loop.
    val lightTheme = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    // The mark is at the card's leading edge, so which side the card's light
    // belongs on is the layout's answer, not the drawing's: read here rather
    // than in the draw, where a raw width fraction always means the left.
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val clock = luckClock()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            // The light goes down first and outside the clip, so it spills past
            // the card's own edge into the page's gutter the way a real glow
            // would. Nothing of it is a surface: it is drawn on the page. Cut to
            // the card's size once, then only its alpha moves per frame.
            .drawWithCache {
                val lights = LuckLights(size, lightTheme, mirrored)
                onDrawBehind { drawLuckLight(lights, clock.value) }
            }
            .clip(LUCK_SHAPE)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LuckMark(clock, breathingMark, tightMark, softMark)
            Spacer(Modifier.width(16.dp))
            Text(
                text = stringResource(Res.string.luck_draw),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(14.dp))
        // The pills on their own row, at the card's leading edge: at the largest
        // system font the two together are wider than a narrow phone's card, so
        // a row that carried them beside the mark would have to wrap and grow
        // the card. Measured with the row filling the width, the second pill
        // gets what the first leaves and its label shortens, so nothing leaves
        // the card.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LuckPlayButton(stringResource(Res.string.luck_play), onOpen)
            Spacer(Modifier.width(10.dp))
            LuckAnotherButton(onOpen)
        }
    }
}

/**
 * The app's mark in the two colours it is drawn in, rather than in the page's
 * ink: the one thing on the card that is the brand rather than the interface.
 *
 * The drawable is a single white path, so the colours are laid over it and kept
 * only where the path is: an offscreen layer, then the gradient drawn through
 * it. That is what makes the mark itself the coloured thing, rather than a
 * gradient with a hole in it.
 *
 * It is the card's pulse. A breath on [LUCK_MARK_BREATH] and a lean on the
 * slower [LUCK_MARK_SWAY_SECONDS] run on the card's clock. The mark's own halo
 * follows its breath; in dark theme a blue pool sits under it, while the violet
 * aura behind the mark follows a slower period so the two never come back into
 * step and read as a spinner. Both clocks are read inside the layer, so a frame
 * costs the mark's own redraw and never the card's.
 */
@Composable
private fun LuckMark(
    clock: State<Float>,
    breathingMark: Boolean = true,
    tightMark: Boolean = false,
    softMark: Boolean = false,
) {
    val brush = remember { Brush.verticalGradient(listOf(LUCK_MARK_TOP, LUCK_MARK_BOTTOM)) }
    Box(
        modifier = Modifier
            .size(LUCK_MARK_HOME_BOX)
            .graphicsLayer {
                val breath = pulseAt(clock.value, LUCK_BREATH_SECONDS)
                val scale = 1f + LUCK_MARK_BREATH * breath
                scaleX = scale
                scaleY = scale
                rotationZ = LUCK_MARK_SWAY * pulseAt(clock.value, LUCK_MARK_SWAY_SECONDS)
            },
        contentAlignment = Alignment.Center,
    ) {
        // The mark's own light, in the same two colours and on the same breath,
        // so the mark looks lit rather than pasted on. A circle rather than a
        // disc with an edge: nothing on this card may draw a line.
        // The same light that breathes behind the listener's face on the
        // Listen Together page, not a second one written to look like it.
        //
        // Smaller, and cut to this box: the mark sits in a card's corner, and
        // light spreading the way it does on that page would run past the icon
        // and read as a shadow jumping about. The spread and the fade are
        // narrowed for the same reason, and the blur is half of it.
        if (breathingMark && softMark) {
            // No blur and no clip: the gradient's own last stop is transparent,
            // so the light fades out before the box ends. That is what removes
            // the cut edge and the smear the clip left on the other side.
            BreathingGlow(
                glow = LUCK_MARK_TOP,
                modifier = Modifier.fillMaxSize(),
                spreadFrom = 1f,
                spreadTo = 1f,
                alphaFrom = 0.34f,
                alphaTo = 0.52f,
                blur = null,
                clipToBounds = false,
            )
        } else if (breathingMark && tightMark) {
            // Held inside the mark's own box: no growth at all, so the light
            // never reaches past the icon, and a smaller blur so it does not
            // smear at the edge of the clip.
            BreathingGlow(
                glow = LUCK_MARK_TOP,
                modifier = Modifier.fillMaxSize(),
                spreadFrom = 1f,
                spreadTo = 1f,
                alphaFrom = 0.34f,
                alphaTo = 0.52f,
                blur = 9.dp,
                clipToBounds = true,
            )
        } else if (breathingMark) {
            BreathingGlow(
                glow = LUCK_MARK_TOP,
                modifier = Modifier.fillMaxSize(),
                spreadFrom = 0.96f,
                spreadTo = 1.06f,
                alphaFrom = 0.28f,
                alphaTo = 0.44f,
                blur = 14.dp,
                clipToBounds = true,
            )
        } else {
            // What the card carried before, kept only so the two can be drawn
            // side by side while he chooses.
            Canvas(Modifier.fillMaxSize()) {
                val pulse = 0.5f + 0.5f * pulseAt(clock.value, LUCK_BREATH_SECONDS)
                drawCircle(
                    brush = LuckMarkHaloBrush,
                    radius = size.minDimension * 0.5f,
                    alpha = LUCK_MARK_HALO_ALPHA + LUCK_MARK_HALO_SPAN * pulse,
                )
            }
        }
        Box(
            modifier = Modifier
                .width(LUCK_MARK_HOME_WIDTH)
                .aspectRatio(LUCK_MARK_ASPECT)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            Icon(
                painter = painterResource(Res.drawable.ic_logo),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.fillMaxSize(),
            )
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(brush = brush, blendMode = BlendMode.SrcIn) },
            )
        }
    }
}

/**
 * The card's clock, in seconds since it started.
 *
 * One number every moving part is worked out from, so there is one loop to
 * start and stop rather than three that could drift apart. It holds still — and
 * starts again from where it was — while Home isn't being looked at
 * ([LocalArtworkMotion]), while the page is being scrolled
 * ([LocalArtworkScrolling]) and when the listener has asked the app for less
 * motion. Read it inside a draw or a layer block, never in the composition: a
 * frame then redraws one canvas instead of recomposing the card.
 */
@Composable
private fun luckClock(): State<Float> {
    val seconds = remember { mutableFloatStateOf(0f) }
    val running = LocalArtworkMotion.current && !rememberReduceMotion()
    val scrolling = LocalArtworkScrolling.current
    LaunchedEffect(running, scrolling) {
        if (!running) return@LaunchedEffect
        var last = Long.MIN_VALUE
        while (true) {
            if (scrolling()) {
                // No frames asked for until the scroll is over, so nothing is
                // redrawn; the time spent waiting isn't counted.
                snapshotFlow { scrolling() }.first { !it }
                last = Long.MIN_VALUE
            }
            withFrameNanos { now ->
                if (last != Long.MIN_VALUE) {
                    seconds.floatValue += (now - last) / 1_000_000_000f
                }
                last = now
            }
            // A four-second breath doesn't need every vsync, and each frame of
            // it is a redraw of the light under a translucent page.
            delay(MOTION_FRAME_GAP_MS)
        }
    }
    return seconds
}

/** A sine of [seconds] on a [period] of its own, -1 to 1. */
private fun pulseAt(seconds: Float, period: Float): Float =
    sin(2f * PI.toFloat() * (seconds % period) / period)

/**
 * Theme-aware light on the card's bare page. The violet aura stays around the
 * mark in both themes; the blue pool and black shade beneath the card are drawn
 * only in dark mode, where they reinforce the mark's light. In light mode there
 * is no card surface to lift, so no under-card effect is drawn.
 *
 * The glow stays at the card's leading top, away from the two pills below it.
 * "Another" is a quiet 10% wash of the page's ink and remains distinct from
 * the mark's colour.
 *
 * Every shape is an ellipse faded to nothing at its own edge: a light cut off at
 * the card's corner radius would draw the outline this card must not have.
 */
private class LuckLights(size: Size, val lightTheme: Boolean, mirrored: Boolean = false) {
    val poolCentre = Offset(size.width * 0.5f, size.height * LUCK_POOL_CENTRE_Y)
    val poolRadius = size.width * LUCK_POOL_RX
    val poolSquash = size.height * LUCK_POOL_RY / poolRadius
    val poolBrush = softBrush(LUCK_MARK_BOTTOM, poolCentre, poolRadius)

    val shadeCentre = Offset(size.width * 0.5f, size.height * LUCK_SHADE_CENTRE_Y)
    val shadeRadius = size.width * LUCK_SHADE_RX
    val shadeSquash = size.height * LUCK_SHADE_RY / shadeRadius
    val shadeBrush = softBrush(Color.Black, shadeCentre, shadeRadius)

    /**
     * Where the mark's glow sits across the card: at the leading edge, which is
     * the left in a left-to-right layout and the right in a right-to-left one.
     * The pool and the shade are centred and need no mirroring; this is the one
     * light on the card that is not, so it is the one that has to follow the
     * layout rather than the width.
     */
    val auraCentre = Offset(
        size.width * (if (mirrored) 1f - LUCK_AURA_CENTRE_X else LUCK_AURA_CENTRE_X),
        size.height * LUCK_AURA_CENTRE_Y,
    )
    val auraRadius = size.width * LUCK_AURA_RX
    val auraSquash = size.height * LUCK_AURA_RY / auraRadius
    val auraBrush = softBrush(LUCK_MARK_TOP, auraCentre, auraRadius)

    /** The aura's lean, mirrored with it so it leans away from the card's edge in both. */
    val auraSwing = if (mirrored) -LUCK_AURA_SWING else LUCK_AURA_SWING
}

/**
 * A light with no edge: [colour] at its centre, a third of it halfway out, and
 * nothing at all at [radius].
 *
 * The centre and the radius are given rather than left to the drawing call,
 * because a radial gradient left to itself centres on the whole surface it is
 * drawn into — which on this card is the card, not the mark.
 */
private fun softBrush(colour: Color, centre: Offset, radius: Float): Brush = Brush.radialGradient(
    0f to colour,
    0.5f to colour.copy(alpha = 0.35f),
    1f to Color.Transparent,
    center = centre,
    radius = radius,
)

/** The card's lights under everything it says; pool and shade belong to dark mode. */
private fun DrawScope.drawLuckLight(lights: LuckLights, seconds: Float) {
    val breath = 0.5f + 0.5f * pulseAt(seconds, LUCK_BREATH_SECONDS)
    if (!lights.lightTheme) {
        drawSoft(lights.poolCentre, lights.poolRadius, lights.poolSquash, lights.poolBrush, LUCK_POOL_ALPHA)
        drawSoft(lights.shadeCentre, lights.shadeRadius, lights.shadeSquash, lights.shadeBrush, LUCK_SHADE_ALPHA)
    }
    // The glow around the mark, on the other half of the breath, and swinging
    // slowly on a period of its own so it is never quite where it was.
    val swing = lights.auraSwing * pulseAt(seconds, LUCK_AURA_SWING_SECONDS)
    val alpha = LUCK_AURA_ALPHA * (0.55f + 0.45f * (1f - breath))
    withTransform({ rotate(swing, pivot = lights.auraCentre) }) {
        drawSoft(lights.auraCentre, lights.auraRadius, lights.auraSquash, lights.auraBrush, alpha)
    }
}

/** One soft light: [brush] drawn as an ellipse [radius] wide and squashed by [squash]. */
private fun DrawScope.drawSoft(
    centre: Offset,
    radius: Float,
    squash: Float,
    brush: Brush,
    alpha: Float,
) {
    if (alpha <= 0f || radius <= 0f || squash <= 0f) return
    withTransform({ scale(1f, squash, pivot = centre) }) {
        drawCircle(brush = brush, radius = radius, center = centre, alpha = alpha)
    }
}

/**
 * The face the card carries while it spins: the feature's name, and nothing
 * that would give the result away before the card has settled.
 */
@Composable
fun LuckSpinningFace(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(LUCK_REVEAL_SHAPE)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The app's own mark, with a soft pool of the page's ink behind it so it
        // lifts off the card rather than lying flat on it. The glow is the
        // surface's own colour at low alpha — a shadow, not a light.
        val ink = MaterialTheme.colorScheme.onSurface
        val glow = remember(ink) {
            Brush.radialGradient(
                0f to ink.copy(alpha = LUCK_MARK_GLOW_ALPHA),
                0.55f to ink.copy(alpha = LUCK_MARK_GLOW_ALPHA * 0.4f),
                1f to Color.Transparent,
            )
        }
        Box(Modifier.size(LUCK_MARK_BOX), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { drawCircle(brush = glow) }
            Icon(
                painter = painterResource(Res.drawable.ic_logo),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.height(LUCK_MARK_HEIGHT).width(LUCK_MARK_WIDTH),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(Res.string.luck_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The face the card lands on: what it is, why, and what to do with it. */
@Composable
fun LuckResultFace(
    pick: LuckPick,
    onPlay: (LuckPick) -> Unit,
    onAnother: () -> Unit,
    modifier: Modifier = Modifier,
    /** The seed the pick was drawn with, which its reason line is chosen from. */
    seed: Int = 0,
    /**
     * How far through being dealt the card is, 0 to 1, read inside each block's
     * own layer so the deal costs no recomposition. `{ 1f }` for a caller that
     * has already arrived.
     */
    assemble: () -> Float = { 1f },
) {
    val candidate = pick.candidate
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(LUCK_REVEAL_SHAPE),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .dealt(assemble, step = 0)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.luck_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = kindLabel(candidate.kind),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f).dealt(assemble, step = 0)) {
            if (candidate.artworkUrl != null) {
                AsyncImage(
                    model = candidate.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.padding(18.dp)) {
            Text(
                text = candidate.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.dealt(assemble, step = 1),
            )
            if (candidate.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = candidate.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.dealt(assemble, step = 2),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = reasonLine(pick, seed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.dealt(assemble, step = 3),
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.dealt(assemble, step = 4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LuckPlayButton(actionLabel(candidate.kind)) { onPlay(pick) }
                Spacer(Modifier.width(10.dp))
                LuckAnotherButton(onAnother)
            }
        }
    }
}

/** The one action that starts it. A book continues rather than plays. */
@Composable
private fun LuckPlayButton(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(LUCK_PILL_SHAPE)
            .background(MaterialTheme.colorScheme.onSurface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.surface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Draw again, without a second ceremony — the reveal has already happened.
 *
 * A translucent pill rather than a bare label: it sits beside the play pill as
 * the second of the card's two actions, quieter than that one but the same
 * kind of thing.
 */
@Composable
private fun LuckAnotherButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(LUCK_PILL_SHAPE)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = LUCK_ANOTHER_FILL_ALPHA))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Casino,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(Res.string.luck_another),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun kindLabel(kind: LuckKind): String = stringResource(
    when (kind) {
        LuckKind.SONG -> Res.string.luck_kind_song
        LuckKind.ALBUM -> Res.string.luck_kind_album
        LuckKind.EPISODE -> Res.string.luck_kind_episode
        LuckKind.CHAPTER -> Res.string.luck_kind_chapter
    },
)

/**
 * The line under the title, in the listener's own terms.
 *
 * Each of these is a claim about their history, so the picker only makes the
 * one its numbers support — see [khaled.hassan.tune13.data.luck.LuckPicker].
 *
 * Four of the five reasons have two wordings and the draw's seed chooses
 * between them, so the card does not say the same sentence every time it makes
 * the same claim. "Played a lot" is the exception: it is granted on whole plays
 * *or* on hours, and "because you play it a lot" is a lie about a single long
 * listen — so that one is chosen by which number earned it, and the seed has
 * nothing to say about it.
 */
@Composable
private fun reasonLine(pick: LuckPick, seed: Int): String {
    val reason = pick.reason
    val variant = if (reason == LuckReason.OFTEN) {
        if (pick.candidate.plays >= LuckPicker.OFTEN_PLAYS) 0 else 1
    } else {
        LuckCopy.reasonVariant(seed, reason)
    }
    return stringResource(
        when (reason) {
            LuckReason.OFTEN -> if (variant == 1) Res.string.luck_why_often_2 else Res.string.luck_why_often_1
            LuckReason.HEARD -> if (variant == 1) Res.string.luck_why_heard_2 else Res.string.luck_why_heard_1
            LuckReason.REDISCOVERED ->
                if (variant == 1) Res.string.luck_why_rediscovered_2 else Res.string.luck_why_rediscovered_1
            LuckReason.CONTINUE ->
                if (variant == 1) Res.string.luck_why_continue_2 else Res.string.luck_why_continue_1
            LuckReason.TODAY -> if (variant == 1) Res.string.luck_why_today_2 else Res.string.luck_why_today_1
        },
    )
}

/** The empty card's line for [seed] — see [LuckCopy.emptyLine]. */
@Composable
private fun emptyLine(seed: Int): String = stringResource(
    when (LuckCopy.emptyLine(seed)) {
        0 -> Res.string.luck_empty_1
        1 -> Res.string.luck_empty_2
        2 -> Res.string.luck_empty_3
        3 -> Res.string.luck_empty_4
        4 -> Res.string.luck_empty_5
        else -> Res.string.luck_empty_6
    },
)

@Composable
private fun actionLabel(kind: LuckKind): String = stringResource(
    if (kind == LuckKind.CHAPTER) Res.string.luck_resume else Res.string.luck_play,
)

/**
 * The card's material, on Home and in the ceremony alike: what is behind it,
 * blurred, carried through the card's own colour — the frost the app's panels
 * are made of.
 *
 * [haze] is the page's own haze, which every frosted alert on a page samples.
 * Null where there is none to sample, or where the app has turned dynamic blur
 * off, and then the card is the same colour at [LUCK_PLAIN_FILL_ALPHA] — still
 * translucent, never the solid slab it used to be.
 *
 * [liveMenuFrost] rather than a plain effect because the card on Home sits
 * *inside* the page's haze source, in the list it is part of, and Haze refuses
 * to draw an effect nested in its own source unless the effect says it may.
 * That is the same case as the player's bars over its lists, and the same
 * answer: `canDrawArea`, from the app's own frost rather than a second one.
 *
 * ## No path from here to a slab
 *
 * The card on Home may or may not get its blur — nested in the source it
 * samples, the effect can be refused, and it can end up blurring a copy of the
 * list it is drawn in. So every layer this puts down is see-through on its own:
 * the fill under the frost, the slab over it, and the tint Haze falls back to
 * when it cannot draw, which is the opaque colour the app's panels leave and
 * the one thing the card must never be. Frost, or a see-through card. There is
 * no third outcome.
 *
 * Not the player's recorded backdrop: that is only recorded while the Liquid
 * Glass setting is on, and the card is glass whether or not that switch is.
 */
@Composable
fun Modifier.luckCardGlass(
    haze: HazeState?,
    shape: Shape = LUCK_REVEAL_SHAPE,
    /**
     * The colour the glass takes on, mixed into its own slab rather than laid
     * over it. See [tintMix].
     */
    tint: Color = Color.Transparent,
    /** How far the slab has moved toward [tint], 0 to 1. */
    tintMix: Float = 0f,
): Modifier {
    val fill = MaterialTheme.colorScheme.surface
    // The slab's colour moves; its alpha does not. That is the whole point:
    // the page behind is seen through exactly as much as it was before the
    // card had a colour, because what changed is the hue of the layer it is
    // seen through, not how much of that layer there is.
    // A pick with no artwork has no tint at all, and gets no colour from this:
    // transparent means the slab is left exactly as it was.
    val slab = if (tintMix <= 0f || tint.alpha == 0f) {
        fill
    } else {
        lerp(fill, tint.copy(alpha = 1f), tintMix * LUCK_TINT_SHARE)
    }
    val style = remember(slab) {
        HazeStyle(
            backgroundColor = slab.copy(alpha = LUCK_PLAIN_FILL_ALPHA),
            tints = listOf(HazeTint(slab.copy(alpha = LUCK_FROST_ALPHA))),
            blurRadius = LUCK_FROST_BLUR,
            noiseFactor = 0f,
            fallbackTint = HazeTint(slab.copy(alpha = LUCK_PLAIN_FILL_ALPHA)),
        )
    }
    return this
        .clip(shape)
        // Under the frost as well as through it: a card that cannot blur is
        // still a card, and never a hole in the page.
        .background(slab.copy(alpha = LUCK_PLAIN_FILL_ALPHA))
        .then(if (haze != null) Modifier.liveMenuFrost(haze, style) else Modifier)
}

/**
 * How long the result takes to be dealt, once the card has become a card.
 *
 * Five steps, [LUCK_STEP_GAP_MILLIS] apart, each rising over [LUCK_STEP_MILLIS]:
 * the artwork and the card's own name, then the title, the artist, the reason,
 * and the two actions. The last lands just inside the end of the deal, so the
 * card reads as being laid down rather than as fading in.
 */
const val LUCK_ASSEMBLE_MILLIS = 620
private const val LUCK_STEP_GAP_MILLIS = 66
private const val LUCK_STEP_MILLIS = 200

/** How far a block rises as it arrives. */
private val LUCK_STEP_RISE = 14.dp

/**
 * How far into its own arrival the block at [step] is, eased.
 *
 * One clock for the whole deal: each block reads the same value and works out
 * its own part of it, so five things can arrive in order without five
 * animations to keep in step.
 */
private fun dealtAt(progress: Float, step: Int): Float {
    val start = step * LUCK_STEP_GAP_MILLIS.toFloat()
    val span = LUCK_STEP_MILLIS.toFloat()
    val p = ((progress * LUCK_ASSEMBLE_MILLIS - start) / span).coerceIn(0f, 1f)
    return p * p * (3f - 2f * p)
}

/** Lays one block down as part of the deal: a short rise and a fade, deferred. */
private fun Modifier.dealt(assemble: () -> Float, step: Int): Modifier = graphicsLayer {
    val p = dealtAt(assemble(), step)
    alpha = p
    translationY = (1f - p) * LUCK_STEP_RISE.toPx()
}

private val LUCK_SHAPE = RoundedCornerShape(20.dp)
private val LUCK_REVEAL_SHAPE = RoundedCornerShape(28.dp)
private val LUCK_PILL_SHAPE = RoundedCornerShape(50)

/** How much of the card's own colour sits over the blur: enough to read on, thin enough to see through. */
private const val LUCK_FROST_ALPHA = 0.62f

/**
 * The card's fill where it cannot blur, and what Haze falls back to when it
 * cannot draw: the page has to stay visible through it, or the card is the slab
 * this feature was fixed for.
 */
private const val LUCK_PLAIN_FILL_ALPHA = 0.72f

/**
 * How far the slab itself moves toward the artwork's colour.
 *
 * The slab sits at [LUCK_FROST_ALPHA] over the blur, so a share of the slab is
 * worth that share of the frost: at 0.24 the card carries about a sixth of the
 * cover's colour, which is as much as the artist line can afford. The line is
 * set in [MaterialTheme.colorScheme.onSurfaceVariant], which is already only
 * 6.0:1 on the neutral card, so the tint is what decides whether it clears 4.5.
 */
private const val LUCK_TINT_SHARE = 0.24f

/** The frost's radius, the same as the app's panels. */
private val LUCK_FROST_BLUR = 24.dp

/** The mark on the spinning card, a little larger than a caption's logo. */
private val LUCK_MARK_WIDTH = 54.dp

/** The mark's box on Home: room around the ink for its own light to fade out in. */
private val LUCK_MARK_HOME_BOX = 64.dp

/** The mark on Home, a little larger than the ceremony's caption mark. */
private val LUCK_MARK_HOME_WIDTH = 44.dp

/** One breath of the card's light, and how far the mark moves with it. */
private const val LUCK_BREATH_SECONDS = 4.4f
private const val LUCK_MARK_BREATH = 0.05f

/** The mark's lean, on a period of its own so the two never settle into step. */
private const val LUCK_MARK_SWAY_SECONDS = 7.3f
private const val LUCK_MARK_SWAY = 3f

/** How strong the mark's own halo is, at the bottom and the top of its breath. */
private const val LUCK_MARK_HALO_ALPHA = 0.22f
private const val LUCK_MARK_HALO_SPAN = 0.16f

/** The pool under the card: wide and flat, so the page reads as lit, not shaped. */
private const val LUCK_POOL_CENTRE_Y = 1.02f
private const val LUCK_POOL_RX = 0.62f
private const val LUCK_POOL_RY = 0.34f
private const val LUCK_POOL_ALPHA = 0.07f

/** The shadow the card throws into that pool, just under its own edge. */
private const val LUCK_SHADE_CENTRE_Y = 1.04f
private const val LUCK_SHADE_RX = 0.46f
private const val LUCK_SHADE_RY = 0.13f
private const val LUCK_SHADE_ALPHA = 0.65f

/** The glow around the mark: where it sits, how wide, and how far it swings. */
private const val LUCK_AURA_CENTRE_X = 0.16f
private const val LUCK_AURA_CENTRE_Y = 0.33f
private const val LUCK_AURA_RX = 0.36f
private const val LUCK_AURA_RY = 0.34f
private const val LUCK_AURA_ALPHA = 0.34f
private const val LUCK_AURA_SWING_SECONDS = 11.7f
private const val LUCK_AURA_SWING = 8f

/** ic_logo's viewport, 730 x 484. */
private const val LUCK_MARK_ASPECT = 730f / 484f

/** The two colours the mark is drawn in, top to bottom. */
private val LUCK_MARK_TOP = Color(0xFFA357F7)
private val LUCK_MARK_BOTTOM = Color(0xFF417FF6)
private val LUCK_MARK_HEIGHT = 36.dp

/** The box the mark's glow fills, wide enough that its edge is never visible. */
private val LUCK_MARK_BOX = 108.dp

/** How strong the mark's glow is: a shadow under it, never a light around it. */
private const val LUCK_MARK_GLOW_ALPHA = 0.18f

/** The second action's fill: the page's ink, faint enough to read as the quieter of the two. */
private const val LUCK_ANOTHER_FILL_ALPHA = 0.10f

/**
 * The mark's own halo. It is drawn into a canvas the size of the mark's box,
 * and a radial gradient left to itself centres on the surface it is drawn into
 * and fills it, which is exactly the circle the mark's light is.
 */
private val LuckMarkHaloBrush = Brush.radialGradient(
    0f to LUCK_MARK_TOP,
    0.5f to LUCK_MARK_BOTTOM.copy(alpha = 0.30f),
    1f to Color.Transparent,
)
