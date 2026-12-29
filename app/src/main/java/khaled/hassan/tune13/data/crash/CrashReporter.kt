package khaled.hassan.tune13.data.crash

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.util.Locale
import java.util.concurrent.Executors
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

    /** The intake. One endpoint, ours, and nothing else sees the report. */
    private const val ENDPOINT = "https://tune13-crash.khaledhassan12.workers.dev/crash"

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
    @Volatile private var enabled = true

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
     */
    fun install(context: Context, enabled: () -> Boolean) {
        if (installed) return
        installed = true
        this.enabled = enabled()
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(app, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
        io.execute { flush(app) }
    }

    /** Called by the settings switch: turning it off stops both writing and sending. */
    fun setEnabled(value: Boolean) {
        enabled = value
    }

    private fun record(context: Context, throwable: Throwable) {
        if (!enabled) return
        val report = CrashReport(
            stack = stackOf(throwable),
            breadcrumbs = breadcrumbs.snapshot(),
            screen = screen,
            appVersion = appVersion(context),
            versionCode = versionCode(context),
            device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            locale = Locale.getDefault().toLanguageTag(),
            occurredAt = Instant.now().toString(),
        )
        pendingFolder(context).mkdirs()
        val file = File(pendingFolder(context), "${System.currentTimeMillis()}.json")
        file.writeText(report.toJson().toString())
    }

    /** Sends whatever is waiting, oldest first, and deletes what was accepted. */
    fun sendPending(context: Context) {
        val app = context.applicationContext
        io.execute { flush(app) }
    }

    private fun flush(context: Context) {
        if (!enabled) return
        val folder = pendingFolder(context)
        val files = folder.listFiles()?.sortedBy { it.name } ?: return
        for (file in files) {
            val body = runCatching { file.readText() }.getOrNull() ?: continue
            // A stored report is re-validated on the way out: what is on disk is
            // not trusted to be what the server is allowed to see.
            val report = CrashReport.fromJson(body)
            if (report == null) {
                file.delete()
                continue
            }
            val accepted = runCatching { post(report.toJson().toString()) }.getOrDefault(false)
            if (accepted) file.delete()
            else return // no network: keep it, and try again on the next start
        }
    }

    private fun post(json: String): Boolean {
        val request = Request.Builder()
            .url(ENDPOINT)
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { response -> return response.isSuccessful }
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
}
