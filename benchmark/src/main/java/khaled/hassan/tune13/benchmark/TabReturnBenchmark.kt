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
        val next = scope.device.wait(Until.findObject(By.text(NEXT)), ONBOARDING_TIMEOUT_MS)
            ?: return
        scope.device.findObject(By.clazz("android.widget.EditText"))?.text = ONBOARDING_NAME
        scope.device.waitForIdle()
        next.click()
        scope.device.waitForIdle()
        scope.device.wait(Until.findObject(By.text(SKIP_SIGN_IN)), ONBOARDING_TIMEOUT_MS)?.click()
        scope.device.waitForIdle()
        // The welcome animates out over the app; the bar is only readable once
        // it has gone.
        scope.device.wait(Until.hasObject(By.text(HOME)), ONBOARDING_TIMEOUT_MS)
    }

    /** Taps a tab on the bar and waits for the page it opened to settle. */
    private fun tapTab(scope: MacrobenchmarkScope, label: String) {
        val tab = scope.device.wait(Until.findObject(By.text(label)), TAB_TIMEOUT_MS)
            ?: error("the tab bar has no \"$label\" tab")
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
