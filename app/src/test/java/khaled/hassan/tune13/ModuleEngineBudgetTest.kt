package khaled.hassan.tune13

import khaled.hassan.tune13.data.sources.module.ModuleEngineBudget
import khaled.hassan.tune13.data.sources.module.ModuleSandboxPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a phone is allowed to spend on module interpreters.
 *
 * The limits this replaced were three constants that never met: twelve modules,
 * three interpreters each, 64MB of heap each. Their product was 2.25 GiB, which
 * is not a limit at all — it is a number nobody had multiplied out. These are
 * the cases that say the product now stays inside what a phone has, whatever
 * the phone is.
 */
class ModuleEngineBudgetTest {

    private val mb = 1024L * 1024L

    @Test
    fun `a small phone trades engine count for a share no module can trip over`() {
        val budget = ModuleEngineBudget.forDevice(heapBytes = 192L * mb, liveEngineCap = 12)

        // The per-engine floor wins over the module count: six engines of the
        // generous minimum, rather than twelve squeezed ones that a module
        // working today could fail on.
        assertEquals(ModuleEngineBudget.MIN_PER_ENGINE_BYTES, budget.perEngineBytes)
        assertEquals(6, budget.maxLiveEngines)
        assertEquals(192L * mb, budget.totalBytes)
    }

    @Test
    fun `a whole index stays resident wherever the phone can afford it`() {
        val budget = ModuleEngineBudget.forDevice(heapBytes = 4096L * mb, liveEngineCap = 12)

        assertEquals(12, budget.maxLiveEngines)
        assertEquals(ModuleSandboxPolicy.MEMORY_LIMIT_BYTES, budget.perEngineBytes)
    }

    @Test
    fun `a bigger phone may spend more, up to the sandbox's own ceiling`() {
        val mid = ModuleEngineBudget.forDevice(heapBytes = 1024L * mb, liveEngineCap = 12)
        assertTrue(mid.perEngineBytes >= ModuleEngineBudget.MIN_PER_ENGINE_BYTES)
        assertTrue(mid.perEngineBytes <= ModuleSandboxPolicy.MEMORY_LIMIT_BYTES)
        assertTrue(mid.totalBytes <= 768L * mb)

        val large = ModuleEngineBudget.forDevice(heapBytes = 8192L * mb, liveEngineCap = 12)
        assertEquals(ModuleSandboxPolicy.MEMORY_LIMIT_BYTES, large.perEngineBytes)
        assertEquals(768L * mb, large.totalBytes)
    }

    @Test
    fun `no device is allowed past the ceiling that made the old product absurd`() {
        listOf(64L, 192L, 256L, 512L, 1024L, 4096L, 65536L).forEach { heapMb ->
            val budget = ModuleEngineBudget.forDevice(heapBytes = heapMb * mb, liveEngineCap = 12)
            assertTrue(
                "heap ${heapMb}MB produced a ${budget.totalBytes} byte budget",
                budget.totalBytes <= 768L * mb,
            )
            assertTrue(budget.perEngineBytes >= ModuleEngineBudget.MIN_PER_ENGINE_BYTES)
            assertTrue(budget.perEngineBytes <= ModuleSandboxPolicy.MEMORY_LIMIT_BYTES)
        }
    }

    @Test
    fun `nothing is closed while there is room, and the excess once there is not`() {
        val budget = ModuleEngineBudget.forDevice(heapBytes = 512L * mb, liveEngineCap = 12)
        val cap = budget.maxLiveEngines

        assertEquals(0, budget.toFree(0))
        assertEquals(0, budget.toFree(cap - 1))
        assertEquals(1, budget.toFree(cap))
        assertEquals(3, budget.toFree(cap + 2))
    }

    @Test
    fun `calls and engines are the same number, so eviction always has a victim`() {
        // The invariant the whole cap rests on: a caller waiting at the gate
        // holds no interpreter, so when the cap is reached the pool it wants
        // room in cannot be every pool there is.
        listOf(128L, 256L, 512L, 2048L).forEach { heapMb ->
            val budget = ModuleEngineBudget.forDevice(heapBytes = heapMb * mb, liveEngineCap = 12)
            assertTrue(budget.maxConcurrentCalls <= budget.maxLiveEngines)
        }
    }
}
