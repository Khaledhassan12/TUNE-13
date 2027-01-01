package khaled.hassan.tune13.benchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Coming back to a tab, as frames and as peak memory: Home -> Library -> Home ->
 * Search -> Home, twice, with the app already launched.
 *
 * The launch is in the setup block on purpose, so the frames below are the
 * returns and not the cold start that [HomeFirstScrollBenchmark] measures. The
 * setup also visits Library and Search once before measuring, so the peak memory
 * reported here is the one with every tab the phone is willing to keep already
 * built - the number that matters for a change which trades memory for frames.
 *
 * Read both numbers together. Frames alone would pay for themselves by keeping
 * every page in the app composed; the memory ceiling is what says how many tabs
 * a phone can afford, and `TabKeepAliveRules` is where that decision lives.
 *
 * A fresh install opens into the welcome flow, and while it is up the app clears
 * the tab bar's semantics (MainActivity's `clearAndSetSemantics`), so a tab can
 * not be found at all. [passOnboarding] takes the two taps the flow needs, in
 * the setup block, where it is not measured. Without it this test fails on every
 * fresh install with "the tab bar has no Library tab" - which is exactly what it
 * said before the step was added.
 *
 * Run it on a device or an emulator with:
 *   ./gradlew :benchmark:connectedBenchmarkAndroidTest \
 *     -Pandroid.testInstrumentationRunnerArguments.class=khaled.hassan.tune13.benchmark.TabReturnBenchmark
 * A number from an emulator says which way a change moved, not how the phone
 * feels; the phone is the judge of that.
 */
