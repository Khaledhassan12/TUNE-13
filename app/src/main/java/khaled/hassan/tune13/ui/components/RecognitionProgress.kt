package khaled.hassan.tune13.ui.components

import kotlin.math.roundToInt

/**
 * How many of the listening ring's ticks are lit, for a take this far along.
 *
 * Kept as a rule of its own, away from the drawing, because it is the one part
 * of the ring that can be wrong in a way a person notices: a fill that rounds
 * down shows nothing until the take is nearly half over, and one that overruns
 * lights a tick the take has not reached yet. Out-of-range input is clamped
 * rather than trusted — the progress comes off a microphone, and a take that
 * reports more than it can hold must not paint outside the ring.
 */
fun recognitionLitTicks(progress: Float, ticks: Int): Int {
    if (ticks <= 0) return 0
    return (progress.coerceIn(0f, 1f) * ticks).roundToInt().coerceIn(0, ticks)
}
