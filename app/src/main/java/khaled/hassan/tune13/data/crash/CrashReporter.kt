package khaled.hassan.tune13.data.crash

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.util.Locale
import java.util.concurrent.Executors
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Crash reports that reach the developer without anybody taking a screenshot.
 *
 * Three rules shape this, and they are the ones to keep in mind when changing it:
 *
 * 1. A report is written to disk first and sent second. A crash that happens
 *    with no network still has to survive, so nothing is thrown away because it
 *    could not be uploaded at the moment it happened.
 * 2. The payload is [CrashReport], whose fields are an allow-list. Nothing else
 *    is ever serialised, whatever a caller has to hand.
 * 3. Nothing personal. No song titles, no file names, no addresses - the
 *    breadcrumbs are the app's own words and the stack is scrubbed by
 *    [CrashScrubber].
 */
object CrashReporter {

    /** Where reports wait for a network. */
    private const val FOLDER = "crash-reports"

    /** Where a report the intake refused waits instead of blocking the queue. */
    private const val REJECTED_FOLDER = "crash-reports-rejected"

    private const val MEGABYTE = 1024L * 1024L

    /** The heap size, in MB, that separates a small phone from a large one. */
    private const val MID_MEMORY_CLASS_MB = 192

    /** Where the newest stop already reported is remembered. */
    private const val STOP_MARKER = "crash-reports-last-stop"

    /** How many of Android's recorded exits are looked at on a start. */
    private const val STOP_LOOKBACK = 8

