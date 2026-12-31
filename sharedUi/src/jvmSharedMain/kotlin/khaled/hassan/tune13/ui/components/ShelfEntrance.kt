package khaled.hassan.tune13.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import khaled.hassan.tune13.ui.rememberReduceMotion

/** Cards that stagger before the rest of the row arrives with the last of them. */
private const val ENTRANCE_STAGGER_CARDS = 6

/** How far apart the cards follow one another, and how long each one takes. */
private const val ENTRANCE_STAGGER_MS = 40
private const val ENTRANCE_MS = 260

/** How far up a card travels as it arrives. */
private val ENTRANCE_RISE = 8.dp

/**
 * The shelves already shown in this session.
 *
 * Deliberately not stored: this is a welcome, not a setting, so it lives as
 * long as the process does and a fresh launch shows the shelves arriving again.
 * Nothing is written to disk and nothing survives a restart.
 */
private val shelvesSeen = mutableSetOf<String>()

/**
 * Whether this shelf should play its entrance now, asked once per shelf per
 * session. False when "reduce animation" is on, and false the second time the
 * shelf is reached — a row that replayed this every time it scrolled back into
 * view would be a row that never sat still.
 */
@Composable
internal fun rememberShelfEntrance(key: String): Boolean {
    val reduceMotion = rememberReduceMotion()
    return remember(key, reduceMotion) {
        !reduceMotion && shelvesSeen.add(key)
    }
}

/**
 * A card arriving with its shelf: it rises [ENTRANCE_RISE] and fades in, each
 * card starting [ENTRANCE_STAGGER_MS] after the one before it.
 *
 * Applied as a graphics layer, so it moves and fades the card without taking
 * part in layout: the row is measured and placed exactly as it would be with
 * this switched off, and with [animate] false this is the same modifier it was.
 *
 * The progress is read inside the layer's own block rather than in the
 * composable above it, and that is the whole difference between a card that
 * animates and a card that recomposes: read above, it invalidates the card's
 * composition on every frame of the entrance, and a row of them does it for
 * every card in the row at once.
 */
@Composable
internal fun Modifier.shelfEntrance(animate: Boolean, index: Int): Modifier {
    if (!animate) return this
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        rise.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = ENTRANCE_MS,
                delayMillis = index.coerceAtMost(ENTRANCE_STAGGER_CARDS) * ENTRANCE_STAGGER_MS,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    return graphicsLayer {
        val progress = rise.value
        alpha = progress
        translationY = (1f - progress) * ENTRANCE_RISE.toPx()
    }
}
