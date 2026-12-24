/*
 * Copyright (C) 2026 Melo Project
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 *
 * Ported from Melo's presentation/components: MeloPageScaffold and MeloTopBar (MeloSurfaces.kt),
 * MeloTextField (MeloIosControls.kt), MeloButton and MeloIconButton (MeloControls.kt),
 * MeloSectionHeader (MeloHeadings.kt), SmartImage (SmartImage.kt) and ListeningStates.kt.
 *
 * What changed: these are the variants the audiobooks pages call, not the whole files. Melo's
 * theme extensions (label, secondaryLabel), its design switch, its icon set and its image cache
 * are not carried over; the colours come from this app's MaterialTheme, the icons from its own
 * set, and the images from coil. Sizes, spacing, shapes, shadows and motion are Melo's.
 */
package khaled.hassan.tune13.ui.components.books

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.data.settings.AppSettings
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

/**
 * The page frame: a bar that stays, and content under it. Melo's MeloPageScaffold, simplified.
 *
 * The content colour is provided here, once, because Material 3's [Text] draws in
 * LocalContentColor and this page is a plain Column over the app's background rather than a
 * Surface - so nothing else supplies it. Without it every title that does not name a colour of
 * its own - a show's name, an episode's, a book's, a card's - is drawn in the default black on a
 * dark page, which does not look like a title in the wrong colour: it looks like a row with no
 * title at all.
 */
@Composable
fun BooksPageScaffold(
    topBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(modifier.fillMaxWidth()) {
            topBar()
            content(PaddingValues(top = BooksLayout.Space3))
        }
    }
}

/** The bar over a book page: one line of title, and the way back. */
@Composable
fun BooksTopBar(
    title: String,
    navigationIcon: (@Composable () -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = BooksLayout.ControlSize)
            .padding(horizontal = BooksLayout.Space1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigationIcon?.invoke()
        Text(
            text = title,
            modifier = Modifier.weight(1f).padding(horizontal = BooksLayout.Space2),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
    }
}

/** A round control with a glyph, at Melo's touch target. */
@Composable
fun BooksIconButton(icon: ImageVector, contentDescription: String?, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(BooksLayout.ControlSize)
            .clip(BooksLayout.ArtistShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The search box: a pill that takes the whole width, a glyph at its head and one at its tail.
 * Melo draws it with its own field; here it is a plain text field inside the same pill.
 */
@Composable
fun BooksSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = BooksLayout.ControlSize)
            .clip(BooksLayout.PillShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = BooksLayout.Space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space2),
    ) {
        Icon(leadingIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions.Default,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        trailing?.invoke()
    }
}

/** A heading over a shelf, with Melo's size and weight. */
@Composable
fun BooksSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = BooksLayout.PageGutter),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = BooksLayout.ControlSize)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Melo's filled button: a tall pill with a glyph and a label. */
@Composable
fun BooksPrimaryButton(
    text: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .height(BooksLayout.ButtonLarge)
            .clip(BooksLayout.PillShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick)
            .padding(horizontal = BooksLayout.Space6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(BooksLayout.Space2))
        }
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Melo's text button: the label alone, at the same height so the row does not jump. */
@Composable
fun BooksTextButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = BooksLayout.ControlSize)
            .clip(BooksLayout.PillShape)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.5f)
            .padding(horizontal = BooksLayout.Space4),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * Where the listener is in a book, as Melo draws it: a thin rounded line.
 *
 * The value comes as a lambda so a line that is filling - the history row's,
 * which springs to its place - redraws itself without recomposing the row on
 * every frame of the way.
 */
@Composable
fun BooksProgressBar(progress: () -> Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress().coerceIn(0f, 1f) },
        modifier = modifier.height(4.dp).clip(BooksLayout.PillShape),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
}

/**
 * A cover: cropped, rounded at Melo's artwork corner, with its thin rim.
 *
 * While the picture is on its way its place is a soft square that breathes, and
 * the cover itself fades up when it lands, rather than the box sitting empty and
 * then filling between one frame and the next. The square is a composable of its
 * own and only exists while there is something to wait for, so a shelf of covers
 * that have all arrived asks for no frames at all.
 */
@Composable
fun BooksArtwork(url: String?, contentDescription: String?, shape: Shape, modifier: Modifier = Modifier) {
    var arrived by remember(url) { mutableStateOf(false) }
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reveal by animateFloatAsState(
        targetValue = if (arrived || reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(240),
        label = "books-cover-reveal",
    )
    Box(
        modifier
            .clip(shape)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape),
    ) {
        // While there is still a wait, the square is there - including the frame
        // before a reduce-motion reveal snaps to one, which would otherwise leave
        // the cover's place empty and its still square unreachable.
        if (url != null && (!arrived || reveal < 1f)) {
            CoverPlaceholder(Modifier.matchParentSize())
        }
        AsyncImage(
            model = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            // A cover that never arrives settles too: the pulse is for the wait,
            // not a permanent heartbeat on a shelf nobody is looking at.
            onState = { state ->
                if (state is AsyncImagePainter.State.Success || state is AsyncImagePainter.State.Error) {
                    arrived = true
                }
            },
            modifier = Modifier
                .matchParentSize()
                .alpha(reveal),
        )
    }
}

/**
 * The square that holds a cover's place while it loads. It is composed only
 * while the cover is missing, so its endless pulse stops when the cover lands,
 * and with the app's reduce-animation setting on it holds still instead.
 */
@Composable
private fun CoverPlaceholder(modifier: Modifier = Modifier) {
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    if (reduceMotion) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f)))
        return
    }
    val breathing = rememberInfiniteTransition(label = "books-cover-placeholder")
    val breath by breathing.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.52f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "books-cover-placeholder-alpha",
    )
    Box(
        modifier
            .alpha(breath)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

/** The placeholder a shelf shows while it loads: three cards breathing in and out. */
@Composable
fun BooksShelfPlaceholder(label: String, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "books-shimmer")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "books-shimmer-alpha",
    )
    Column(
        modifier.padding(horizontal = BooksLayout.PageGutter),
        verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space4)) {
            repeat(3) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BooksLayout.Space2)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .clip(BooksLayout.ArtworkShape)
                            .alpha(pulse)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.8f)
                            .height(12.dp)
                            .clip(BooksLayout.ArtworkShape)
                            .alpha(pulse)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.55f)
                            .height(10.dp)
                            .clip(BooksLayout.ArtworkShape)
                            .alpha(pulse)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    )
                }
            }
        }
    }
}

/** A load failure or an empty result, as one centred message with one action. */
@Composable
fun BooksStatusCard(
    title: String,
    message: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(BooksLayout.Space6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BooksLayout.Space2),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BooksTextButton(action, onClick = onAction)
    }
}

/** A thin rim around artwork, as Melo draws it, for use where a border is not part of the shape. */
internal fun Modifier.artworkRim(color: Color, shape: Shape): Modifier = border(0.5.dp, color.copy(alpha = 0.5f), shape)

/** The gap Melo leaves under a list so the mini player never covers the last row. */
val BooksMiniPlayerInset = BooksLayout.MiniPlayerInset

/** A rounded corner for a shelf card, named here so the pages do not write their own dp. */
val BooksCardCorner: Shape = RoundedCornerShape(BooksLayout.CornerCard)
