package khaled.hassan.tune13

import khaled.hassan.tune13.data.sources.module.ModuleIndex
import khaled.hassan.tune13.data.sources.module.ModuleSandboxPolicy
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * How much of an index the app will take on.
 *
 * Every module an index lists becomes a coroutine, a download and an
 * interpreter, started at once. The index is a document somebody else wrote, so
 * its length is a decision about how much work this phone does — and it was a
 * decision they got to make.
 */
class ModuleIndexLimitTest {

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun indexOf(count: Int): String = buildString {
        append("""{"category:music":[""")
        repeat(count) { at ->
            if (at > 0) append(',')
            append("""{"id":"m$at","name":"Module $at","download":"m$at.js"}""")
        }
        append("]}")
    }

    @Test
    fun `an index cannot list more modules than the cap`() {
        val modules = ModuleIndex.parseModules(json, indexOf(ModuleSandboxPolicy.MAX_MODULES_IN_INDEX + 40))

        assertEquals(ModuleSandboxPolicy.MAX_MODULES_IN_INDEX, modules.size)
        assertEquals("m0", modules.first().id)
    }

    @Test
    fun `an index inside the cap is taken whole, in the order it was written`() {
        val modules = ModuleIndex.parseModules(json, indexOf(4))

        assertEquals(listOf("m0", "m1", "m2", "m3"), modules.map { it.id })
    }
}
