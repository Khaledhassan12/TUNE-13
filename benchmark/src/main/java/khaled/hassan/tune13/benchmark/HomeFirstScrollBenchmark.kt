package khaled.hassan.tune13.benchmark

import androidx.benchmark.macro.FrameTimingMetric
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

    private companion object {
        /** The prod flavour's benchmark build: release shape, its own package. */
        const val PACKAGE = "khaled.hassan.tune13.benchmark"
        const val FEED_TIMEOUT_MS = 15_000L
    }
}
