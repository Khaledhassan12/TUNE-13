package khaled.hassan.tune13.data.crash

/**
 * Where a frame's time went, as the platform itself measured it.
 *
 * A jank report has always said how slow the frames were and never why. On the
 * one phone that reports, Home sits at a 22 ms median against a 16.7 ms budget,
 * and that number is compatible with three completely different faults: work on
 * the UI thread, work the render thread cannot get ahead of, or work the GPU is
 * doing. Fixing one of them without knowing which is how an afternoon gets spent
 * making the wrong thing faster.
 *
 * These are [android.view.FrameMetrics]' own stages, in the same units, for one
 * frame. Nothing here is inferred: the platform times each stage of a frame it
 * has already drawn, and the sampler hands the numbers over.
 *
 * [NONE] is what a frame whose breakdown was not read looks like, so a report
 * from a build or a device without it says nothing rather than saying zero.
 */
internal data class FrameStages(
    val layoutNanos: Long,
    val drawNanos: Long,
    val syncNanos: Long,
    val commandNanos: Long,
    val gpuNanos: Long,
) {

    /** One line for the report, in milliseconds, in a fixed order to read down. */
    fun describe(): String = "layout " + ms(layoutNanos) + " ms, draw " + ms(drawNanos) +
        " ms, sync " + ms(syncNanos) + " ms, command " + ms(commandNanos) +
        " ms, gpu " + ms(gpuNanos) + " ms"

    companion object {
        /** A frame with no breakdown: not zero time, but nothing measured. */
        val NONE = FrameStages(0, 0, 0, 0, 0)

        private const val NANOS_PER_MS = 1_000_000L

        private fun ms(nanos: Long): Long = nanos / NANOS_PER_MS
    }
}
