package khaled.hassan.tune13

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The four stores opened on the `startup-init` thread are opened one at a time,
 * through [StartupSteps].
 *
 * Run as one block, a throw in the first ended that thread and left the other
 * three uninitialised: `backgroundInit.join()` on the main thread returns
 * normally, so nothing noticed, and the app carried on to fail much later with
 * `UninitializedPropertyAccessException` at the first search or the first play.
 * [StartupStepsTest] proves the mechanism; this proves the application actually
 * uses it for these four, which is the part that regresses when a store is
 * added or the block is tidied.
 *
 * A source check, in the manner of [AppIconAliasTest]: opening the real
 * Application needs a device, a Keystore, and a store to make fail on demand.
 */
class StartupWiringTest {

    private val application =
        File("src/main/java/khaled/hassan/tune13/Tune13Application.kt").readText()

    private fun linesFor(call: String): List<String> =
        application.lines().filter { it.contains(call) }
            .ifEmpty { throw AssertionError("$call is not in Tune13Application any more") }

    @Test
    fun `every store on the startup thread is opened through StartupSteps`() {
        listOf(
            "SourceRegistry.init(",
            "FeedStore.init(",
            "AndroidStreamHooks.initInnerTubeX(",
            "CanvasCache.init(",
        ).forEach { call ->
            linesFor(call).forEach { line ->
                assertTrue(
                    "$call is opened outside StartupSteps.run: ${line.trim()}",
                    line.contains("StartupSteps.run("),
                )
            }
        }
    }

    @Test
    fun `the startup thread is still joined before onCreate returns`() {
        assertTrue(
            "backgroundInit.join() keeps every later step from seeing a half-open store",
            application.contains("backgroundInit.join()"),
        )
    }

    @Test
    fun `the startup thread names the steps it runs`() {
        listOf("sources", "feeds", "innertube x", "canvas cache").forEach { name ->
            assertTrue(
                "no step named \"$name\": a failure would be logged without saying which store",
                application.contains("StartupSteps.run(\"$name\")"),
            )
        }
    }

    @Test
    fun `no store is opened with a bare call beside the guarded ones`() {
        val bare = linesFor("SourceRegistry.init(").filterNot { it.contains("StartupSteps.run(") }
        assertFalse("a bare SourceRegistry.init( survives: $bare", bare.isNotEmpty())
    }
}
