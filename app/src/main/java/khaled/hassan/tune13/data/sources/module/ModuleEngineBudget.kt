package khaled.hassan.tune13.data.sources.module

/**
 * How much of this phone the module engines are allowed to take.
 *
 * The three limits this replaces never met: how many modules stay resident, how
 * many interpreters each may hold, and how much JS heap one interpreter may
 * allocate were independent constants, and twelve modules at three interpreters
 * of 64MB each multiply to 2.25 GiB of heap caps on a phone whose whole Java
 * heap is a quarter of a gigabyte. Each constant was reasonable on its own,
 * which is exactly how that goes unnoticed.
 *
 * So the budget is worked out from the device once, here, and the pool keeps to
 * it: [perEngineBytes] per interpreter, at most [maxLiveEngines] alive, and at
 * most [maxConcurrentCalls] of them in a call at the same time. The last one is
 * what makes the second one hold. A caller waiting at that gate is not holding
 * an interpreter, so there is always an idle one to close when room is needed -
 * which is what turns the module cap into a cap rather than a preference.
 */
internal data class ModuleEngineBudget(
    val perEngineBytes: Long,
    val maxLiveEngines: Int,
    val maxConcurrentCalls: Int,
) {
    /** What every interpreter alive at once may allocate between them. */
    val totalBytes: Long get() = perEngineBytes * maxLiveEngines

    /**
     * How many idle engines have to be closed before one more fits.
     *
     * Zero while there is room, so nothing is closed for a load that fits.
     * Once the cap is reached it is the excess to make up.
     */
    fun toFree(liveEngines: Int): Int = (liveEngines - maxLiveEngines + 1).coerceAtLeast(0)

    companion object {
        /**
         * The narrowest an interpreter is allowed to get.
         *
         * A module keeps its own parsed index, a request body or two and the
         * answer it is building, and it has always been allowed 64MB. This is
         * deliberately generous — half of that — so that no module which works
         * today starts failing: the total and the call gate are what bound the
         * device, and a per-engine figure small enough to break a working
         * module would trade one problem for a worse one.
         */
        const val MIN_PER_ENGINE_BYTES = 32L * 1024 * 1024

        /**
         * Half the app's heap, held between these two so neither end is absurd.
         *
         * The JS heap is native and is not part of the Java heap, so this is not
         * an account being spent; it is the one device-wide memory figure
         * available without a Context, and Android sizes it with the phone's own
         * memory class. It says what the phone is like, and the total follows it.
         */
        private const val MIN_TOTAL_BYTES = 192L * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 768L * 1024 * 1024

        /**
         * [liveEngineCap] is the module cap, so a whole index fits resident at
         * once - the reason that number is what it is. Where the device cannot
         * afford that many engines at the per-engine floor, the count follows
         * the budget down instead: a module that loses its interpreter is
         * rebuilt from the JS [ModuleManager] already holds, which costs an
         * evaluation and not a download.
         */
        fun forDevice(
            heapBytes: Long = Runtime.getRuntime().maxMemory(),
            liveEngineCap: Int = 12,
        ): ModuleEngineBudget {
            require(liveEngineCap > 0) { "A budget needs room for at least one engine" }
            val total = (heapBytes / 2).coerceIn(MIN_TOTAL_BYTES, MAX_TOTAL_BYTES)
            // The ceiling is the sandbox's own figure, so "the most an
            // interpreter may ever be allowed" stays one number in one place.
            val perEngine = (total / liveEngineCap)
                .coerceIn(MIN_PER_ENGINE_BYTES, ModuleSandboxPolicy.MEMORY_LIMIT_BYTES)
            val engines = (total / perEngine).toInt().coerceIn(1, liveEngineCap)
            return ModuleEngineBudget(
                perEngineBytes = perEngine,
                maxLiveEngines = engines,
                // Equal to the engine count on purpose: a call that cannot get
                // an interpreter has to be able to wait for one of its own to
                // come back, and that only finishes if the callers holding them
                // are not themselves waiting at this gate.
                maxConcurrentCalls = engines,
            )
        }
    }
}

/**
 * No interpreter can be made: every one this phone's budget allows is in use.
 *
 * Its own type because the caller's answer differs from a module that failed to
 * load. A pool that cannot grow should wait for one of its own engines to come
 * back rather than report the module as broken.
 */
internal class EngineBudgetExhausted :
    IllegalStateException("No module engine is free and the engine budget has no room for another")
