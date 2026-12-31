package khaled.hassan.tune13

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * One store failing at start-up must not take the rest with it.
 *
 * The eleven stores on the startup thread ran as one block, so a throw ended the
 * thread silently and every store after it stayed uninitialised; the app then
 * crashed later with `UninitializedPropertyAccessException`, at the first search
 * or the first play, with nothing pointing at the store that actually failed.
 */
class StartupStepsTest {

    private var original: (String, Throwable) -> Unit = { _, _ -> }
    private val failures = mutableListOf<Pair<String, Throwable>>()

    @Before
    fun captureFailures() {
        original = StartupSteps.onFailure
        failures.clear()
        StartupSteps.onFailure = { name, error -> failures += name to error }
    }

    @After
    fun restore() {
        StartupSteps.onFailure = original
    }

    @Test
    fun `a failing step does not stop the next one`() {
        var reached = false

        StartupSteps.run("song cache") { throw IllegalStateException("cache is corrupt") }
        StartupSteps.run("spotify token") { reached = true }

        assertTrue("the next store must still open", reached)
    }

    @Test
    fun `the failure names the step it came from`() {
        val cause = IllegalStateException("cache is corrupt")

        StartupSteps.run("song cache") { throw cause }

        assertEquals(1, failures.size)
        assertEquals("song cache", failures.single().first)
        assertEquals(cause, failures.single().second)
    }

    @Test
    fun `a store that is slow to open still leaves the ones behind it open`() {
        val opened = mutableListOf<String>()

        StartupSteps.run("addon auth") {
            Thread.sleep(120)
            opened += "addon auth"
        }
        StartupSteps.run("sources") { opened += "sources" }

        assertEquals(listOf("addon auth", "sources"), opened)
        assertTrue("a slow open is not a failure", failures.isEmpty())
    }

    @Test
    fun `a step that returns normally reports nothing`() {
        StartupSteps.run("last played") { }

        assertTrue(failures.isEmpty())
    }

    @Test
    fun `an Error is not swallowed`() {
        try {
            StartupSteps.run("out of memory") { throw AssertionError("not an Exception") }
            fail("an Error must reach the thread, not be papered over")
        } catch (expected: AssertionError) {
            assertEquals("not an Exception", expected.message)
        }
    }
}
