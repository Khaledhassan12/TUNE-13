package khaled.hassan.tune13.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A shelf's entrance, counted in compositions.
 *
 * The entrance is a modifier and not a node, so a composition that draws
 * nothing is enough to see the one thing that matters: whether the animation
 * moves the card's layer or rebuilds the card. Frames are pumped by hand, one
 * every 16 ms, for longer than the entrance and its longest stagger together.
 */
class ShelfEntranceTest {

    /** A composition with nothing to place: no node is ever emitted below. */
    private class NothingApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    @Test
    fun `an arriving card is not rebuilt while it animates`() {
        val compositions = compositionsWhileAnimating { Modifier.shelfEntrance(animate = true, index = 0) }

        // The first composition, and nothing after it: the animation redraws
        // the card's layer without asking the card to be built again.
        assertTrue(
            compositions <= 2,
            "the entrance rebuilt its card $compositions times over 40 frames",
        )
    }

    /**
     * The same count on the shape the modifier had before the fix, with the
     * progress read in the composable. It is here so this file cannot pass by
     * animating nothing: if the frames below never arrive, this count is 1 and
     * this test fails.
     */
    @Test
    fun `a card that reads its progress in the composition is rebuilt every frame`() {
        val compositions = compositionsWhileAnimating { Modifier.recomposingEntrance() }

        assertTrue(
            compositions > 10,
            "expected a rebuild per frame, saw $compositions",
        )
    }

    /** How many times the card above is built while its entrance plays. */
    private fun compositionsWhileAnimating(entrance: @Composable () -> Modifier): Int = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock + Job())
        var compositions = 0
        val composition = Composition(NothingApplier(), recomposer)
        composition.setContent {
            compositions++
            entrance()
        }
        // The frames are pumped by the clock above, so the runner has to be
        // launched inside it: the recomposer takes its frame clock from the
        // coroutine it runs in, not from the one it was built with.
        val runner = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        try {
            withTimeout(20_000) {
                var nanos = 0L
                repeat(40) {
                    clock.sendFrame(nanos)
                    nanos += 16_000_000L
                    repeat(4) { yield() }
                }
            }
        } finally {
            runner.cancel()
            composition.dispose()
        }
        compositions
    }
}

/** [Modifier.shelfEntrance] as it was before the fix: the progress read here, in the composition. */
@Composable
private fun Modifier.recomposingEntrance(): Modifier {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        rise.animateTo(1f, animationSpec = tween(durationMillis = 260))
    }
    val progress = rise.value
    return graphicsLayer { alpha = progress }
}
