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
        val next = scope.device.wait(Until.findObject(By.text(NEXT)), ONBOARDING_TIMEOUT_MS)
            ?: return
        // The name page does nothing until a name is in the field. Typing goes
        // through the shell, into whatever has focus, because a Compose field
        // does not always take a UiObject2 text set.
        scope.device.findObject(By.clazz("android.widget.EditText"))?.let { field ->
            field.click()
            scope.device.waitForIdle()
            scope.device.executeShellCommand("input text $ONBOARDING_NAME")
            scope.device.waitForIdle()
        }
        // The field's own Done action is the same call as the button.
        scope.device.executeShellCommand("input keyevent 66")
        scope.device.waitForIdle()
        var skip = scope.device.wait(Until.findObject(By.text(SKIP_SIGN_IN)), 3_000)
        if (skip == null) {
            next.click()
            scope.device.waitForIdle()
            skip = scope.device.wait(Until.findObject(By.text(SKIP_SIGN_IN)), ONBOARDING_TIMEOUT_MS)
        }
        if (skip == null) fail(scope, "no \"$SKIP_SIGN_IN\" button after the name page")
        skip.click()
        scope.device.waitForIdle()
        if (!scope.device.wait(Until.hasObject(By.text(HOME)), ONBOARDING_TIMEOUT_MS)) {
            fail(scope, "no \"$HOME\" tab after skipping sign-in")
        }
    }

    /**
     * Fails with the screen in the message.
     *
     * The instrumentation's own stdout does not reach the job log, so a println
     * is invisible; an exception message does reach it. This is why the dump is
     * in the message rather than printed.
     */
    private fun fail(scope: MacrobenchmarkScope, why: String): Nothing {
        val out = java.io.ByteArrayOutputStream()
        val dumped = runCatching { scope.device.dumpWindowHierarchy(out) }.isSuccess
        val xml = out.toString("UTF-8").replace('\n', ' ')
        // The app's own crash buffer, because a missing window is either a
        // sleeping screen or a dead process and only this tells them apart.
        val crash = runCatching { scope.device.executeShellCommand("logcat -d -b crash -t 200") }
            .getOrDefault("").replace('\n', ' ')
        val app = runCatching {
            scope.device.executeShellCommand("logcat -d -t 400 | grep -iE 'tune13|AndroidRuntime' | tail -40")
        }.getOrDefault("").replace('\n', ' ')
        error("$why. dumped=$dumped Crash: ${crash.take(1500)} Log: ${app.take(1500)} Screen: ${xml.take(1500)}")
    }

    /** Taps a tab on the bar and waits for the page it opened to settle. */
    private fun tapTab(scope: MacrobenchmarkScope, label: String) {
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