@RunWith(AndroidJUnit4::class)
class TabReturnBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    // MemoryUsageMetric is still an experimental API, and the benchmark module
    // compiles warnings as errors.
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun returnToHome() = benchmarkRule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric(), MemoryUsageMetric(MemoryUsageMetric.Mode.Max)),
        startupMode = StartupMode.COLD,
        iterations = 5,
        setupBlock = {
            // The emulator's display sleeps between tests, and a sleeping screen
            // has no app window to dump or tap.
            device.wakeUp()
            device.executeShellCommand("svc power stayon true")
            pressHome()
            startActivityAndWait()
            passOnboarding(this)
            // Every tab visited once, so all of them are built before the first
            // measurement and the memory figure includes them.
            tapTab(this, LIBRARY)
            tapTab(this, SEARCH)
            tapTab(this, HOME)
        },
    ) {
        tapTab(this, LIBRARY)
        tapTab(this, HOME)
        tapTab(this, SEARCH)
        tapTab(this, HOME)
    }

    /**
     * Takes the welcome flow, if this install is showing it.
     *
     * Page one does nothing until a name is typed, page two has the skip. The
     * whole thing is in the setup block, so none of it is measured. When the
     * flow has already been passed on this install there is no "Next" and this
     * returns at once.
     */
    private fun passOnboarding(scope: MacrobenchmarkScope) {
        settle(scope)
        val next = scope.device.wait(Until.findObject(By.text(NEXT)), ONBOARDING_TIMEOUT_MS)
        if (next == null) {
            // Either the flow was already passed on this install, or it never
            // appeared. The screen in the message says which.
            return
        }
        val field = scope.device.findObject(By.clazz("android.widget.EditText"))
            ?: fail(scope, "the welcome page has no text field")

        // The name has to land: page one does nothing until the field is not
        // empty, so a silent failure here is a Next that does nothing. Three
        // ways in, and the field is read back after each one.
        var typed = ""
        for (attempt in 1..3) {
            when (attempt) {
                1 -> {
                    field.click()
                    scope.device.waitForIdle()
                    Thread.sleep(800)
                    scope.device.executeShellCommand("input text $ONBOARDING_NAME")
                }
                2 -> scope.device.executeShellCommand("input keyboard text $ONBOARDING_NAME")
                else -> {
                    field.click()
                    field.text = ONBOARDING_NAME
                }
            }
            Thread.sleep(800)
            typed = editTextContents(scope)
            if (typed.isNotEmpty()) break
        }
        if (typed.isEmpty()) {
            fail(scope, "the name field would not take text after three attempts")
        }

        next.click()
        scope.device.waitForIdle()
        Thread.sleep(600)
        settle(scope)

        val skip = scope.device.wait(Until.findObject(By.text(SKIP_SIGN_IN)), ONBOARDING_TIMEOUT_MS)
            ?: fail(scope, "no \"$SKIP_SIGN_IN\" button after the name page")
        skip.click()
        scope.device.waitForIdle()
        if (!scope.device.wait(Until.hasObject(By.text(HOME)), ONBOARDING_TIMEOUT_MS)) {
            fail(scope, "no \"$HOME\" tab after skipping sign-in")
        }
    }

    /**
     * Clears anything the emulator itself has put on top of the app.
     *
     * Under a software GPU this emulator ANRs its own launcher, and the dialog is
     * the top window: nothing behind it can be seen or tapped until it goes. This
     * taps Wait when it is there, at most twice.
     */
    private fun settle(scope: MacrobenchmarkScope) {
        repeat(2) {
            val xml = hierarchy(scope)
            if (!xml.contains("isn't responding")) return
            val wait = nodeBounds(xml, "Wait")
            if (wait != null) {
                scope.device.click(wait[0], wait[1])
                scope.device.waitForIdle()
                Thread.sleep(1200)
            } else {
                return
            }
        }
    }

    /** The text currently in the first editable field, read off the hierarchy. */
    private fun editTextContents(scope: MacrobenchmarkScope): String {
        val xml = hierarchy(scope)
        val node = xml.split("<node ").firstOrNull { it.contains("android.widget.EditText") } ?: return ""
        return Regex("text=\"([^\"]*)\"").find(node)?.groupValues?.get(1) ?: ""
    }

    /** Centre of the first node whose text is exactly [label], from the hierarchy. */
    private fun nodeBounds(xml: String, label: String): IntArray? {
        for (node in xml.split("<node ")) {
            if (!node.contains("text=\"$label\"")) continue
            val match = Regex("bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"").find(node) ?: continue
            val (x1, y1, x2, y2) = match.destructured.toList().map { it.toInt() }
            return intArrayOf((x1 + x2) / 2, (y1 + y2) / 2)
        }
        return null
    }

    /** The live window hierarchy, as text. */
    private fun hierarchy(scope: MacrobenchmarkScope): String {
        val out = java.io.ByteArrayOutputStream()
        runCatching { scope.device.dumpWindowHierarchy(out) }
        return out.toString("UTF-8")
    }

    /**
     * Fails with the screen in the message.
     *
     * The instrumentation's own stdout does not reach the job log, so a println is
     * invisible; an exception message does reach it.
     */
    private fun fail(scope: MacrobenchmarkScope, why: String): Nothing {
        val xml = hierarchy(scope)
        val texts = Regex("text=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toSet()
        val packages = Regex("package=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toSet()
        error("$why. texts=$texts packages=$packages")
    }

    /** Taps a tab on the bar and waits for the page it opened to settle. */
    private fun tapTab(scope: MacrobenchmarkScope, label: String) {
        settle(scope)
        var tab = scope.device.wait(Until.findObject(By.text(label)), TAB_TIMEOUT_MS)
        if (tab == null) {
            // The bar draws no labels while it is collapsed, and a tap on it is
            // what expands it. Try that once before giving up.
            scope.device.click(scope.device.displayWidth / 2, scope.device.displayHeight - 90)
            scope.device.waitForIdle()
            tab = scope.device.wait(Until.findObject(By.text(label)), TAB_TIMEOUT_MS)
        }
        if (tab == null) fail(scope, "the tab bar has no \"$label\" tab")
        tab.click()
        scope.device.waitForIdle()
    }

    private companion object {
        /** The prod flavour's benchmark build: release shape, its own package. */
        const val PACKAGE = "khaled.hassan.tune13.benchmark"
        const val TAB_TIMEOUT_MS = 15_000L
        const val ONBOARDING_TIMEOUT_MS = 8_000L
        const val ONBOARDING_NAME = "Benchmark"
        const val NEXT = "Next"
        const val SKIP_SIGN_IN = "Skip sign in"
        const val HOME = "Home"
        const val LIBRARY = "Library"
        const val SEARCH = "Search"
    }
}
