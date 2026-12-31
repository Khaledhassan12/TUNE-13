package khaled.hassan.tune13.data.crash

/**
 * The decision part of jank: when a run of frames is bad enough that a listener
 * would have felt it, and what to say about it.
 *
 * Kept apart from the frame listener on purpose. The listener is Android's and
 * belongs to the screen; this is the arithmetic, and it can be checked without a
 * phone, a window or a renderer. It also never touches the render path: frames
 * are handed in as numbers that have already been drawn, and nothing here is
 * called from the code that draws.
 *
 * The rule for reporting is deliberately blunt. A window is bad when a
 * meaningful share of its frames missed twice the budget, which is the point at
 * which a person sees a stutter rather than a slow frame. Once a bad window has
 * been reported it is not reported again until a good window has come and gone,
 * so one bad scroll is one report and not one per window while it lasts.
 */
internal class JankWatch(
    private val budgetNanos: Long = DEFAULT_BUDGET_NANOS,
    private val window: Int = WINDOW_FRAMES,
) {

    private val durations = ArrayDeque<Long>(window)
    private var reported = false

    /** One frame as the window measured it. Returns a report only on the onset. */
    fun add(durationNanos: Long): Jank? {
        if (durations.size == window) durations.removeFirst()
        durations.addLast(durationNanos)
        if (durations.size < window) return null

        val late = durations.count { it > budgetNanos * LATE_MULTIPLIER }
        val share = late.toDouble() / durations.size
        if (share < BAD_SHARE) {
            // A good window clears the latch: the next bad one is news again.
            reported = false
            return null
        }
        if (reported) return null
        reported = true

        val sorted = durations.sorted()
        return Jank(
            frames = sorted.size,
            late = late,
            latePercent = Math.round(share * 100).toInt(),
            medianMs = sorted[sorted.size / 2] / NANOS_PER_MS,
            p95Ms = sorted[(sorted.size * 95) / 100] / NANOS_PER_MS,
            worstMs = sorted.last() / NANOS_PER_MS,
            budgetMs = budgetNanos / NANOS_PER_MS,
        )
    }

    fun reset() {
        durations.clear()
        reported = false
    }

    /** What a jank report says about the frames it measured. */
    data class Jank(
        val frames: Int,
        val late: Int,
        val latePercent: Int,
        val medianMs: Long,
        val p95Ms: Long,
        val worstMs: Long,
        val budgetMs: Long,
    ) {
        /** One line, in the app's own words, for the report's stack field. */
        fun line(): String =
            "jank: $late of $frames frames over ${budgetMs * LATE_MULTIPLIER} ms " +
                "($latePercent%), median ${medianMs} ms, p95 ${p95Ms} ms, worst $worstMs ms"
    }

    companion object {
        /** 60 fps, in nanoseconds. The budget every frame is measured against. */
        const val DEFAULT_BUDGET_NANOS = 16_666_667L

        private const val NANOS_PER_MS = 1_000_000L

        /** A frame this much over budget is one a person notices. */
        const val LATE_MULTIPLIER = 2L

        /** How many frames make a window: two seconds at 60 fps. */
        const val WINDOW_FRAMES = 120

        /** The share of a window that has to be late before it is worth a report. */
        const val BAD_SHARE = 0.3
    }
}
