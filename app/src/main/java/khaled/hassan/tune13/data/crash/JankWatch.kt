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

    /**
     * Where each frame in the same window went, when the platform said.
     *
     * Kept beside the durations rather than inside them so a frame whose stages
     * were not read still counts towards the window: the rule about what is bad
     * is unchanged, and only the explanation is new.
     */
    private val stages = ArrayDeque<FrameStages>(window)

    private var reported = false

    /** One frame as the window measured it. Returns a report only on the onset. */
    fun add(durationNanos: Long, frame: FrameStages = FrameStages.NONE): Jank? {
        if (durations.size == window) durations.removeFirst()
        durations.addLast(durationNanos)
        if (stages.size == window) stages.removeFirst()
        stages.addLast(frame)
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
            stages = medianStages(),
        )
    }

    /**
     * The middle frame's stages, across the window that was reported.
     *
     * The median rather than the mean: one 400 ms entry frame would drag a mean
     * far enough to describe a frame nobody had, and the question here is what a
     * typical frame of this bad window spent its time on.
     *
     * Null when no frame in the window carried a breakdown, so a report never
     * claims a zero.
     */
    private fun medianStages(): FrameStages? {
        val measured = stages.filter { it != FrameStages.NONE }
        if (measured.isEmpty()) return null
        fun median(pick: (FrameStages) -> Long): Long {
            val sorted = measured.map(pick).sorted()
            return sorted[sorted.size / 2]
        }
        return FrameStages(
            layoutNanos = median { it.layoutNanos },
            drawNanos = median { it.drawNanos },
            syncNanos = median { it.syncNanos },
            commandNanos = median { it.commandNanos },
            gpuNanos = median { it.gpuNanos },
        )
    }

    fun reset() {
        durations.clear()
        stages.clear()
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
        /** Where the middle frame of this window went, when the platform said. */
        val stages: FrameStages? = null,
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
