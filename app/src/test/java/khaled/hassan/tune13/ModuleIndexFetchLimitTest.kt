package khaled.hassan.tune13

import khaled.hassan.tune13.data.sources.module.ModuleManager
import khaled.hassan.tune13.data.sources.module.ModuleSandboxPolicy
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What fetching an index is allowed to cost.
 *
 * The read used to be `body.string()`, which holds every byte the server sends
 * and believes whatever length it declares. An index is a small document, so a
 * large one is either broken or not an index — and either way the app should
 * say so rather than grow the heap until the phone decides for it.
 */
class ModuleIndexFetchLimitTest {

    @Test
    fun `an index larger than the limit is refused instead of held in memory`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            val entry = """{"id":"m","name":"n"},"""
            val count = (ModuleSandboxPolicy.MAX_INDEX_BYTES / entry.length).toInt() + 10
            val body = """{"category:music":[""" + entry.repeat(count).removeSuffix(",") + "]}"
            assertTrue("the fixture has to be over the limit", body.length > ModuleSandboxPolicy.MAX_INDEX_BYTES)

            server.enqueue(MockResponse().setBody(body))
            val result = ModuleManager("test-source").fetchIndex(server.url("/index.json").toString())

            assertTrue("an index over the byte limit must fail", result.isFailure)
            assertTrue(
                "the failure has to name the limit, not a JSON parse error",
                result.exceptionOrNull()?.message.orEmpty().contains("exceeded"),
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `an index inside the limit is still read`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setBody("""{"category:music":[{"id":"m0","name":"Module 0"}]}"""))
            val result = ModuleManager("test-source").fetchIndex(server.url("/index.json").toString())

            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().map { it.id } == listOf("m0"))
        } finally {
            server.shutdown()
        }
    }
}
