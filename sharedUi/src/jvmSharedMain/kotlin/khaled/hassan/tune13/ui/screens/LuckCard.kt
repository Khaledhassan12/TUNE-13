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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckPick
import khaled.hassan.tune13.data.luck.LuckReason
import khaled.hassan.tune13.sharedui.resources.*
import khaled.hassan.tune13.ui.components.PAGE_GUTTER
import khaled.hassan.tune13.ui.components.thumbnailBorder
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * What the Home card does when it is used: another draw, this pick played, or
 * the next one asked for.
 *
 * One object rather than three parameters so the screen's call site stays a
 * single line — the app's body is the largest method in it and every lambda
 * threaded through it is bytecode it does not have room for.
 */
@Immutable
class LuckCardActions(
    /** Tapped anywhere on the card: draws again and opens the ceremony. */
    val onOpen: () -> Unit,
    /** The pick's own play action. */
    val onPlay: (LuckPick) -> Unit,
    /** The next pick, without a second ceremony. */
    val onAnother: () -> Unit,
)

/**
 * "Your luck today": one thing to play, drawn from what this device already
 * knows the listener listens to.
 *
 * Two faces and no third — an invitation while nothing has been drawn, and the
 * pick itself once there is one. The card is the whole of the feature on Home:
 * the draw, the reason, a way to play it and a way to ask for another, without
 * a list to scroll and without a question to answer.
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
) {
    Column(modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.luck_title), large = true)
        if (pick == null) {
            LuckInvitation(onOpen)
        } else {
            LuckPicked(pick, onOpen, onPlay, onAnother)
        }
    }
}

/** Nothing drawn yet: one row that says what tapping it does. */
@Composable
private fun LuckInvitation(onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .clip(LUCK_SHAPE)
            .thumbnailBorder(LUCK_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceVariant)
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
    onOpen: () -> Unit,
    onPlay: (LuckPick) -> Unit,
    onAnother: () -> Unit,
) {
    val candidate = pick.candidate
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .clip(LUCK_SHAPE)
            .thumbnailBorder(LUCK_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceVariant)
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
                    text = reasonLine(pick.reason),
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
            .background(MaterialTheme.colorScheme.surfaceVariant)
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
) {
    val candidate = pick.candidate
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(LUCK_REVEAL_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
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
        Box(Modifier.fillMaxWidth().weight(1f)) {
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
            )
            if (candidate.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = candidate.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = reasonLine(pick.reason),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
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
 */
@Composable
private fun reasonLine(reason: LuckReason): String = stringResource(
    when (reason) {
        LuckReason.OFTEN -> Res.string.luck_why_often
        LuckReason.HEARD -> Res.string.luck_why_heard
        LuckReason.REDISCOVERED -> Res.string.luck_why_rediscovered
        LuckReason.CONTINUE -> Res.string.luck_why_continue
    },
)

@Composable
private fun actionLabel(kind: LuckKind): String = stringResource(
    if (kind == LuckKind.CHAPTER) Res.string.luck_resume else Res.string.luck_play,
)

private val LUCK_SHAPE = RoundedCornerShape(20.dp)
private val LUCK_REVEAL_SHAPE = RoundedCornerShape(28.dp)
private val LUCK_ART_SHAPE = RoundedCornerShape(12.dp)
private val LUCK_PILL_SHAPE = RoundedCornerShape(50)

/** The compact card's artwork, a row's height rather than a card's. */
private val LUCK_ART_SIZE = 72.dp

/** The mark on the spinning card, a little larger than a caption's logo. */
private val LUCK_MARK_WIDTH = 54.dp
private val LUCK_MARK_HEIGHT = 36.dp

/** The box the mark's glow fills, wide enough that its edge is never visible. */
private val LUCK_MARK_BOX = 108.dp

/** How strong the mark's glow is: a shadow under it, never a light around it. */
private const val LUCK_MARK_GLOW_ALPHA = 0.18f

/** The second action's fill: the page's ink, faint enough to read as the quieter of the two. */
private const val LUCK_ANOTHER_FILL_ALPHA = 0.10f
