package khaled.hassan.tune13.data.crash

import android.content.Context
import java.io.File

/**
 * The guard that keeps a setting from bricking the app.
 *
 * A start writes a marker and removes it only once the app is up - a frame
 * drawn, and the app still here a few seconds later. If the next start finds
 * the marker still there, the last one died before it could draw, and the one
 * setting known to kill a frame, Liquid Glass, is turned off before the
 * composition rather than after it, with a line in Settings saying it was.
 *
 * The marker is a file rather than a preference on purpose: it has to be
 * written and read before the saved settings are, and it has to survive a
 * process that dies holding an unsaved preference.
 */
internal object SafeStart {

    private const val MARKER = "start-in-progress"

    /**
     * How long after a start counts as up. Long enough to cover the first
     * frames of a cold start on a slow phone, short enough that a start which
     * dies in the first seconds still leaves its marker for the next one.
     */
    const val SETTLE_MS = 8_000L

    private fun marker(context: Context) = File(context.filesDir, MARKER)

    /** True when the previous start never reached a drawn, settled frame. */
    fun previousStartFailed(context: Context): Boolean = marker(context).exists()

    /** Called before the composition; [markUp] removes it once the app is up. */
    fun markStarting(context: Context) {
        runCatching {
            marker(context).writeText(System.currentTimeMillis().toString())
        }
    }

    /** The app is up: the next start has nothing to guard against. */
    fun markUp(context: Context) {
        runCatching { marker(context).delete() }
    }
}
