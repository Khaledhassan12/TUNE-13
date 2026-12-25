package khaled.hassan.tune13.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.HazeState
import khaled.hassan.tune13.data.luck.LuckCopy
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckPicker
import khaled.hassan.tune13.data.luck.LuckPick
import khaled.hassan.tune13.data.luck.LuckReason
import khaled.hassan.tune13.data.model.TopPick
import khaled.hassan.tune13.sharedui.resources.*
import khaled.hassan.tune13.ui.components.PAGE_GUTTER
import khaled.hassan.tune13.ui.components.liveMenuFrost
import khaled.hassan.tune13.ui.components.thumbnailBorder
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * What the Home card does when it is used, and the two things it shows besides
 * the pick: what it was drawn with, and whether there was anything to draw.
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
    /** The next pick, without a second ceremony. */
    val onAnother: () -> Unit,
    /**
     * What Home has already loaded, handed over by the page that has it, so a
     * listener with no history still has something to draw from.
     */
    val onFeed: (List<TopPick>) -> Unit,
) {
    /**
     * The seed the pick on the card was drawn with. The card's own wording —
     * the empty face's line, the reason under a title — is chosen from it, so
     * the sentence belongs to the pick it is shown with and moves on with the
     * next one.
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
     * The page's haze, which the card on Home is frosted from — null when the
     * app cannot or must not blur. Set by the card's controller, which is the
     * one place that knows both the page and the setting.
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
 * "Your luck today": one thing to play, drawn from what this device already
 * knows the listener listens to.
 *
 * Three faces — an invitation while nothing has been drawn, the pick itself
 * once there is one, and a quiet line for a listener there is nothing to offer
 * yet. The card is the whole of the feature on Home: the draw, the reason, a
 * way to play it and a way to ask for another, without a list to scroll and
 * without a question to answer.
 *
 * The card itself is the draw, always: a tap on it opens the ceremony and
 * draws again, whether or not a pick is already showing. The pick is the
 * card's face, not a thing that replaces it, so the way in never disappears
 * after the first draw. Playing and asking for another are their own two
 * actions inside it.
 *
 * The ceremony that reveals the first pick is the phone's own (see the app
 * module's reveal): this is what is left of it afterwards, and what the
 * desktop shows, where a 30-second spin over a page someone is reading would
 * be a nuisance rather than a moment.
 */
@Composable
fun LuckCard(
    pick: LuckPick?,
    onOpen: () -> Unit,
    onPlay: (LuckPick) -> Unit,
    onAnother: () -> Unit,
    modifier: Modifier = Modifier,
    /** The seed the pick was drawn with, which the card's wording is chosen from. */
    seed: Int = 0,
    /** A draw has finished and found nothing at all to offer — see `LuckCardActions.empty`. */
    empty: Boolean = false,
    /** The page's haze, which the card is frosted from — null when it cannot be. */
    haze: HazeState? = null,
) {
    Column(modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.luck_title), large = true)
        when {
            pick != null -> LuckPicked(pick, seed, haze, onOpen, onPlay, onAnother)
            // Nothing to offer: said plainly, and asking for nothing. A tap
            // here would open a ceremony over an empty hand.
            empty -> LuckNothing(seed, haze)
            else -> LuckInvitation(haze, onOpen)
        }
    }
}

/**
 * Nothing to offer yet: no history, and nothing on Home to fall back on either.
 *
 * Not a button and not an invitation. The line is one of several and changes
 * with the draw, because the one thing a card can do in this state is talk to
 * the person rather than wait for them to notice it has nothing.
 */
@Composable
private fun LuckNothing(seed: Int, haze: HazeState?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .thumbnailBorder(LUCK_SHAPE)
            .luckCardGlass(haze, LUCK_SHAPE)
            .padding(horizontal = 16.dp, vertical = 18.dp),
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

/** Nothing drawn yet: one row that says what tapping it does. */
@Composable
private fun LuckInvitation(haze: HazeState?, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .thumbnailBorder(LUCK_SHAPE)
            .luckCardGlass(haze, LUCK_SHAPE)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 20.dp),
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
            text = stringResource(Res.string.luck_draw),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The pick, as it stays on Home: what it is, why it came up, and the two things
 * to do about it.
 *
 * A tap anywhere on the card is another draw — the card is the entry point, and
 * the two pills inside it are the actions that belong to this pick.
 */
@Composable
private fun LuckPicked(
    pick: LuckPick,
    seed: Int,
    haze: HazeState?,
    onOpen: () -> Unit,
    onPlay: (LuckPick) -> Unit,
    onAnother: () -> Unit,
) {
    val candidate = pick.candidate
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .thumbnailBorder(LUCK_SHAPE)
            .luckCardGlass(haze, LUCK_SHAPE)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(LUCK_ART_SIZE)
                    .clip(LUCK_ART_SHAPE)
                    .thumbnailBorder(LUCK_ART_SHAPE)
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                if (candidate.artworkUrl != null) {
                    AsyncImage(
                        model = candidate.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = kindLabel(candidate.kind),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (candidate.subtitle.isNotBlank()) {
                    Text(
                        text = candidate.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = reasonLine(pick, seed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LuckPlayButton(actionLabel(candidate.kind)) { onPlay(pick) }
            Spacer(Modifier.width(8.dp))
            LuckAnotherButton(onAnother)
        }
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
private val LUCK_ART_SHAPE = RoundedCornerShape(12.dp)
private val LUCK_PILL_SHAPE = RoundedCornerShape(50)

/** The compact card's artwork, a row's height rather than a card's. */
private val LUCK_ART_SIZE = 72.dp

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
private val LUCK_MARK_HEIGHT = 36.dp

/** The box the mark's glow fills, wide enough that its edge is never visible. */
private val LUCK_MARK_BOX = 108.dp

/** How strong the mark's glow is: a shadow under it, never a light around it. */
private const val LUCK_MARK_GLOW_ALPHA = 0.18f

/** The second action's fill: the page's ink, faint enough to read as the quieter of the two. */
private const val LUCK_ANOTHER_FILL_ALPHA = 0.10f
