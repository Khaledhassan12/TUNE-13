package khaled.hassan.tune13

import khaled.hassan.tune13.ui.components.glassShouldSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The rule that keeps the glass from drawing a pane with nothing behind it.
 *
 * A glass surface samples a backdrop that is recorded during a draw pass. With the
 * switch off nothing records it, and for the first frames after it comes on the
 * recording has not happened yet: either way the surface is the theme tint at the
 * transparency alpha, which is the see-through bar he photographed. The surface
 * draws the solid one until all three hold, and this is that rule.
 */
class GlassStartGuardTest {

    @Test
    fun aSwitchThatIsOffNeverSamples() {
        assertFalse(glassShouldSample(enabled = false, supported = true, backdropReady = true))
    }

    @Test
    fun aPhoneThatCannotDoItNeverSamples() {
        assertFalse(glassShouldSample(enabled = true, supported = false, backdropReady = true))
    }

    @Test
    fun theFirstFramesAfterTheSwitchHaveNoBackdropAndDoNotSample() {
        assertFalse(glassShouldSample(enabled = true, supported = true, backdropReady = false))
    }

    @Test
    fun withTheSwitchOnAndABackdropRecordedItSamples() {
        assertTrue(glassShouldSample(enabled = true, supported = true, backdropReady = true))
    }

    /**
     * The guard's other half, which the rule above cannot cover: something in the app
     * has to raise the flag, and lower it when sampling stops.
     *
     * This is the regression test for 1.23.9. The rollback that took the keep-alive out
     * deleted the only writer of [khaled.hassan.tune13.ui.components.glassBackdropReady]
     * and left the flag and its reader behind, so the flag stayed false for the life of
     * the process: every glass surface drew its solid fallback, and the Liquid Glass
     * switch did nothing at all with no crash and nothing failing here.
     */
    @Test
    fun theAppRaisesTheBackdropReadyFlagWhenSamplingStarts() {
        val writers = sourceWriters("glassBackdropReady.value = true")
        assertTrue(
            "nothing in app/src/main raises glassBackdropReady, so the glass can never sample",
            writers.isNotEmpty(),
        )
    }

    @Test
    fun theAppLowersTheBackdropReadyFlagWhenSamplingStops() {
        val writers = sourceWriters("glassBackdropReady.value = false")
        assertTrue(
            "nothing in app/src/main lowers glassBackdropReady, so a stale backdrop outlives sampling",
            writers.isNotEmpty(),
        )
    }

    /** Files under `app/src/main` whose Kotlin source contains [snippet]. */
    private fun sourceWriters(snippet: String): List<File> =
        mainSources().filter { it.readText().contains(snippet) }

    /** The app's main source set, found from wherever the test happens to run. */
    private fun mainSources(): List<File> {
        val direct = listOf("src/main/java", "app/src/main/java").map(::File).firstOrNull { it.isDirectory }
        var dir: File? = direct ?: File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null && !dir.isDirectory) dir = dir.parentFile
        var root: File? = dir
        while (root != null && !File(root, "app/src/main/java").isDirectory) root = root.parentFile
        val main = direct ?: File(root ?: error("app/src/main/java not found from ${System.getProperty("user.dir")}"), "app/src/main/java")
        return main.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }
}
