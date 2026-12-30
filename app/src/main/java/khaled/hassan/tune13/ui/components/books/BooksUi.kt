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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.ui.components.BottomFadeScrim
import khaled.hassan.tune13.ui.components.PullToRefresh
import khaled.hassan.tune13.ui.components.RefreshPuck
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
 *
 * Melo draws its page content under a floating bar and fades it out at the status bar. Here the
 * bar is a row of the column and the content starts below it, so the fade belongs at the seam
 * between the two: the page's own colour, ramped in from the top of the content, coming up as
 * soon as the page scrolls. Without it a book or a podcast is cut off dead flat at the bar while
 * the same page's foot is feathered by the app's own scrim, which is the difference the audit
 * called soft at the foot and raw at the head.
 *
 * [scrollState] is the page's list, and drives it: at rest there is nothing above to fade, so the
 * fade is not there either, exactly as the app's own top fade waits for a scroll. Pages that pass
 * no state get no fade rather than a wash that would sit on top of their first row.
 *
 * The hub passes neither a [topBar] nor a [scrollState], because it has neither of its own: it is a
 * tab's root, and the app's bar - with the account pill on it - stands over it as it does over
 * Library. Its content starts at [topInset] instead, the foot of that bar, and the fade it would
 * have drawn at the seam is the app's own, which is already there behind the bar.
 *
 * [pull] is the page's pull-to-refresh, drawn here rather than by each page so that all of them get
 * the same box and the same puck the tabs do - see [BooksPagePull].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BooksPageScaffold(
    /** The page's own control bar. Absent where the app's bar is the one over the page. */
    topBar: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    scrollState: LazyListState? = null,
    /** How far down the page the app's bar reaches, where that bar is the one over the page. */
    topInset: Dp = 0.dp,
    /** The page's pull-to-refresh, or null where the page does not pull. */
    pull: BooksPagePull? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(modifier.fillMaxWidth()) {
            if (topBar != null) topBar()
            Box(Modifier.fillMaxWidth()) {
                val body: @Composable () -> Unit = {
                    content(PaddingValues(top = topInset + BooksLayout.Space3))
                }
                if (pull == null) {
                    body()
                } else {
                    PullToRefresh(
                        refreshing = pull.refreshing,
                        onRefresh = pull.onRefresh,
                        state = pull.state,
                    ) { body() }
                }
                if (scrollState != null) BooksHeadFade(scrollState)
                // Over the content and over the fade: the puck is the one thing on the page that
                // has to stay legible while everything under it moves.
                if (pull != null && pull.ownPuck) {
                    RefreshPuck(
                        refreshing = pull.refreshing,
                        pullFraction = { pull.state.distanceFraction },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        }
    }
}

/**
 * A books page's pull-to-refresh, as the page frame draws it.
 *
 * The same box the tab feeds use ([PullToRefresh]) and the same puck the app's bar draws
 * ([RefreshPuck]), because a pull on a books page should be the pull the rest of the app taught
 * him, not a second one that happens to be nearby.
 *
 * [ownPuck] is false on the hub alone: the app's bar stands over that page and already draws the
 * puck from the same [state], and two of them would slide out together.
 */
@OptIn(ExperimentalMaterial3Api::class)
class BooksPagePull(
    val state: PullToRefreshState,
    val refreshing: Boolean,
    val onRefresh: () -> Unit,
    val ownPuck: Boolean = true,
)

/** How far the page scrolls before the head fade is fully up: about one row. */
private val HEAD_FADE_RAMP = 72.dp

/**
 * The app's top fade, on a books page.
 *
 * The same [BottomFadeScrim] the rest of the app runs along the top of a screen — the page's own
 * colour, eased in over its run, turned upside down — clipped to the top of this page's content so
 * it emerges from under the page's bar instead of washing the bar itself.
 */
@Composable
private fun BoxScope.BooksHeadFade(scrollState: LazyListState) {
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val rampPx = with(LocalDensity.current) { HEAD_FADE_RAMP.toPx() }
    val scrolled by remember(scrollState, rampPx) {
        derivedStateOf {
            if (scrollState.firstVisibleItemIndex > 0) 1f
            else (scrollState.firstVisibleItemScrollOffset / rampPx).coerceIn(0f, 1f)
        }
    }
    val alpha by animateFloatAsState(
        targetValue = scrolled,
        animationSpec = if (reduceMotion) snap() else tween(180),
        label = "books-head-fade",
    )
    if (alpha <= 0f) return
    BottomFadeScrim(
        pageColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .rotate(180f)
            .graphicsLayer { this.alpha = alpha },
    )
}

/**
 * The page's own title, at the size the app titles its bottom-bar pages with.
 *
 * Library, Explore and Radio open with their name at displayLarge, left, at the page gutter, and no bar
 * over it. A page one step in keeps the same placement one size down, headlineMedium, so its title still
 * reads as the page's name. The books pages drew a small title in a bar instead, which is the header
 * system every other page in this app has left behind.
 */
@Composable
fun BooksPageTitle(
    title: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    /** The gutter the title sits in. Zero on a page whose list already pads its own content. */
    gutter: Dp = BooksLayout.PageGutter,
) {
    Text(
        text = title,
        style = if (large) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = gutter, vertical = BooksLayout.Space2),
    )
}

/**
 * A books page's controls, and nothing else: the way back at one end, whatever the page puts at the other.
 *
 * The title lives in the page itself now - see [BooksPageTitle] - so the bar keeps only the controls, which
 * is what every other page in the app does: the title scrolls with the content instead of sitting in a strip
 * above it.
 */
@Composable
fun BooksControlBar(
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
        Spacer(Modifier.weight(1f))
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

/**
 * A heading over a shelf, in the size the rest of the app heads a shelf with.
 *
 * [MaterialTheme.typography.titleMedium], the same style Home, Explore and Library use through
 * [SectionHeader], rather than the headline size this page used to reach for: that size is not in
 * this app's own scale, so it fell back to Material's default weight, and it drew bigger than the
 * page title above it. A heading is a step below the page it sits on, not above it.
 */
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
            style = MaterialTheme.typography.titleMedium,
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
            .alpha(if (enabled) 1f else 0.38f)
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
fun BooksArtwork(
    url: String?,
    contentDescription: String?,
    shape: Shape,
    /**
     * The page's own reading of the reduce-animation setting, so a shelf of
     * covers asks for it once rather than once per cover.
     */
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    /**
     * How far into the book he is, drawn as a hairline along the cover's bottom
     * edge. Null draws nothing, which is the answer for a book he has never
     * opened and for one whose share the page cannot measure.
     */
    progress: Float? = null,
) {
    var arrived by remember(url) { mutableStateOf(false) }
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
            CoverPlaceholder(reduceMotion, Modifier.matchParentSize())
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
        if (progress != null) CoverProgressLine(progress)
    }
}

/**
 * The hairline along a cover's bottom edge that says how far into the book he
 * is, drawn inside the cover's own clip so it follows its corners.
 *
 * The line sits on a cover, and a cover is any picture at all: a white fill over
 * a white sleeve and a dark track over a black one would each read backwards on
 * their own. So the track and the fill are drawn together inside a 1 dp rim of
 * near-black, which separates the line from whatever is underneath it - the fill
 * is still the app's primary, white in the dark theme and black in the light
 * one, and the rim is what makes either legible.
 */
@Composable
private fun BoxScope.CoverProgressLine(progress: Float) {
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(BooksLayout.CoverProgress + CoverProgressRim * 2)
            .background(Color.Black.copy(alpha = 0.35f)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(CoverProgressRim)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** The rim that separates the hairline from the artwork it sits on. */
private val CoverProgressRim = 1.dp

/**
 * The square that holds a cover's place while it loads. It is composed only
 * while the cover is missing, so its endless pulse stops when the cover lands,
 * and with the app's reduce-animation setting on it holds still instead.
 */
@Composable
private fun CoverPlaceholder(reduceMotion: Boolean, modifier: Modifier = Modifier) {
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

/** The gap Melo leaves under a list so the mini player never covers the last row. */
val BooksMiniPlayerInset = BooksLayout.MiniPlayerInset

/** A rounded corner for a shelf card, named here so the pages do not write their own dp. */
val BooksCardCorner: Shape = RoundedCornerShape(BooksLayout.CornerCard)
