package khaled.hassan.tune13.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import khaled.hassan.tune13.BuildConfig
import khaled.hassan.tune13.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * TUNE 13 ships as a sideloaded APK off its GitHub Releases rather than through
 * a store, so there's nothing to push an update notice on its own — this asks
 * the repo for its newest release once per launch, and again whenever the
 * user taps Settings' "Check for Updates", and compares what it says against
 * the running build.
 *
 * Where the version comes from is worth knowing before reading the parse: the
 * release is a single rolling one, tagged `release-latest`, so the tag says
 * nothing about which version it holds. The workflow writes the version into
 * a `version.json` asset beside the APK and that is what is read, at its own
 * address and before anything else is asked; a version-shaped tag, then a
 * version in the release's title, are the fallbacks for a release put up by
 * hand without it. The API is only ever asked for the notes and the asset
 * list, never for the answer to "is there something newer".
 *
 * The update itself is also handled here: the release's `.apk` asset is
 * downloaded into the app's cache and handed to the system package installer,
 * so the whole round trip stays inside the app instead of bouncing out to a
 * browser.
 */
object AppUpdateChecker {

    data class ApkAsset(
        val name: String,
        val url: String,
        val sha256: String?,
        val size: Long?,
    )

    fun selectUpdateApk(
        release: JsonObject,
        supportedAbis: List<String>,
        prefix: String,
    ): ApkAsset? {
        val assets = release["assets"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }
        val apks = assets.mapNotNull { asset ->
            val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!name.startsWith(prefix, ignoreCase = true)) return@mapNotNull null
            if (!name.endsWith(".apk", ignoreCase = true)) return@mapNotNull null
            if (asset["state"]?.jsonPrimitive?.contentOrNull != "uploaded") return@mapNotNull null
            ApkAsset(
                name = name,
                url = url,
                sha256 = asset["digest"]?.jsonPrimitive?.contentOrNull?.removePrefix("sha256:"),
                size = asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            )
        }
        return supportedAbis.firstNotNullOfOrNull { abi ->
            apks.firstOrNull { it.name.endsWith("_$abi.apk", ignoreCase = true) }
        } ?: apks.firstOrNull { '_' !in it.name }
    }

    fun isExpectedPackage(actual: String?, expected: String): Boolean = actual == expected

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val apkUrl: String?,
        /** The release's own Markdown body, shown as this update's "what's new". */
        val notes: String?,
        val apkSha256: String? = null,
        val apkSize: Long? = null,
    )

    private const val CACHE_SUBDIR = "updates"
    private const val PARTIAL_SUFFIX = ".part"
    private const val MAX_RETRIES = 5
    private const val RETRY_BASE_DELAY_MS = 1_000L

    /**
     * Owns the download so it isn't tied to the activity's composition: leaving
     * the app (or the window being recreated) no longer cancels it.
     */
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    /** The request currently in flight, so a cancel can interrupt it mid-read. */
    @Volatile
    private var activeCall: Call? = null

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/Khaledhassan12/TUNE-13/releases/latest"

    /**
     * The version, read off the release asset over the same host that serves
     * the APK.
     *
     * The API above used to answer this, and that was the bug. GitHub allows 60
     * unauthenticated API requests an hour per address, and a phone on a
     * carrier shares its address with everyone else on that carrier, so the
     * answer that came back was a refusal and the app told the listener to
     * check their connection. This asset has no such allowance, and the
     * download it precedes is 93 MB from the same host, so asking it first
     * costs nothing that was not already being spent.
     */
    private const val VERSION_URL =
        "https://github.com/Khaledhassan12/TUNE-13/releases/download/release-latest/version.json"

    /** How long a failed read waits before it is tried the one extra time. */
    private const val RETRY_ONCE_DELAY_MS = 800L

    /** Where "Open Releases Page" goes when a release carries no page of its own. */
    private const val RELEASES_PAGE = "https://github.com/Khaledhassan12/TUNE-13/releases"

    /**
     * The version this release carries, written by the release workflow beside
     * the APK. A rolling `release-latest` tag cannot answer "which version is
     * this", so without this file there is nothing to compare against.
     */
    private const val VERSION_ASSET = "version.json"

    /** A version number inside a piece of text, so "v1.12.0" reads as 1.12.0
     *  and "release-latest" reads as nothing at all. */
    private val VERSION_IN_TEXT = Regex("""\d+\.\d+(?:\.\d+)*""")

    private val json = Json { ignoreUnknownKeys = true }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available = _available.asStateFlow()

    /**
     * How the last look ended, for Settings' one-line summary under its row.
     * Separate from [available] because "nothing newer" and "could not ask"
     * are different answers, and the row says which.
     */
    sealed interface Status {
        /** Nothing has been asked in this run. */
        data object Idle : Status
        /** A look is in flight. */
        data object Checking : Status
        /** GitHub named something newer; it is in [available]. */
        data class Newer(val version: String) : Status
        /** GitHub answered, and the running build is the newest. */
        data object UpToDate : Status
        /**
         * No usable answer, and why it had none.
         *
         * The reason travels with it because "GitHub refused the check" and
         * "you are offline" are different news, and one line that blamed the
         * listener's connection for both is what made a rate-limited phone look
         * like a phone with no signal.
         */
        data class Failed(val reason: Failure) : Status
        /**
         * This copy came from a store that updates it itself. Play forbids an
         * app it distributes from updating itself by any other route, so the
         * GitHub path is never offered here.
         */
        data object ManagedByStore : Status
    }

    /** What one look found, for whoever asked for it. */
    enum class Outcome { NEWER, UP_TO_DATE, FAILED }

    /** Why a look came back with nothing, in the terms the screen can say. */
    enum class Failure {
        /** No answer was reached at all: no connection, no route, a timeout. */
        OFFLINE,

        /** GitHub's per-address allowance is spent. Not the listener's fault. */
        RATE_LIMITED,

        /** GitHub answered, and the answer was a refusal. */
        REFUSED,

        /** An answer arrived that could not be read as a version. */
        UNREADABLE,
    }

    /**
     * One look, before it becomes the state the screens read.
     *
     * Separating the two is what lets the whole chain — the asset, the API, a
     * refusal from either — be checked against recorded answers, and lets
     * [recordLook] be checked on its own for the one thing that matters most:
     * that a look which failed never reports itself as "you are up to date".
     */
    internal sealed interface Look {
        data class Newer(
            val version: String,
            val releaseUrl: String,
            val notes: String?,
            val apkUrl: String?,
            val apkSha256: String?,
            val apkSize: Long?,
        ) : Look

        data object UpToDate : Look

        data class Failed(val reason: Failure) : Look
    }

    /** A read that did not answer, carrying the reason the screen can repeat. */
    internal class CheckFailure(val reason: Failure, message: String? = null) : Exception(message)

    /**
     * The one line a failed look shows, in the app's language: the row under
     * the setting and the dialog behind it say the same thing.
     */
    @StringRes
    fun failureText(reason: Failure): Int = when (reason) {
        Failure.OFFLINE -> R.string.update_check_failed_body
        Failure.RATE_LIMITED -> R.string.update_check_refused_rate_limited
        Failure.REFUSED -> R.string.update_check_refused_server
        Failure.UNREADABLE -> R.string.update_check_unreadable
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status = _status.asStateFlow()

    /** Where this update's APK download currently stands, for the dialog's progress row. */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val fraction: Float) : DownloadState
        data class Ready(val file: File) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download = _download.asStateFlow()

    /** Set from the UI thread when the user cancels; polled between network reads. */
    @Volatile
    private var downloadCancelled = false

    /**
     * One look for a newer release, and what it found.
     *
     * Called once at cold start and again whenever Settings' row is tapped; the
     * caller decides what to show, so the launch check stays quiet about a
     * failed look while the row can say it plainly.
     *
     * A look that finds nothing newer clears [available]: a version installed
     * by hand must stop being offered by the app that now runs it.
     */
    suspend fun check(context: Context): Outcome = withContext(Dispatchers.IO) {
        // A Play-installed copy is Play's to update. Offering it a GitHub APK
        // would be the Device and Network Abuse policy's self-update case, so
        // the look is not made at all and the row says where updates come from.
        if (InstallSource.fromPlay(context)) {
            _available.value = null
            _status.value = Status.ManagedByStore
            return@withContext Outcome.UP_TO_DATE
        }
        _status.value = Status.Checking
        recordLook(look())
    }

    /**
     * One look, with both of its reads handed in.
     *
     * The order is the fix. The version is read off the release asset first,
     * over the same host that serves the APK; the API is asked afterwards and
     * only for what it alone carries — the release's notes and its asset list.
     * So a refused API call is no longer a failed check: it is an update offer
     * with no notes on it.
     *
     * Every input is a parameter, so the whole chain can be checked against
     * recorded answers instead of GitHub. [check] is the only caller that
     * passes the network.
     */
    internal suspend fun look(
        fetchVersion: suspend () -> String = { readText(VERSION_URL) },
        fetchRelease: suspend () -> JsonObject = { latestRelease() },
        currentVersion: String = BuildConfig.VERSION_NAME,
        prefix: String = BuildConfig.UPDATE_APK_PREFIX,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
    ): Look {
        // The TV build compiles this file too, and the phone's version file is
        // not its news: it names a version the TV cannot install. The TV keeps
        // the tag-and-title answer it always had.
        val readsVersionAsset = !prefix.startsWith("Tune13TV")
        var versionFailure: Failure? = null
        val assetVersion = if (readsVersionAsset) {
            try {
                versionInBody(fetchVersion())
            } catch (failure: CheckFailure) {
                versionFailure = failure.reason
                null
            }
        } else {
            null
        }

        if (assetVersion != null) {
            // The common answer, and the one that has to cost the fewest
            // requests: nothing newer, so the API is never asked at all.
            if (!isNewer(assetVersion, currentVersion)) return Look.UpToDate
            val release = try {
                fetchRelease()
            } catch (failure: CheckFailure) {
                null
            }
            return offer(assetVersion, release, prefix, supportedAbis, readsVersionAsset)
        }

        // No version file: either this is the TV build, or the asset itself
        // could not be read. The API is the only other place a version lives,
        // and its own refusal is what the row should name.
        var releaseFailure: Failure? = null
        val release = try {
            fetchRelease()
        } catch (failure: CheckFailure) {
            releaseFailure = failure.reason
            null
        }
        val version = release?.let { versionOf(it) }
            ?: return Look.Failed(releaseFailure ?: versionFailure ?: Failure.UNREADABLE)
        if (!isNewer(version, currentVersion)) return Look.UpToDate
        return offer(version, release, prefix, supportedAbis, readsVersionAsset)
    }

    /**
     * The offer itself: the version that is newer, plus whatever the API could
     * add to it.
     *
     * A release the API could not describe still gets an offer, with the APK's
     * own published address and no notes, because the version is what makes it
     * an update at all — the notes are a nicety the check must not depend on.
     */
    private fun offer(
        version: String,
        release: JsonObject?,
        prefix: String,
        supportedAbis: List<String>,
        assetAnswer: Boolean,
    ): Look {
        val apk = release?.let { selectUpdateApk(it, supportedAbis, prefix) }
        return Look.Newer(
            version = version,
            releaseUrl = release?.get("html_url")?.jsonPrimitive?.contentOrNull ?: RELEASES_PAGE,
            notes = release?.get("body")?.jsonPrimitive?.contentOrNull,
            apkUrl = apk?.url ?: releaseApkUrl(prefix).takeIf { assetAnswer },
            apkSha256 = apk?.sha256,
            apkSize = apk?.size,
        )
    }

    /**
     * What a look becomes for the screens.
     *
     * A failed look leaves [available] exactly as it was: the last version this
     * app did find is still the newest one it knows about, and a refusal from
     * GitHub is no reason to forget it. Only a real answer from the release
     * itself can take an offer away.
     */
    internal fun recordLook(look: Look): Outcome = when (look) {
        is Look.Newer -> {
            _available.value = UpdateInfo(
                version = look.version,
                releaseUrl = look.releaseUrl,
                apkUrl = look.apkUrl,
                notes = look.notes,
                apkSha256 = look.apkSha256,
                apkSize = look.apkSize,
            )
            _status.value = Status.Newer(look.version)
            Outcome.NEWER
        }
        Look.UpToDate -> {
            _available.value = null
            _status.value = Status.UpToDate
            Outcome.UP_TO_DATE
        }
        is Look.Failed -> {
            _status.value = Status.Failed(look.reason)
            Outcome.FAILED
        }
    }

    /**
     * One read of [url], with the failure classified instead of swallowed, and
     * retried once before it is given up on.
     *
     * A single dropped request on a phone is ordinary. The old code turned the
     * first one into "make sure you're online" without ever asking again.
     */
    private suspend fun readText(url: String, accept: String? = null): String {
        var last: CheckFailure? = null
        repeat(2) { attempt ->
            try {
                return readOnce(url, accept)
            } catch (failure: CheckFailure) {
                last = failure
                if (attempt == 0) delay(RETRY_ONCE_DELAY_MS)
            }
        }
        throw last ?: CheckFailure(Failure.UNREADABLE, "no answer")
    }

    private fun readOnce(url: String, accept: String?): String {
        val request = Request.Builder().url(url)
            .apply { if (accept != null) header("Accept", accept) }
            .build()
        try {
            Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw CheckFailure(
                        if (response.code == 403 || response.code == 429) {
                            Failure.RATE_LIMITED
                        } else {
                            Failure.REFUSED
                        },
                        "GitHub answered ${response.code}",
                    )
                }
                return response.body?.string() ?: throw CheckFailure(Failure.UNREADABLE, "empty answer")
            }
        } catch (failure: CheckFailure) {
            throw failure
        } catch (failure: IOException) {
            throw CheckFailure(Failure.OFFLINE, failure.message)
        }
    }

    /**
     * GitHub's newest published release.
     *
     * Throws [CheckFailure] when there is no answer worth reading. It is the
     * notes and the asset list, not the check itself: the version has already
     * been read from the release asset before this is ever called.
     */
    private suspend fun latestRelease(): JsonObject {
        val body = readText(LATEST_RELEASE_URL, "application/vnd.github+json")
        return json.parseToJsonElement(body) as? JsonObject
            ?: throw CheckFailure(Failure.UNREADABLE, "Unreadable answer from GitHub")
    }

    /**
     * The APK's own address, without asking the API where it is: the release
     * workflow uploads it under one fixed name beside version.json, and the
     * download host is the same one that just answered.
     */
    private fun releaseApkUrl(prefix: String): String =
        "https://github.com/Khaledhassan12/TUNE-13/releases/download/release-latest/${prefix}release.apk"

    /**
     * The version a release carries, in the order it can be trusted: the
     * version.json beside the APK, then a tag that is a version, then a version
     * in the release's own title. Null when the release says nothing usable.
     *
     * [fetch] is the network read of the asset, passed in so the whole chain
     * can be checked against recorded answers instead of GitHub.
     */
    internal fun versionOf(
        release: JsonObject,
        fetch: (String) -> String? = ::fetchText,
    ): String? = versionInAsset(release, fetch)
        ?: versionFromText(release["tag_name"]?.jsonPrimitive?.contentOrNull)
        ?: versionFromText(release["name"]?.jsonPrimitive?.contentOrNull)

    private fun versionInAsset(release: JsonObject, fetch: (String) -> String?): String? {
        // The TV build compiles this same file, but it is not the app the
        // release is about: the release carries no TV APK and no TV version,
        // so it keeps the tag-and-title answer it had rather than reading the
        // phone's number and offering an update it could not install. The two
        // builds already tell themselves apart this way — see apkAssetUrl.
        if (BuildConfig.UPDATE_APK_PREFIX.startsWith("Tune13TV")) return null
        val url = release["assets"]?.jsonArray.orEmpty()
            .mapNotNull { it as? JsonObject }
            .firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull == VERSION_ASSET }
            ?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
            ?: return null
        val body = fetch(url) ?: return null
        return versionInBody(body)
    }

    /** The `versionName` inside a version.json body, or null when it names none. */
    private fun versionInBody(body: String?): String? {
        val record = body
            ?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            ?: return null
        return record["versionName"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** The version number inside [text], or null when it holds none. */
    internal fun versionFromText(text: String?): String? =
        text?.let { VERSION_IN_TEXT.find(it)?.value }

    private fun fetchText(url: String): String? = runCatching {
        val request = Request.Builder().url(url).build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()
        }
    }.getOrNull()

    /**
     * Wipes any APK left over from a previous run. Called once at cold start
     * so a downloaded update is only ever "Install Now" for the session that
     * downloaded it — the next launch starts clean rather than trying to work
     * out whether a leftover file is still good.
     */
    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        // The download now outlives the activity, so this can run in a process
        // that is still downloading, or already holds a finished APK that the
        // dialog offers as "Install Now": leave both alone.
        if (downloadJob?.isActive == true || _download.value is DownloadState.Ready) return@withContext
        // A half-finished `.part` file is kept on purpose: it is what lets an
        // interrupted download pick up where it stopped instead of starting over
        // (a leftover for an older version is removed by the next [downloadApk]).
        File(context.cacheDir, CACHE_SUBDIR).listFiles()?.forEach {
            if (!it.name.endsWith(PARTIAL_SUFFIX)) it.delete()
        }
    }

    /**
     * One release carries the phone app and the TV app, each as a universal
     * APK plus per-ABI splits:
     *
     *     TUNE-13-v1.8.apk   TUNE-13-v1.8_arm64-v8a.apk     ...
     *     Tune13TV-v1.8.apk TUNE-13-TV-v1.8_arm64-v8a.apk   ...
     *
     * so this app's APKs are the ones named with its own
     * [BuildConfig.UPDATE_APK_PREFIX] — "TUNE-13-" never matches a TV file,
     * since the prefix ends at the hyphen. The split for the device's first
     * supported ABI is preferred; if none exists, the universal build (no
     * `_ABI` suffix) is used. A release with neither leaves
     * [UpdateInfo.apkUrl] null and the UI falls back to opening the releases
     * page.
     */
    private fun apkAssetUrl(release: JsonObject): String? =
        selectUpdateApk(release, Build.SUPPORTED_ABIS.toList(), BuildConfig.UPDATE_APK_PREFIX)?.url

    /**
     * Starts the download on the checker's own scope, so it keeps going when
     * the activity is closed or recreated. Does nothing if one is already
     * running.
     */
    fun startDownload(context: Context) {
        if (downloadJob?.isActive == true) return
        val appContext = context.applicationContext
        // A cancelled download is no longer "active" but may still be winding
        // down; let it finish first, or it would see downloadCancelled reset by
        // this one and keep writing into the same `.part` file.
        val previous = downloadJob
        downloadJob = downloadScope.launch {
            previous?.join()
            downloadApk(appContext)
        }
    }

    /**
     * Streams the current update's APK into the app cache, reporting progress
     * through [download]. The bytes land in a `.part` file that is kept if the
     * transfer breaks (dropped connection, app killed): the next attempt asks
     * the server for the rest with an HTTP Range request. Network errors and
     * transient server answers are retried a few times with a growing delay.
     * A finished file survives a cancelled dialog: until the state is reset,
     * "Install Now" comes straight back without a second download.
     */
    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {
        val info = _available.value ?: return@withContext
        val url = info.apkUrl ?: return@withContext
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)

        val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
        val target = File(dir, "tune13-${info.version}.apk")
        val partial = File(dir, target.name + PARTIAL_SUFFIX)
        dir.listFiles()?.forEach { if (it != partial) it.delete() }

        var attempt = 0
        while (true) {
            try {
                if (!transfer(url, partial)) {
                    _download.value = DownloadState.Idle
                    return@withContext
                }
                val failure = verifyDownload(info.apkSize, info.apkSha256, partial)
                if (failure != null) {
                    partial.delete()
                    _download.value = DownloadState.Failed(failure)
                    return@withContext
                }
                if (!partial.renameTo(target)) throw IOException("Couldn't save the downloaded update")
                _download.value = DownloadState.Ready(target)
                return@withContext
            } catch (e: CancellationException) {
                _download.value = DownloadState.Idle
                throw e
            } catch (e: IOException) {
                if (downloadCancelled) {
                    _download.value = DownloadState.Idle
                    return@withContext
                }
                if (++attempt > MAX_RETRIES) {
                    _download.value = DownloadState.Failed(failureMessage(context, e))
                    return@withContext
                }
                delay(RETRY_BASE_DELAY_MS shl (attempt - 1))
            } catch (e: Exception) {
                _download.value = if (downloadCancelled) {
                    DownloadState.Idle
                } else {
                    DownloadState.Failed(failureMessage(context, e))
                }
                return@withContext
            }
        }
    }

    private fun isTransient(code: Int) = code == 408 || code == 425 || code == 429 || code >= 500

    internal fun transfer(url: String, partial: File): Boolean {
        val have = partial.length()
        val request = Request.Builder().url(url)
            .header("Accept-Encoding", "identity")
            .apply { if (have > 0) header("Range", "bytes=$have-") }
            .build()
        val call = Http.client.newCall(request)
        activeCall = call
        try {
            if (downloadCancelled) return false
            call.execute().use { response ->
                if (response.code == 416) {
                    val size = response.header("Content-Range")?.substringAfter("/")?.toLongOrNull()
                    if (size == have) return true
                    partial.delete()
                    throw IOException("Download restarted")
                }
                if (isTransient(response.code)) throw IOException("Download failed: HTTP ${response.code}")
                check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                val body = response.body ?: throw IOException("Empty download body")
                val resumed = response.code == 206 && have > 0
                if (resumed) {
                    val start = response.header("Content-Range")
                        ?.removePrefix("bytes ")?.substringBefore("-")?.toLongOrNull()
                    if (start != have) {
                        partial.delete()
                        throw IOException("Server resumed from the wrong place")
                    }
                }
                val offset = if (resumed) have else 0L
                val remaining = body.contentLength().takeIf { it > 0 }
                val total = remaining?.let { it + offset }
                var written = offset
                body.byteStream().use { input ->
                    java.io.FileOutputStream(partial, resumed).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (downloadCancelled) return false
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            written += read
                            total?.let {
                                _download.value = DownloadState.Downloading((written.toFloat() / it).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                if (total != null && written != total) throw IOException("Connection closed early")
            }
        } finally {
            activeCall = null
        }
        return true
    }

    /**
     * Why a download stopped, in words someone can act on rather than the
     * exception's own name: a dropped connection, a server that would not hand
     * the file over, and a phone with no room left are three different fixes.
     */
    private fun failureMessage(context: Context, error: Throwable): String = when {
        error is IOException && error.message.orEmpty().contains("ENOSPC", ignoreCase = true) ->
            context.getString(R.string.update_download_failed_storage)
        error is IOException -> context.getString(R.string.update_download_failed_network)
        else -> context.getString(R.string.update_download_failed_server)
    }

    /** Stops an in-flight download; the next read loop sees this and bails. */
    fun cancelDownload() {
        downloadCancelled = true
        activeCall?.cancel()
        downloadJob?.cancel()
    }

    /**
     * Checks a finished download against the size and SHA-256 GitHub published
     * for the asset. Returns what is wrong with it, or null if it is fine (or
     * the release published nothing to check against).
     */
    internal fun verifyDownload(expectedSize: Long?, expectedSha256: String?, file: File): String? {
        if (expectedSize != null && file.length() != expectedSize) {
            return "Downloaded APK size does not match the release"
        }
        if (expectedSha256 != null) {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            if (!expectedSha256.equals(actual, ignoreCase = true)) return "Downloaded APK failed its SHA-256 check"
        }
        return null
    }

    /** Back to square one after a failure, so the dialog offers Download again. */
    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    /**
     * Hands a downloaded APK to the system installer.
     *
     * Sideloaded apps need the user's blessing per app ("install unknown apps");
     * without it the installer intent silently does nothing on most ROMs, so
     * the user is sent to that one switch first and taps Install again after.
     * Some TV builds have no such settings screen; there the installer is
     * launched anyway and shows its own "not allowed" prompt with a way in.
     */
    fun installApk(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            if (opened) return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK,
                ),
        )
    }

    /** A version split into its numeric dotted parts and whether it carries a "-suffix" (e.g. "-beta2"). */
    private data class ParsedVersion(val parts: List<Int>, val isPreRelease: Boolean)

    private fun parseVersion(raw: String): ParsedVersion {
        val dash = raw.indexOf('-')
        val base = if (dash >= 0) raw.substring(0, dash) else raw
        return ParsedVersion(base.split(".").map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    /**
     * Numeric, dot-separated comparison — "1.10" outranks "1.9" — with one
     * extra rule: a "-betaN" build (see the debug build type's
     * `versionNameSuffix` in app/build.gradle.kts) is treated as older than a
     * plain release of the same numbers, since the beta by definition predates
     * the tag it was testing toward. Without this, a beta and the release it
     * matches compare equal and testers never get nudged onto the real build.
     */
    internal fun isNewer(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.isPreRelease && !l.isPreRelease
    }
}
