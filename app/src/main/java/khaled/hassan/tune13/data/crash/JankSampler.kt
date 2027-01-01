package khaled.hassan.tune13.data.crash

import android.app.Activity
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Jank, counted off the render path and reported through the same path as a crash.
 *
 * The frames come from [FrameMetrics], which reports each frame the window
 * draws whether or not anybody is listening, and they arrive on a thread of our
 * own: nothing here runs on the thread that draws, and no extra frame is asked
 * for. The listener is added while an activity is started and removed when it
 * stops, so a screen nobody sees costs nothing.
 *
 * This is a second listener on the same window as the one HeavyEffects uses, and
 * that is deliberate: that one stops for good once the phone has been judged,
 * and jank is exactly what happens after that. Both are cheap - the frame is
 * delivered to a handler thread either way.
 *
 * The switch is asked before a frame is counted, not only before a report is
 * written, because "off" has to mean the app is not measuring at all.
 */
internal object JankSampler {

    private var observing: Activity? = null
    private var listening: Window? = null
    private var listener: Window.OnFrameMetricsAvailableListener? = null
    private var thread: HandlerThread? = null
    private var rule = JankWatch()

    /** Whether a report has already been written since this screen came up. */
    private var reportedThisScreen = false

    /** Watches this activity's frames while it is on screen. Safe to call more than once. */
    fun watch(activity: Activity) {
        val owner = activity as? LifecycleOwner ?: return
        if (observing === activity) return
        observing = activity
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = start(activity)

            override fun onStop(owner: LifecycleOwner) {
                if (observing === activity) stop()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                if (observing === activity) observing = null
            }
        })
    }

    private fun start(activity: Activity) {
        if (!CrashReporter.reportsAllowed()) return
        if (listening === activity.window) return
        if (listening != null) stop()
        val handlerThread = HandlerThread("jank-frames").also { it.start() }
        val handler = Handler(handlerThread.looper)
        thread = handlerThread
        rule = JankWatch()
        reportedThisScreen = false
        val frames = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            onFrame(activity, metrics)
        }
        listener = frames
        listening = activity.window.also { it.addOnFrameMetricsAvailableListener(frames, handler) }
    }

    private fun stop() {
        val frames = listener
        if (frames != null) listening?.removeOnFrameMetricsAvailableListener(frames)
        listener = null
        listening = null
        thread?.quitSafely()
        thread = null
        rule.reset()
    }

    private fun onFrame(activity: Activity, metrics: FrameMetrics) {
        if (!CrashReporter.reportsAllowed()) return
        // The stage breakdown is read here, off the render path, on the handler
        // thread the listener already owns: it costs five reads of numbers the
        // platform has finished with, and it is what turns "22 ms" into a cause.
        val stages = FrameStages(
            layoutNanos = metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
            drawNanos = metrics.getMetric(FrameMetrics.DRAW_DURATION),
            syncNanos = metrics.getMetric(FrameMetrics.SYNC_DURATION),
            commandNanos = metrics.getMetric(FrameMetrics.COMMAND_DURATION),
            gpuNanos = metrics.getMetric(FrameMetrics.GPU_DURATION),
        )
        val jank = rule.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION), stages) ?: return
        val trigger = if (reportedThisScreen) "on screen" else "screen entry"
        reportedThisScreen = true
        runCatching { CrashReporter.jank(activity.applicationContext, jank, trigger) }
    }
}
