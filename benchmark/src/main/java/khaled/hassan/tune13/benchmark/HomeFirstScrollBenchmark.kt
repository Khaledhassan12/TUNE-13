package khaled.hassan.tune13.benchmark

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The first touch of Home, as frames: a cold launch, then one scroll of the
 * feed, which is the moment Khaled describes as stuttering.
 *
 * Cold on purpose — the complaint is about the first time a screen is touched,
 * not about a warm process. Two things are measured in the same cold run:
 * StartupTimingMetric for the launch itself (timeToInitialDisplayMs, the
 * app-opening number) and FrameTimingMetric for the frames, because a slow
 * first scroll shows up as long frames, not as a slow launch.
 *
 * The feed is YouTube's and arrives over the network, so the scroll waits for
 * something scrollable to exist before it flings. On a runner with no account
 * and no feed, that wait is what the numbers below describe, and they are not
 * a measurement of Home; say so rather than quoting them.
 *
 * A fresh install opens into the welcome flow, and a launch that stops there is
 * not the launch anyone means. The setup takes that flow first, outside the
 * measured window, so the cold start below is the app opening onto Home.
 */
@RunWith(AndroidJUnit4::class)
class HomeFirstScrollBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun launchAndFirstScroll() = benchmarkRule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
        startupMode = StartupMode.COLD,
        iterations = 5,
        setupBlock = {
            pressHome()
            // Take the welcome flow if this install is showing it. Everything
            // here is outside the measurement; what it buys is a launch that
            // lands on Home instead of on the welcome screen.
            startActivityAndWait()
            passOnboarding(this)
            pressHome()
        },
    ) {
        startActivityAndWait()
        device.wait(Until.hasObject(By.scrollable(true)), FEED_TIMEOUT_MS)
        device.waitForIdle()
        repeat(2) {
            device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
            device.waitForIdle()
        }
    }

    /**
     * Takes the welcome flow, if this install is showing it.
     *
     * Page one does nothing until a name is typed, page two has the skip. When
     * the flow has already been passed on this install there is no "Next" and
     * this returns at once.
     */
    private fun passOnboarding(scope: MacrobenchmarkScope) {
        val next = scope.device.wait(Until.findObject(By.text(NEXT)), ONBOARDING_TIMEOUT_MS)
        if (next == null) return
        val field = scope.device.findObject(By.clazz("android.widget.EditText"))
        if (field == null) {
            dump(scope, "the welcome page has no text field to put a name in")
            return
        }
        field.text = ONBOARDING_NAME
        scope.device.waitForIdle()
        next.click()
        scope.device.waitForIdle()
        val skip = scope.device.wait(Until.findObject(By.text(SKIP_SIGN_IN)), ONBOARDING_TIMEOUT_MS)
        if (skip == null) {
            dump(scope, "the second welcome page has no \"$SKIP_SIGN_IN\" button")
            return
        }
        skip.click()
        scope.device.waitForIdle()
        if (!scope.device.wait(Until.hasObject(By.text(HOME)), ONBOARDING_TIMEOUT_MS)) {
            dump(scope, "the welcome is gone but no \"$HOME\" tab is readable")
        }
    }

    /** Prints what is actually on the screen, so a failure names its own cause. */
    private fun dump(scope: MacrobenchmarkScope, why: String) {
        scope.device.executeShellCommand("uiautomator dump /sdcard/ui.xml >/dev/null 2>&1")
        val xml = scope.device.executeShellCommand("cat /sdcard/ui.xml").replace('\n', ' ')
        println("UI_DUMP[$why]: ${xml.take(6000)}")
    }

    private companion object {
        /** The prod flavour's benchmark build: release shape, its own package. */
        const val PACKAGE = "khaled.hassan.tune13.benchmark"
        const val FEED_TIMEOUT_MS = 15_000L
        const val ONBOARDING_TIMEOUT_MS = 8_000L
        const val ONBOARDING_NAME = "Benchmark"
        const val NEXT = "Next"
        const val SKIP_SIGN_IN = "Skip sign in"
        const val HOME = "Home"
    }
}
