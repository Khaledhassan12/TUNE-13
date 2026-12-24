package khaled.hassan.tune13.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/*
 * The shade at the edge of a scroll that still has something beyond it.
 *
 * A list cut off by the edge of its box and a list that has ended look the same
 * until you drag it, and the app had the cue in exactly one place: the release
 * notes' box, with a hand-drawn fade under the last line (UpdateSheet). The
 * user asked for it everywhere there is a scroll (2026-12-10): a light shade
 * above and below, there only while there is more of the list that way, gone
 * at the ends, drawn in the colour of what is behind it so it follows the
 * themes, and along the reading direction where a row scrolls sideways.
 *
 * WHY A MODIFIER. A shade inside the scroll would travel with the content it is
 * meant to sit still over. These are draw modifiers put on the scrolling box
 * before the scroll itself, so they paint over the viewport once the content
 * has been laid out and clipped, and not one row inside has to know. It also
 * means a surface that already scrolls gets one line, not a box of its own.
 *
 * WHY HERE. It began in the app module, next to the one screen that used it,
 * which put it out of reach of Home, Library and Search — those pages are drawn
 * from this module. One implementation the whole app shares is the point, so it
 * lives here and every page can reach it.
 *
 * COLOUR. The default is the theme's surface, which is right for a sheet on a
 * card. A page's list is drawn on the background, so a page passes
 * `colorScheme.background`; a shade of the wrong one of the two shows as a band
 * of a slightly different colour at the edge of the scroll.
 *
 * THE FADE, NOT A GREY BAND. What is behind the content comes forward at the
 * edge, which is what the eye reads as depth, and it needs no second colour to
 * keep for the light look, the dark one, and each of the themes.
 */

/** Above and below, while there is more of [scroll] in that direction. */
@Composable
public fun Modifier.scrollEdges(
    scroll: ScrollState,
    colour: Color = MaterialTheme.colorScheme.surface,
    depth: Dp = EDGE_DEPTH,
): Modifier = scrollEdges(scroll.canScrollBackward, scroll.canScrollForward, colour, depth)

/** Above and below, while there is more of [list] in that direction. */
@Composable
public fun Modifier.scrollEdges(
    list: LazyListState,
    colour: Color = MaterialTheme.colorScheme.surface,
    depth: Dp = EDGE_DEPTH,
): Modifier = scrollEdges(list.canScrollBackward, list.canScrollForward, colour, depth)

/** The same, told directly whether there is more above and below: for the
 *  places whose "more" is not a scroll state's to say. */
@Composable
public fun Modifier.scrollEdges(
    canAbove: Boolean,
    canBelow: Boolean,
    colour: Color = MaterialTheme.colorScheme.surface,
    depth: Dp = EDGE_DEPTH,
): Modifier {
    val above by animateFloatAsState(if (canAbove) 1f else 0f, tween(EDGE_FADE_MS), label = "edgeAbove")
    val below by animateFloatAsState(if (canBelow) 1f else 0f, tween(EDGE_FADE_MS), label = "edgeBelow")
    if (above <= 0f && below <= 0f) return this
    return drawWithContent {
        drawContent()
        val reach = depth.toPx()
        if (above > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(colour.copy(alpha = above), colour.copy(alpha = 0f)),
                    startY = 0f,
                    endY = reach,
                ),
                size = Size(size.width, reach),
            )
        }
        if (below > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(colour.copy(alpha = 0f), colour.copy(alpha = below)),
                    startY = size.height - reach,
                    endY = size.height,
                ),
                topLeft = Offset(0f, size.height - reach),
                size = Size(size.width, reach),
            )
        }
    }
}

/**
 * The same along a row that scrolls sideways - the chips over a list - where
 * "before" is the left in English and the right in Arabic, so the shade
 * follows the reading direction rather than the screen's.
 */
@Composable
public fun Modifier.scrollEdgesAlong(
    scroll: ScrollState,
    colour: Color = MaterialTheme.colorScheme.surface,
    depth: Dp = EDGE_DEPTH,
): Modifier {
    val before by animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, tween(EDGE_FADE_MS), label = "edgeBefore")
    val after by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, tween(EDGE_FADE_MS), label = "edgeAfter")
    if (before <= 0f && after <= 0f) return this
    return drawWithContent {
        drawContent()
        val reach = depth.toPx()
        val ltr = layoutDirection == LayoutDirection.Ltr
        // The shade at the start of the content: on the left in English, on the
        // right in Arabic.
        if (before > 0f) {
            val (left, right) = if (ltr) 0f to reach else size.width - reach to size.width
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(colour.copy(alpha = before), colour.copy(alpha = 0f)),
                    startX = left,
                    endX = right,
                ),
                topLeft = Offset(left, 0f),
                size = Size(reach, size.height),
            )
        }
        if (after > 0f) {
            val (left, right) = if (ltr) size.width - reach to size.width else 0f to reach
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(colour.copy(alpha = 0f), colour.copy(alpha = after)),
                    startX = left,
                    endX = right,
                ),
                topLeft = Offset(left, 0f),
                size = Size(reach, size.height),
            )
        }
    }
}

/** How far the shade reaches in: short enough to read as an edge, deep enough
 *  to see a line arriving under it. */
internal val EDGE_DEPTH: Dp = 18.dp

/** Long enough to be a shade arriving rather than a flash, short enough that a
 *  drag's end is answered at once. */
private const val EDGE_FADE_MS = 180
