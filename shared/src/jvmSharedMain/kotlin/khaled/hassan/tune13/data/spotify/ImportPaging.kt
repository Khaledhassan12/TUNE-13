package khaled.hassan.tune13.data.spotify

import khaled.hassan.tune13.data.DebugLog
import khaled.hassan.tune13.data.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The pieces an import from another service needs beyond reading one page: a request that
 * gives up instead of hanging, a retry for the answers that mean "busy, try again", and a
 * loop that walks a playlist's pages without trusting the service to ever say stop.
 *
 * [SpotifyImporter] predates this file and keeps its own inline calls; the Apple Music
 * import is the one that pages through a catalog API, so it is the one that needs them.
 */

/** A service answered with an error status. [retryAfterSec] is its Retry-After, if it sent one. */
class ImportHttpException(val code: Int, val retryAfterSec: Long? = null) : java.io.IOException("HTTP $code")

/** No single request of an import may take longer than this. */
internal const val IMPORT_CALL_TIMEOUT_S = 20L

/** The longest Retry-After waited out. Anything longer is the service refusing, not busy. */
internal const val MAX_RETRY_AFTER_MS = 10_000L

/** Imports stop here: a YouTube Music playlist holds 5,000 songs. */
const val MAX_IMPORT_TRACKS = 5_000

/** A safety net under the row limit: no import reads more pages than this. */
const val MAX_IMPORT_PAGES = 120

/**
 * The songs an import brings in, with a song the playlist lists twice kept once.
 *
 * Title and artist are compared with case and surrounding spaces ignored: the same track
 * arrives spelled slightly differently from a copied page and from a playlist page. The first
 * copy wins, so the playlist's own order is kept.
 */
fun distinctTracks(tracks: List<SpotifyImportTrack>): List<SpotifyImportTrack> {
    val seen = HashSet<String>()
    return tracks.filter { seen.add(it.importKey()) }
}

private fun SpotifyImportTrack.importKey(): String =
    title.trim().lowercase() + "\u0000" + artist.trim().lowercase()

/**
 * The client imports use: the app's, with a deadline on each whole call.
 *
 * A read timeout alone lets a response that trickles in hold a request open indefinitely,
 * which on a phone that has lost its data connection is exactly what happens.
 */
private val importClient by lazy {
    Http.transportClient.newBuilder()
        .callTimeout(IMPORT_CALL_TIMEOUT_S, TimeUnit.SECONDS)
        .build()
}

/** Logs under one tag, so a stuck import can be followed in logcat from start to finish. */
internal object ImportLog {
    fun i(message: String) = DebugLog.i("PlaylistImport", message)
}

/** GETs [request] and returns its body, turning an error status into an [ImportHttpException]. */
internal fun fetchBody(request: Request): String {
    val started = System.nanoTime()
    // Logged without the query string: it carries playlist ids, and the path is what matters.
    val where = "${request.url.host}${request.url.encodedPath}"
    return try {
        importClient.newCall(request).execute().use { response ->
            val ms = (System.nanoTime() - started) / 1_000_000
            if (!response.isSuccessful) {
                ImportLog.i("GET $where -> HTTP ${response.code} in ${ms}ms retry-after=${response.header("Retry-After")}")
                throw ImportHttpException(response.code, response.header("Retry-After")?.trim()?.toLongOrNull())
            }
            response.body?.string().orEmpty().also {
                ImportLog.i("GET $where -> ${response.code} ${it.length}B in ${(System.nanoTime() - started) / 1_000_000}ms")
            }
        }
    } catch (e: java.io.IOException) {
        if (e !is ImportHttpException) {
            ImportLog.i("GET $where -> ${e.javaClass.simpleName}: ${e.message} after ${(System.nanoTime() - started) / 1_000_000}ms")
        }
        throw e
    }
}

/**
 * Runs [block], again after a growing pause when it failed in a way that passes: a 429, a 5xx,
 * or a dropped connection. A Retry-After is honoured up to [MAX_RETRY_AFTER_MS].
 *
 * Anything else — a 404, a 401, a parse failure — fails at once. Waiting does not change those,
 * and a listener watching "Reading the playlist" deserves the real answer sooner.
 */
internal suspend fun <T> withImportRetry(
    attempts: Int = 4,
    baseDelayMs: Long = 700L,
    sleep: suspend (Long) -> Unit = { delay(it) },
    block: suspend () -> T,
): T {
    var wait = baseDelayMs
    var last: Throwable? = null
    repeat(attempts) { attempt ->
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            last = e
            val passing = when (e) {
                is ImportHttpException -> e.code == 429 || e.code >= 500
                is java.io.IOException -> true
                else -> false
            }
            val asked = (e as? ImportHttpException)?.retryAfterSec?.times(1000)
            if (!passing || attempt == attempts - 1 || (asked != null && asked > MAX_RETRY_AFTER_MS)) throw e
            sleep(asked ?: wait)
            wait *= 2
        }
    }
    throw last ?: IllegalStateException("unreachable")
}

