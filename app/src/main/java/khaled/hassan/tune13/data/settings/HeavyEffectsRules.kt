package khaled.hassan.tune13.data.settings

/**
 * What this phone says about carrying Tune 13's heavy effects, in arithmetic that can be
 * checked without a phone.
 *
 * Two kinds of evidence, and neither of them is a benchmark. The first is what the system
 * already reports about the device — its memory, the heap it hands an app — read once as the
 * app starts, which costs one call and no frames. The second is the app's own drawing: the
 * frames it produces anyway are measured as they are produced, so a phone that cannot hold
 * the pace is found by watching it draw rather than by making it run something extra first.
 * [HeavyEffects] reads the facts and counts the frames; this file only decides what they
 * mean, so the deciding can be tested here.
 *
 * What is deliberately not used: the phone's API level and its core count. A phone bought in
 * 2020 runs a current Android and reports eight cores, and neither number says whether a
 * full-screen mesh can be redrawn sixty times a second — the first is about software and the
 * second counts little cores that do no drawing. Either one would turn the effects off on
 * phones that carry them perfectly well, and a default that is wrong about a phone that is
 * fine is exactly the lie this is meant to avoid. What the memory facts catch is a phone the
 * system itself calls small; what the frames catch is every other phone that cannot keep up,
 * including a four-gigabyte one from 2020 that reports nothing unusual at all.
 */
internal object HeavyEffectsRules {

    /** Why a switch was turned off for this phone. */
    enum class Reason {
        /** [android.app.ActivityManager.isLowRamDevice]: the build itself says the phone is small. */
        LOW_RAM,

        /** The memory it reports, short of [SMALL_MEMORY_BYTES]. */
        MEMORY,

        /** The heap it gives an app, short of [SMALL_HEAP_MB]. */
        HEAP,

        /** Its own frames: the effects were drawn and the phone could not hold the pace. */
        FRAMES,
    }

    /** The figures [HeavyEffects] reads off the system, passed in so this stays free of Android. */
    data class Facts(
        val lowRamDevice: Boolean,
        val totalMemoryBytes: Long,
        val memoryClassMb: Int,
    )

    /**
     * A phone sold as having 3 GB reports a little under it, with what the system keeps for
     * itself taken off; one sold as 4 GB reports about 3.7.
     */
    const val SMALL_MEMORY_BYTES = 3_000_000_000L

    /**
     * A 2 GB phone gives an app 192 MB; 4 GB and up give 256 and more. [SMALL_MEMORY_BYTES]
     * already turns away the 2 GB phone, so this only catches a build that hands apps less
     * room than the memory it advertises would suggest.
     */
    const val SMALL_HEAP_MB = 192

    /** Every fact that says the effects are more than this phone carries; empty when it is fine. */
    fun reasonsFor(facts: Facts): List<Reason> = buildList {
        if (facts.lowRamDevice) add(Reason.LOW_RAM)
        if (facts.totalMemoryBytes < SMALL_MEMORY_BYTES) add(Reason.MEMORY)
        if (facts.memoryClassMb < SMALL_HEAP_MB) add(Reason.HEAP)
    }

    /** One stretch of the app's own frames: [frames] drawn, [late] of them slower than [LATE_FRAME_NANOS]. */
    data class Sample(val frames: Int, val late: Int)

    /**
     * Two frames of a 60 Hz phone. The effects are drawn for sixty frames a second, so a frame
     * that took longer than this missed at least one, whatever the panel runs at: on a 120 Hz
     * screen a healthy frame is 8 ms and a dropped one 16, and both are under it. The bar is
     * smoothness, not the panel's own rate.
     */
    const val LATE_FRAME_NANOS = 33_333_333L

    /** Frames in one window: about four seconds of drawing at sixty a second. */
    const val WINDOW_FRAMES = 240

    /** The share of a window that has to be late before the window counts against the phone. */
    const val LATE_SHARE = 0.35

    /** Windows in a row over [LATE_SHARE] that make one strike: some eight seconds of stutter. */
    const val WINDOWS_PER_STRIKE = 2

    /** Strikes in one sitting that turn the effects off straight away. */
    const val STRIKES_NOW = 3

    /** Sittings that have each carried a strike, after which the effects are turned off. */
    const val SITTINGS_BEFORE = 2

    /** Whether [sample] is one the phone could not hold the pace through. */
    fun isSlow(sample: Sample): Boolean =
        sample.frames >= WINDOW_FRAMES && sample.late >= sample.frames * LATE_SHARE

    /**
     * Whether what the frames have shown is enough to turn the effects off: three strikes in
     * one sitting, or a strike in each of two. One bad stretch is not enough, because a screen
     * full of artwork, a song starting or a page loading is heavy without the effects having
     * anything to do with it — and a switch taken away on that evidence would be the app
     * guessing about the phone it is running on.
     */
    fun leansLight(strikes: Int, sittings: Int): Boolean =
        strikes >= STRIKES_NOW || sittings >= SITTINGS_BEFORE
}
