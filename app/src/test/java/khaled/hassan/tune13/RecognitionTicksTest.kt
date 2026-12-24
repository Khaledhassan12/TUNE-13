package khaled.hassan.tune13

import khaled.hassan.tune13.ui.components.recognitionLitTicks
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The listening ring's fill: how many of its ticks a take has reached.
 *
 * The ring is drawn from a live microphone, so the number it gets is never
 * tidy — it arrives in whatever fractions the audio reader reports, and a take
 * that ends early never reaches 1. What matters is that it never lies about how
 * far along the take is.
 */
class RecognitionTicksTest {

    @Test
    fun anEmptyTakeLightsNothing() {
        assertEquals(0, recognitionLitTicks(0f, 72))
    }

    @Test
    fun aFinishedTakeLightsEveryTick() {
        assertEquals(72, recognitionLitTicks(1f, 72))
    }

    @Test
    fun halfATakeLightsHalfTheRing() {
        assertEquals(36, recognitionLitTicks(0.5f, 72))
    }

    @Test
    fun theFillRoundsToTheNearestTick() {
        // Three seconds of twelve is a quarter of the ring: 18 ticks.
        assertEquals(18, recognitionLitTicks(0.25f, 72))
        // A hair past a tick is that tick, not the one before it.
        assertEquals(1, recognitionLitTicks(0.014f, 72))
        assertEquals(0, recognitionLitTicks(0.006f, 72))
    }

    @Test
    fun aReadingOutsideTheTakeStaysInsideTheRing() {
        // A recorder that reports more than it can hold must not paint past the
        // ring, and a negative reading must not unlight it.
        assertEquals(72, recognitionLitTicks(1.4f, 72))
        assertEquals(0, recognitionLitTicks(-0.2f, 72))
    }

    @Test
    fun aRingWithNoTicksHasNothingToLight() {
        assertEquals(0, recognitionLitTicks(0.5f, 0))
        assertEquals(0, recognitionLitTicks(1f, -5))
    }
}
