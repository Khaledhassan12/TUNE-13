package khaled.hassan.tune13.data.settings

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.util.Log
import android.view.Display
import khaled.hassan.tune13.ui.performance.supportedPerformanceRefreshRates

/**
 * What this phone says about itself, read once, in the time it takes to open a screen.
 *
 * Nine facts, each one a field or a single binder call, and not one of them is a measurement:
 * no benchmark, no timing pass, no file scan, no permission. That is the whole reason the
 * switch can do its work in well under a second. A measurement is not an option at all: it
 * would take seconds, and [HeavyEffectsRules] already argues that a phone is judged by what it
 * cannot draw rather than by how fast it says it is. See [MaximumPerformanceRules] for what
 * the facts mean.
 *
 * Two rules hold every read below:
 *
 * - **Nothing can fail the pass.** A system that will not answer is a fact about the phone, not
 *   an error: each read falls back to the value that decides nothing, and the profile then
 *   applies only the keys that are safe without it.
 * - **Nothing can run long.** The whole pass is bounded by [BUDGET_MILLIS]; once it is spent,
 *   the facts still unread take their fallbacks rather than holding up the switch. The reads
 *   that matter most are made first, so a phone that is slow to answer still gets its memory
 *   and its cores.
 */
internal object MaximumPerformanceFacts {

    /**
     * How long the pass may spend. Fifty milliseconds is about five frames: a read that has
     * not answered by then is a read that would cost the listener the second the switch
     * promised, and the profile is written to work without it.
     */
    const val BUDGET_MILLIS = 50L

    /**
     * Reads the phone. [manager] is the activity manager, passed in so the unknown-phone case
     * can be tested without a device that refuses to answer.
     */
    fun read(
        context: Context,
        manager: ActivityManager? = context.getSystemService(ActivityManager::class.java),
    ): MaximumPerformanceRules.Facts {
        val startedAt = System.nanoTime()
        fun spentMillis(): Long = (System.nanoTime() - startedAt) / 1_000_000

        // First, because everything else is optional and this is what the profile is built on.
        val memory = runCatching {
            manager?.let { service ->
                val info = ActivityManager.MemoryInfo().also { service.getMemoryInfo(it) }
                Triple(service.isLowRamDevice, info.totalMem, service.memoryClass)
            }
        }.getOrNull()

        val cores = runCatching { Runtime.getRuntime().availableProcessors() }.getOrDefault(1)

        // The one verdict that was measured: by HeavyEffects, from frames the app was drawing
        // anyway. Inherited, never recomputed here.
        val drawsSlowly = HeavyEffects.drawsSlowly

        val highestRefreshRate =
            if (spentMillis() < BUDGET_MILLIS) highestRefreshRate(context) else 0

        val power = if (spentMillis() < BUDGET_MILLIS) {
            runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull()
        } else {
            null
        }
        val powerSaveMode = runCatching { power?.isPowerSaveMode == true }.getOrDefault(false)
        val thermalSevere = runCatching {
            power != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        }.getOrDefault(false)

        // Read only to be said out loud: no setting in the profile depends on the disk.
        val freeBytes = if (spentMillis() < BUDGET_MILLIS) {
            runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(-1L)
        } else {
            -1L
        }

        val facts = MaximumPerformanceRules.Facts(
            lowRamDevice = memory?.first ?: false,
            totalMemoryBytes = memory?.second ?: 0L,
            memoryClassMb = memory?.third ?: 0,
            cores = cores,
            highestRefreshRate = highestRefreshRate,
            freeBytes = freeBytes,
            powerSaveMode = powerSaveMode,
            thermalSevere = thermalSevere,
            drawsSlowly = drawsSlowly,
        )
        Log.i(
            TAG,
            "read in ${spentMillis()} ms: ${facts.totalMemoryBytes / 1_000_000} MB, " +
                "${facts.memoryClassMb} MB heap, ${facts.cores} cores, " +
                "${facts.highestRefreshRate} Hz top, ${facts.freeBytes / 1_000_000} MB free, " +
                "saver ${facts.powerSaveMode}, hot ${facts.thermalSevere}, " +
                "draws slowly ${facts.drawsSlowly}",
        )
        return facts
    }

    /**
     * The highest rate the panel reports, or zero when no display answered.
     *
     * Read through the same helper the Settings screen uses, so the rate the profile writes is
     * one the panel actually offers and the existing picker agrees with it.
     */
    private fun highestRefreshRate(context: Context): Int = runCatching {
        val manager = context.getSystemService(DisplayManager::class.java) ?: return 0
        val display: Display? = manager.getDisplay(Display.DEFAULT_DISPLAY)
        display.supportedPerformanceRefreshRates().maxOrNull() ?: 0
    }.getOrDefault(0)

    private const val TAG = "MaxPerformance"
}
