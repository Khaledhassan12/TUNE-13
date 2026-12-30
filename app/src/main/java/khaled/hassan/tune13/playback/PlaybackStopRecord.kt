package khaled.hassan.tune13.playback

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Why playback ended, written down while it happens so the next stop is explained instead of
 * guessed.
 *
 * A phone that stops the music in the background leaves nothing behind: the notification goes,
 * the sound goes, and the app that is opened afterwards can only say that it is not playing. The
 * three things that end a playback session are told apart here, and only one of them is written
 * by the app:
 *
 * - the service ended and said why — the app was swiped away with the stop switch on, or the
 *   service was stopped while music was playing, or while nothing was;
 * - the process died — Android or a maker's killer took it, or it was reclaimed for memory. That
 *   is the case this file exists for, and it is found the honest way: the start of every session
 *   is written first, so a start that is never closed is a session nothing ended;
 * - nothing at all, when the phone keeps playing.
 *
 * It costs one small append at the start of a session and one at its end, on the service's own
 * thread, and nothing on the playback path: no timer, no frame, no notification and no work
 * while music plays. The file keeps the last [KEEP_LINES] lines, so it can be left running for
 * months and still be read in a moment.
 *
 * Where it is: `Android/data/<package>/files/playback-stops.txt` on the phone's storage, or the
 * app's own files directory on a phone that will not give out the external one. Every line is
 * also logged under [TAG], so a debug build shows the same record in logcat.
 */
object PlaybackStopRecord {

    /** The tag every line is logged under as well as written, for a debug build's logcat. */
    const val TAG = "PlaybackStop"

    private const val FILE_NAME = "playback-stops.txt"

    /** Lines kept: thirty sessions, each a start and an end. */
    private const val KEEP_LINES = 60

    /** What a session's first line says, so the one that never got an end can be found. */
    private const val STARTED = "  started"

    private var file: File? = null

    /** The clock, replaced by tests so a stamp can be checked without waiting for one. */
    internal var clock: () -> Long = { System.currentTimeMillis() }

    /**
     * Opens the record for this process, and writes the one line the previous process could not:
     * a session whose start is the last line in the file was never closed, which means the
     * process went away rather than the service ending.
     */
    fun install(context: Context) {
        val target = File(context.getExternalFilesDir(null) ?: context.filesDir, FILE_NAME)
        file = target
        val last = runCatching { target.readLines().lastOrNull() }.getOrNull() ?: return
        if (!last.contains(STARTED)) return
        write("died: nothing closed the session that started at " + last.substringBefore("  "))
    }

    /** A session has begun. */
    fun started() {
        write("started")
    }

    /**
     * The service ended, with [why] said in the words of whatever decided it. Called once, on
     * the way out; a session that ends without this line is the one [install] reports.
     */
    fun ended(why: String) {
        write("ended: $why")
    }

    /**
     * A copy of the record to hand to another app, or null when there is nothing to hand over.
     *
     * The copy goes into the one cache folder the app's FileProvider is allowed to share, so
     * what another app receives is that one text file and nothing else of this app's. The
     * record itself stays where it is, and a copy left behind is a cache the system may clear.
     */
    fun shareIntent(context: Context): Intent? {
        val copy = copyFor(context) ?: return null
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", copy)
        return Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The copy [shareIntent] hands over, or null when the record has nothing in it yet. */
    internal fun copyFor(context: Context): File? {
        val record = fileFor(context)
        if (!record.isFile || record.length() == 0L) return null
        val copy = File(File(context.cacheDir, "shared"), FILE_NAME)
        return runCatching {
            copy.parentFile?.mkdirs()
            record.copyTo(copy, overwrite = true)
        }.getOrNull()?.takeIf { it.length() > 0L }
    }

    /** What the file holds, newest last; empty where nothing has been written yet. */
    internal fun read(context: Context): List<String> =
        runCatching { fileFor(context).readLines() }.getOrDefault(emptyList())

    private fun fileFor(context: Context) = File(context.getExternalFilesDir(null) ?: context.filesDir, FILE_NAME)

    private fun write(line: String) {
        val target = file ?: return
        val stamped = stamp() + "  " + line
        Log.i(TAG, stamped)
        runCatching {
            target.parentFile?.mkdirs()
            target.appendText(stamped + "\n")
            val lines = target.readLines()
            if (lines.size > KEEP_LINES) {
                target.writeText(lines.takeLast(KEEP_LINES).joinToString("\n", postfix = "\n"))
            }
        }
    }

    private fun stamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(clock()))
}
