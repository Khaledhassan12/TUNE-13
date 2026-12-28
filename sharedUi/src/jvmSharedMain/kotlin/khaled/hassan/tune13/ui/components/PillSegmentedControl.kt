package khaled.hassan.tune13.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import khaled.hassan.tune13.ui.haptics.HapticsSettings
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.ui.graphics.fadingEdges
import khaled.hassan.tune13.ui.player.PlayerSettings
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * Apple's segmented control: a squircle track in the tertiary fill, and the
 * selected segment a squircle pill that slides between the others.
 *
 * The proportions are the Liquid Glass mode picker's, but both shapes are flat
 * fills — no backdrop is sampled — so it looks and costs the same whether
 * Liquid Glass is on or off.
 *
 * Every "pick one of these" in the app — Settings' choices, a folder's
 * Songs / Albums / Artists tabs, Search's sources and its YouTube filters.
 *
 * Segments share the track evenly while every label fits its share, take what
 * their labels need and split what is left while the labels fit together, and
 * past that keep their own widths and scroll, faded out at whichever edge has
 * more beyond it. The selection is kept in view.
 */
@Composable
fun PillSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Segments shown but not offered: their labels dimmed, taps ignored. */
    disabled: Set<Int> = emptySet(),
) {
    if (options.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val trackColor = SegmentedControlPalette.trackFill.copy(
        alpha = if (light) SegmentedControlPalette.lightTrackAlpha else SegmentedControlPalette.darkTrackAlpha,
    )
    // The selected segment is the theme's secondary, not a literal: #636366 on
    // dark was another hardcoded grey in a palette that already owns one. Dark
    // reads secondary (#8E8E93) with onSecondary (black) at 6.44:1. On light the
    // same roles give #6E6E73 with a white label at 5.07:1, where a white pill
    // on a #EFEFF0 track measured 1.06:1 - the selected segment was the one
    // thing you could not see.
    // On light the selected segment is an opaque grey with a white label: the
    // theme's secondary there is #6E6E73, a *darker* grey than the track, and
    // light is where the old white pill on #EFEFF0 measured 1.11:1 - the
    // selected segment was not drawn at all. See SegmentedControlPalette.lightPill.
    val pillColor = if (light) SegmentedControlPalette.lightPill else MaterialTheme.colorScheme.secondary
    // Only the selected segment's label sits on the pill, so only it takes the
    // pill's own label colour. The other labels sit on the track, where
    // onSecondary is black on a mid grey - 2.2:1 over a card - which would have
    // made every unselected option in the app the thing you cannot read. They
    // keep the track's own label colour: 11.5:1 on dark, 15.3:1 on light.
    val trackLabelColor = if (light) SegmentedControlPalette.trackLabelLight else SegmentedControlPalette.trackLabelDark
    val selectedLabelColor = if (light) SegmentedControlPalette.trackLabelDark else MaterialTheme.colorScheme.onSecondary
    // The row's start is its right edge in RTL, so every start offset below is
    // measured from there and the first option lands on the right.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val selected = selectedIndex.takeIf { it in options.indices }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(TrackShape)
            .background(trackColor),
    ) {
        val inset = with(density) { TRACK_PADDING.toPx() }
        val labelPadding = with(density) { LABEL_PADDING.toPx() }
        val viewport = constraints.maxWidth.toFloat()
        val room = viewport - inset * 2f
        val natural = remember(options, style, measurer, density) {
            options.map { label ->
                measurer.measure(label, style, maxLines = 1, softWrap = false).size.width + labelPadding * 2f
            }
        }
        val needed = natural.sum()
        val scrolls = needed > room
        val widths = when {
            scrolls -> natural
            natural.max() * options.size <= room -> List(options.size) { room / options.size }
            else -> natural.map { it + (room - needed) / options.size }
        }
        val starts = widths.runningFold(inset) { start, width -> start + width }
        val contentWidth = if (scrolls) needed + inset * 2f else viewport
        // A segment's start offset, resolved against the row: in RTL the same
        // distance is measured from the row's right edge, which puts option 0
        // at rest on the right and sends the selection leftwards.
        fun startX(start: Float, width: Float): Float =
            if (rtl) contentWidth - start - width else start

        val motion: AnimationSpec<Float> = if (reduceAnimation) snap() else spring(PILL_DAMPING, Spring.StiffnessMediumLow)
        val pillStart by animateFloatAsState(selected?.let(starts::get) ?: 0f, motion, label = "segmentStart")
        val pillWidth by animateFloatAsState(selected?.let(widths::get) ?: 0f, motion, label = "segmentWidth")

        val scroll = rememberScrollState()
        // The selection centred, as far as the ends allow: there at once the
        // first time, slid there after.
        val placed = remember { booleanArrayOf(false) }
        LaunchedEffect(selected, natural, viewport) {
            if (!scrolls || selected == null) return@LaunchedEffect
            val max = snapshotFlow { scroll.maxValue }.first { it > 0 }
            val centred = (starts[selected] + widths[selected] / 2f - viewport / 2f).roundToInt().coerceIn(0, max)
            if (placed[0] && !reduceAnimation) scroll.animateScrollTo(centred) else scroll.scrollTo(centred)
            placed[0] = true
        }

        Box(
            Modifier
                .fillMaxWidth()
                .then(
                    if (scrolls) {
                        // Out at whichever edge has more beyond it, deepening as
                        // that edge's overflow grows to a fade's width.
                        val fadePx = with(density) { EDGE_FADE.toPx() }
                        Modifier
                            .fadingEdges(
                                EDGE_FADE,
                                start = { scroll.value / fadePx },
                                end = { (scroll.maxValue - scroll.value) / fadePx },
                            )
                            .horizontalScroll(scroll)
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(
                Modifier
                    .width(with(density) { contentWidth.toDp() })
                    .padding(vertical = TRACK_PADDING),
            ) {
                if (selected != null) {
                    Box(
                        Modifier
                            .matchParentSize()
                            // Read here rather than in composition, so the slide
                            // relays this box out and recomposes nothing.
                            .layout { measurable, constraints ->
                                val width = pillWidth.roundToInt().coerceAtLeast(0)
                                val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.place(startX(pillStart, width.toFloat()).roundToInt(), 0)
                                }
                            }
                            .clip(PillShape)
                            .background(pillColor),
                    )
                }
                options.forEachIndexed { index, label ->
                    Box(
                        modifier = Modifier
                            .atX(startX(starts[index], widths[index]))
                            .width(with(density) { widths[index].toDp() })
                            .clickable(
                                enabled = enabled && index !in disabled,
                                interactionSource = null,
                                indication = null,
                            ) {
                                if (index != selected) {
                                    if (HapticsSettings.enabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onSelect(index)
                                }
                            }
                            .padding(vertical = LABEL_VERTICAL_PADDING),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = style,
                            color = when {
                                index in disabled -> trackLabelColor.copy(alpha = DISABLED_LABEL_ALPHA)
                                index == selected -> selectedLabelColor
                                else -> trackLabelColor
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** Placed [x] pixels along. */
private fun Modifier.atX(x: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.place(IntOffset(x.roundToInt(), 0)) }
}

private val TrackShape = SquirclePillShape()
private val PillShape = SquirclePillShape()

/**
 * Apple's tertiary fill: a grey at 0.32 on dark and 0.12 on light. Dark sits
 * above Apple's own quarter: a quarter of this grey over a black page is
 * #1C1C1F, the same value as the app's dark card, so the track had no container
 * to show and the control read as a label rather than a picker. It stops at
 * 0.32 rather than climbing further because the track also has to stay clear of
 * the selected pill: at 0.45 the track (#45454A over a card) left the pill only
 * 2.92:1 against it, under the 3:1 a non-text shape wants, and at 0.32 the pill
 * reads at 3.53:1 over a card and 4.63:1 over the page.
 */

/**
 * The selected segment on light: the fill one step darker, opaque.
 *
 * The fill itself (#767680) carries a white label at 4.49:1, just under AA, so
 * the pill is a shade darker: white reads at 4.69:1 on it, and the pill still
 * sits 4.08:1 off the track over a page and 3.67:1 over a card. The track is a
 * 12% wash of the same grey, so the two never drift apart.
 */

/** An unselected label, sitting on the track rather than on the pill. */

private val TRACK_PADDING = 4.dp
/** Air either side of a label: past this a segment reads as a word, not a cramped tab. */
private val LABEL_PADDING = 18.dp
private val LABEL_VERTICAL_PADDING = 9.dp
private val EDGE_FADE = 28.dp
private const val PILL_DAMPING = 0.8f
private const val DISABLED_LABEL_ALPHA = 0.3f

/**
 * The segmented control's fills and label colours, in the open so a JVM test can
 * assert their contrast without a device.
 *
 * These were private constants, which meant the one control in the app whose
 * selected state was once invisible (#EFEFF0 track, #EFEFF0 pill, 1.06:1) could
 * only be checked by looking at it. The composable above draws from this object
 * rather than from copies, so a value moved here moves on screen too.
 */
object SegmentedControlPalette {
    /** iOS's tertiary fill, laid over the surface at the alphas below. */
    val trackFill = Color(0xFF767680)

    /** How much of [trackFill] the track carries, by theme. */
    const val darkTrackAlpha = 0.32f
    const val lightTrackAlpha = 0.12f

    /** The selected pill on light, where the theme's secondary is too close to the track. */
    val lightPill = Color(0xFF73737D)

    /** The label on the track, i.e. every unselected segment. */
    val trackLabelLight = Color.Black
    val trackLabelDark = Color.White
}