/** One page of a playlist's songs, and what the page says about the ones after it. */
data class ImportPage(
    val tracks: List<SpotifyImportTrack>,
    /** The playlist's size, when the page states it. */
    val total: Int?,
    /** The next page's URL or path, null when this is the last one. */
    val next: String?,
    /** Rows the page moved past, which is more than [tracks] when a row held no song. */
    val rows: Int = tracks.size,
)

/** The songs read past a playlist's first page, its size if known, and what cut the read short. */
data class PagedTracks(
    val tracks: List<SpotifyImportTrack>,
    val total: Int?,
    val stoppedBy: Throwable?,
)

/**
 * Reads the pages playlist services answer with.
 *
 * These are pure functions of the response text, so the paging is tested against saved
 * responses instead of a live service that would make the test fail for its own reasons.
 */
object ImportPages {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * A page of Apple's `v1/catalog/{storefront}/playlists/{id}/tracks`:
     * `data[].attributes.{name,artistName}`, `next` as a path, and `meta.total` when Apple
     * sends it (it does not always, so the caller must cope with null).
     */
    fun appleTracks(body: String): ImportPage? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val data = root["data"] as? JsonArray ?: return null
        val tracks = data.mapNotNull { row ->
            val attributes = (row as? JsonObject)?.obj("attributes") ?: return@mapNotNull null
            val title = attributes.str("name")?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            SpotifyImportTrack(title, attributes.str("artistName")?.trim().orEmpty())
        }
        return ImportPage(tracks, root.obj("meta")?.int("total"), root.str("next"), rows = data.size)
    }

    /** The scripts music.apple.com's page loads its web app from (`/assets/index….js`). */
    fun appleAppScripts(html: String): List<String> =
        Regex("""<script[^>]+src="(/assets/index[^"]*\.js)"""").findAll(html).map { it.groupValues[1] }.toList()

    /**
     * The developer token Apple's web player ships inside its own bundle.
     *
     * The bundle holds several JWTs for different Apple services. The web player's is the one
     * issued to `AMPWebPlay`, so that one is preferred and the first is the fallback. Matched
     * as any JWT, since its header can begin `{"typ":…` (`eyJ0eXAi…`) as well as `{"alg":…`.
     * Null when the bundle holds none, which is what a changed build looks like.
     */
    fun appleDeveloperToken(script: String): String? {
        val tokens = Regex("""["'`](eyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})["'`]""")
            .findAll(script).map { it.groupValues[1] }.distinct().toList()
        return tokens.firstOrNull { jwtPayload(it)?.contains("AMPWebPlay") == true } ?: tokens.firstOrNull()
    }

    private fun jwtPayload(token: String): String? = runCatching {
        String(java.util.Base64.getUrlDecoder().decode(token.split('.')[1].trimEnd('=')))
    }.getOrNull()

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
}

/**
 * Walks a playlist's pages from [start] until [fetch] says there is no more, or [limit] songs.
 *
 * [fetch] takes the offset and answers with the page and how many rows it moved past, because
 * a row that produced no song (a removed track, an episode) still moves the service's offset
 * on. A page that fails is where the read stops: what came before it stands, and the caller
 * says how much of the playlist is missing rather than losing the whole import.
 *
 * Every exit is bounded — the end, an offset that stopped advancing, the song limit, the page
 * cap — so a service repeating itself cannot leave an import running forever.
 */
internal suspend fun pageAll(
    start: Int,
    limit: Int = MAX_IMPORT_TRACKS,
    maxPages: Int = MAX_IMPORT_PAGES,
    onPage: (read: Int, total: Int?) -> Unit = { _, _ -> },
    fetch: suspend (offset: Int) -> Pair<ImportPage, Int>,
): PagedTracks {
    val out = ArrayList<SpotifyImportTrack>()
    var offset = start
    var total: Int? = null
    var pages = 0
    while (offset < limit && pages++ < maxPages) {
        val (page, rows) = try {
            withImportRetry { fetch(offset) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            ImportLog.i("paging stopped at $offset: ${e.javaClass.simpleName}: ${e.message}")
            return PagedTracks(out, total, stoppedBy = e)
        }
        total = page.total ?: total
        out += page.tracks
        ImportLog.i("page at $offset: ${page.tracks.size} songs, $rows rows, total=${page.total}, next=${page.next != null}")
        onPage(out.size, total)
        if (rows <= 0) break
        offset += rows
        val atEnd = (page.next == null && page.total != null && offset >= page.total) ||
            (page.next == null && page.total == null)
        if (atEnd) break
    }
    return PagedTracks(out, total, stoppedBy = null)
}