    /** The intake. One endpoint, ours, and nothing else sees the report. */
    private const val ENDPOINT = "https://tune13-crash-intake.khaledhassan12.workers.dev/crash"

    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "crash-reports").apply { isDaemon = true }
    }

    private val breadcrumbs = Breadcrumbs()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile private var screen: String? = null
    @Volatile private var installed = false

    /**
     * Whether a report is being written right now.
     *
     * The handler runs on the thread that is already dying, and writing the file
     * can itself throw - a full disk, a folder that cannot be made. Without this
     * the handler would re-enter on its own failure, and a crash loop would be
     * two reports per crash.
     */
    @Volatile private var recording = false

    /**
     * Whether reports are on, asked at every use. See [CrashSwitch] for why it
     * is a question and not a value.
     */
    @Volatile private var switch = CrashSwitch { false }

    /** The context [install] was given, so the folder can be cleared without one. */
    @Volatile private var application: Context? = null

    /**
     * How many of the app's activities are in front of the listener right now.
     *
     * Counted as they start and stop rather than asked of a lifecycle object:
     * the crash handler runs on the thread that is dying, and a report has to be
     * built from what is already in memory, not from a query that could block.
     * Two activities briefly overlap during a transition, which is why it is a
     * count and not a flag.
     */
    @Volatile private var startedActivities = 0

    /** When this process came up, so a report can say how long it had been running. */
    @Volatile private var startedAtElapsed = 0L

    /** Where the user is, so a report can say which screen they were on. */
    fun screen(name: String) {
        screen = name
    }

    /** One line about something the app just did. Its own words, never a title. */
    fun breadcrumb(text: String) {
        breadcrumbs.add(text)
    }

    /**
     * Takes over uncaught exceptions. The previous handler still runs, so the
     * app dies exactly as it would have without this.
     *
     * Nothing is sent from here: this runs before the saved settings have been
     * read, so a flush now would go out before anyone could know the switch is
     * off. The app calls [sendPending] once that answer is in hand.
     */
    fun install(context: Context, enabled: () -> Boolean) {
        if (installed) return
        installed = true
        switch = CrashSwitch(enabled)
        val app = context.applicationContext
        application = app
        startedAtElapsed = SystemClock.elapsedRealtime()
        (app as? Application)?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { startedActivities += 1 }
            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(app, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Whether a report may be written or sent right now. */
    private fun isEnabled(): Boolean = switch.on()

    /**
     * The same question, for the frame sampler.
     *
     * Asked before a frame is counted rather than only before a report is
     * written: off has to mean the app is not measuring at all, not that it is
     * measuring and then throwing the answer away.
     */
    internal fun reportsAllowed(): Boolean = isEnabled()

    /**
     * Throws away what is waiting, for when the listener turns reports off.
     *
     * Off has to mean off: a folder of reports left sitting there while the
     * listener believes reporting is disabled is the one thing the switch is
     * meant to prevent.
     */
    fun discardPending() {
        val context = application ?: return
        io.execute { runCatching { PendingReports.discard(pendingFolder(context)) } }
    }

    private fun record(context: Context, throwable: Throwable) {
        if (!isEnabled()) return
        if (recording) return
        recording = true
        try {
            write(context, throwable)
        } finally {
            recording = false
        }
    }

    private fun write(context: Context, throwable: Throwable) {
        val report = report(context, stackOf(throwable))
        val folder = pendingFolder(context)
        folder.mkdirs()
        val file = File(folder, "${System.currentTimeMillis()}.json")
        file.writeText(report.toJson().toString())
        // A crash loop writes one file per crash with nobody to read them until
        // the next start, so the folder is kept inside its budget here too.
        PendingReports.prune(folder)
    }

    /**
     * The report as it would leave the phone, built from what is on hand.
     *
     * Visible for tests, and the only builder there is: [record] is its one
     * caller in the app, and it runs inside the uncaught-exception handler
     * where no test can follow. A test that a breadcrumb reaches this payload
     * is therefore a test of the payload itself, not of a copy of it.
     */
    internal fun report(context: Context?, stack: String, kind: String = KIND_CRASH): CrashReport {
        val memory = context?.let(::memory)
        return CrashReport(
            stack = stack,
            breadcrumbs = breadcrumbs.snapshot(),
            screen = screen,
            appVersion = context?.let(::appVersion) ?: "unknown",
            versionCode = context?.let(::versionCode) ?: 0,
            device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            locale = Locale.getDefault().toLanguageTag(),
            occurredAt = Instant.now().toString(),
            kind = kind,
            deviceClass = memory?.deviceClass ?: "unknown",
            memoryClassMb = memory?.memoryClassMb ?: -1,
            freeMemoryMb = memory?.freeMemoryMb ?: -1,
            heapUsedMb = memory?.heapUsedMb ?: -1,
            foreground = startedActivities > 0,
            sessionAgeMs = if (startedAtElapsed == 0L) -1L else SystemClock.elapsedRealtime() - startedAtElapsed,
        )
    }

    /** What the phone had left, read at the moment of the crash and never later. */
    private data class Memory(
        val deviceClass: String,
        val memoryClassMb: Int,
        val freeMemoryMb: Int,
        val heapUsedMb: Int,
    )

    /**
     * The phone's own answer to "how much room is there", not a guess from its
     * model name.
     *
     * The device class is what makes a cause attributable: the same exception
     * arriving from every phone is one bug, and one arriving only from the
     * phones that call themselves low-RAM is another. A phone that cannot answer
     * leaves the fields unknown rather than filling them with a number that
     * would be read as real.
     */
    private fun memory(context: Context): Memory? = runCatching {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return@runCatching null
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        val runtime = Runtime.getRuntime()
        Memory(
            deviceClass = when {
                manager.isLowRamDevice -> "low"
                manager.memoryClass <= MID_MEMORY_CLASS_MB -> "mid"
                else -> "high"
            },
            memoryClassMb = manager.memoryClass,
            freeMemoryMb = (info.availMem / MEGABYTE).toInt(),
            heapUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / MEGABYTE).toInt(),
        )
    }.getOrNull()

    /**
     * A startup step that failed without crashing the app.
     *
     * Held rather than written, because this runs before the saved settings have
     * been read: writing now would be a report from somebody who may have turned
     * reports off. [sendPending] writes them once the switch can answer.
     */
    internal fun startupFailure(step: String, error: Throwable) {
        StartupFailures.add(step, stackOf(error))
    }

    /**
     * Writes the held startup failures, one report each.
     *
     * The step's name is the first line and its stack follows, so the report says
     * which store broke before it says why. The switch is asked here, once: off
     * leaves the buffer alone rather than throwing it away, because a report that
     * was never written is not one the listener has refused to send.
     */
    private fun writeStartupFailures(context: Context) {
        if (!isEnabled()) return
        val waiting = StartupFailures.takeAll()
        if (waiting.isEmpty()) return
        val folder = pendingFolder(context)
        folder.mkdirs()
        waiting.forEachIndexed { index, entry ->
            runCatching {
                File(folder, System.currentTimeMillis().toString() + "-" + index + "-startup.json")
                    .writeText(report(context, entry, kind = KIND_STARTUP).toJson().toString())
            }
        }
        PendingReports.prune(folder)
    }

    /**
     * One jank report, from the frame sampler.
     *
     * Written and sent exactly like a crash, so jank needs no path of its own. A
     * jank report has no exception, so the stack field carries the measured line
     * instead: the numbers are the whole of what happened.
     */
    internal fun jank(context: Context, jank: JankWatch.Jank, trigger: String) {
        if (!isEnabled() || recording) return
        recording = true
        try {
            val app = context.applicationContext
            val folder = pendingFolder(app)
            folder.mkdirs()
            File(folder, System.currentTimeMillis().toString() + ".json")
                .writeText(jankReport(app, jank, trigger).toJson().toString())
            PendingReports.prune(folder)
            sendPending(app)
        } finally {
            recording = false
        }
    }

    /**
     * The report a jank sample becomes. Visible for tests, the only builder there is.
     *
     * The stage breakdown goes between the frame numbers and the trigger: the
     * line still opens with the numbers and still ends with the trigger, and a
     * reader gets the explanation in the middle where it belongs. A window with
     * no breakdown is the line exactly as it was.
     */
    internal fun jankReport(context: Context?, jank: JankWatch.Jank, trigger: String): CrashReport {
        val stages = jank.stages
        val line = if (stages == null) jank.line() else jank.line() + " · " + stages.describe()
        return report(context, line + " (" + trigger + ")", kind = KIND_JANK)
    }

    /**
     * Sends whatever is waiting, on the calling thread.
     *
     * The retry worker's entry point: it is already off the main thread, and it
     * has to be able to say when it is done, which the executor below cannot.
     */
    internal fun sendPendingNow(context: Context) {
        runCatching { flush(context.applicationContext) }
    }

    /**
     * Sends whatever is waiting, oldest first, and deletes what was accepted.
     *
     * Called by the app once the saved settings are loaded, which is the first
     * moment the switch can answer for the listener.
     */
    fun sendPending(context: Context) {
        val app = context.applicationContext
        io.execute {
            // Wrapped whole: this runs on our own thread, and an exception here
            // would reach the default handler and take the app down from inside
            // the crash reporter itself.
            runCatching {
                // Everything that was waiting for the switch to answer goes first:
                // the startup failures that were held, then the stops Android
                // recorded. All of them land in the same folder, so the flush that
                // follows sends them with everything else.
                writeStartupFailures(app)
                recordStops(app)
                flush(app)
            }
        }
    }

    /**
     * Turns the stops Android recorded into reports of their own.
     *
     * Read once per start, after the switch can answer. Only the newest few are
     * asked for, and the newest timestamp seen is kept on disk, so a stop is
     * reported once and never again on every launch afterwards.
     *
     * What cannot be borrowed is the heap: [CrashReport.heapUsedMb] and
     * [CrashReport.freeMemoryMb] are read from the process that is running now,
     * so they are left at -1 here rather than passed off as the dead one's. The
     * phone's memory class is a different thing - it is a property of the phone,
     * so it describes both - and the dead process's own memory comes from
     * Android's record, which is the only place it survives. Until this, every
     * eviction arrived as `unknown` with no figures at all, which is why a
     * memory problem could be counted but never located.
     */
    private fun recordStops(context: Context) {
        if (!isEnabled()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching
            val seenFile = File(context.filesDir, STOP_MARKER)
            val seen = runCatching { seenFile.readText().trim().toLong() }.getOrDefault(0L)
            var newest = seen
            val exits = manager.getHistoricalProcessExitReasons(null, 0, STOP_LOOKBACK) ?: return@runCatching
            // The phone's own memory class, read once: it is the same for the
            // process that died as for this one, so filling it here is honest
            // rather than borrowed.
            val phoneMemory = memory(context)
            for (exit in exits) {
                val kind = ExitReports.kindFor(exit.reason) ?: continue
                if (exit.timestamp <= seen) continue
                val trace = runCatching {
                    exit.traceInputStream?.use { stream -> stream.bufferedReader().readText() }
                }.getOrNull()
                val body = ExitReports.trimTrace(trace.orEmpty())
                val head = ExitReports.firstLine(exit.reason, exit.pss, exit.rss, exit.importance)
                val report = CrashReport(
                    stack = if (body.isEmpty()) head else head + "\n" + body,
                    // Empty on purpose: the breadcrumbs ring and the screen name
                    // belong to the process reading this record, which is not the
                    // one that died. Filling them in would put this session's
                    // last few actions under a crash that happened before it
                    // existed, which reads as evidence and is not.
                    breadcrumbs = emptyList(),
                    screen = null,
                    // The version that WROTE this, which is the build running
                    // now. Android's exit record carries no version, so after an
                    // update the first stops reported belong to the build before
                    // it: a `stop` row whose app_version is one newer than the
                    // fault is that, not a bug in the new build. Read a stop's
                    // version as "at or after".
                    appVersion = appVersion(context),
                    versionCode = versionCode(context),
                    device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    locale = Locale.getDefault().toLanguageTag(),
                    occurredAt = Instant.ofEpochMilli(exit.timestamp).toString(),
                    kind = kind,
                    deviceClass = phoneMemory?.deviceClass ?: "unknown",
                    memoryClassMb = phoneMemory?.memoryClassMb ?: -1,
                    exitPssMb = ExitReports.megabytes(exit.pss),
                    exitRssMb = ExitReports.megabytes(exit.rss),
                    exitImportance = exit.importance,
                )
                val folder = pendingFolder(context)
                folder.mkdirs()
                File(folder, exit.timestamp.toString() + ".json").writeText(report.toJson().toString())
                newest = maxOf(newest, exit.timestamp)
                // The marker moves as each report is written, not once at the end
                // of the walk. A start that threw halfway through used to leave it
                // behind and report the same stops again on the next start, which
                // is how fifty rows arrived for thirty exits.
                if (newest > seen) runCatching { seenFile.writeText(newest.toString()) }
            }
            PendingReports.prune(pendingFolder(context))
        }
    }

    private fun flush(context: Context) {
        if (!isEnabled()) return
        val folder = pendingFolder(context)
        // Before sending, so a folder left by an older build - or by a session
        // that never had a network - is brought inside the budget first.
        PendingReports.prune(folder)
        val left = runCatching {
            sendQueue(folder, File(context.filesDir, REJECTED_FOLDER)) { json -> post(json) }
        }.getOrDefault(false)
        // Something is still waiting: ask for a moment when there is a network,
        // instead of waiting for the next start that may be days away.
        if (left) CrashRetry.schedule(context)
    }

    /**
     * Walks the folder oldest first and says whether anything is still waiting.
     *
     * The one rule this exists for: a single report the intake will never accept
     * must not sit at the head of the queue and stop every report behind it. An
     * answer that can never change moves that file aside, and the walk carries
     * on; an answer that might change tomorrow stops the walk, because the
     * reports behind it are older than the one that is waiting.
     */
    internal fun sendQueue(
        folder: File,
        rejected: File,
        enabled: () -> Boolean = ::isEnabled,
        send: (String) -> Send,
    ): Boolean {
        val files = folder.listFiles()?.sortedBy { it.name } ?: return false
        for (file in files) {
            // The switch can flip while this runs, and a report written before
            // that is no longer something the listener wants sent.
            if (!enabled()) return true
            val body = runCatching { file.readText() }.getOrNull() ?: continue
            // A stored report is re-validated on the way out: what is on disk is
            // not trusted to be what the server is allowed to see.
            val report = CrashReport.fromJson(body)
            if (report == null) {
                file.delete()
                continue
            }
            when (runCatching { send(report.toJson().toString()) }.getOrDefault(Send.RETRY)) {
                Send.ACCEPTED -> file.delete()
                Send.DROP -> {
                    // Kept on the phone, out of the way, rather than deleted: it
                    // is evidence of a bug in the payload even when the intake
                    // will not take it.
                    rejected.mkdirs()
                    runCatching { file.renameTo(File(rejected, file.name)) }
                        .onFailure { file.delete() }
                    PendingReports.prune(rejected)
                }
                Send.RETRY -> return true
            }
        }
        return false
    }

    private fun post(json: String): Send {
        val request = Request.Builder()
            .url(ENDPOINT)
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            return outcomeFor(response.code)
        }
    }

    /** What an answer from the intake means for the report that produced it. */
    internal fun outcomeFor(code: Int): Send = when {
        code in 200..299 -> Send.ACCEPTED
        // The answer might be different in a minute: a spent allowance, a
        // server having a bad day, a proxy in between.
        code == 429 || code >= 500 -> Send.RETRY
        // The intake read the report and will never want it: too large, not
        // json, no stack, or a route that no longer exists.
        else -> Send.DROP
    }

    private fun pendingFolder(context: Context) = File(context.filesDir, FOLDER)

    private fun stackOf(throwable: Throwable): String {
        val writer = StringWriter()
        throwable.printStackTrace(PrintWriter(writer))
        return writer.toString()
    }

    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")

    private fun versionCode(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
    }.getOrDefault(0)

    /** What became of one report the phone tried to send. */
    internal enum class Send { ACCEPTED, RETRY, DROP }
}
