package khaled.hassan.tune13.data.spotify

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/** A public Apple Music playlist as its own web page describes it. */
data class AppleMusicPlaylist(
    val title: String,
    val artworkUrl: String?,
    val tracks: List<SpotifyImportTrack>,
    /** How many songs the page says the playlist has; more than [tracks] when it held only some. */
    val declaredCount: Int?,
)

/**
 * The songs read from a playlist service, its name, and what cut the read short.
 *
 * [declared] is the playlist's size when the service states it, so the dialog can say how many
 * songs are missing instead of quietly importing a short playlist. [stoppedBy] is the failure
 * that ended paging, if one did; the songs before it are kept.
 */
data class ImportedPlaylist(
    val title: String,
    val tracks: List<SpotifyImportTrack>,
    val declared: Int? = null,
    val stoppedBy: Throwable? = null,
    /** How many songs arrived when a page limit, not the playlist, ended the read. */
    val cappedAt: Int? = null,
)

/**
 * Imports a public Apple Music playlist the way [SpotifyImporter] imports a Spotify one: the
 * playlist's own web page is read for each song's title and artist, and the songs are then
 * matched on YouTube Music by [SpotifyImporter.resolveToSongs].
 *
 * music.apple.com renders a playlist page with its data embedded as JSON
 * (`<script id="serialized-server-data">`): a header with the name, artwork and song count, and
 * a `trackLockup` section with one item per song (`title`, `artistName`, and the artist links
 * as a fallback). The page's schema.org `MusicPlaylist` block is read when that shape changes,
 * which is the failure this kind of scraping actually has.
 *
 * Works for editorial playlists (`pl.…`) and for personal ones (`pl.u-…`), which have to be
 * shared publicly from the Music app first. No Apple account is needed, and nothing here costs
 * anything: the page and the catalog API below are the ones music.apple.com itself calls.
 *
 * The page carries only the first songs of a long playlist. The rest come from Apple's catalog
 * API (`amp-api.music.apple.com/v1/catalog/{storefront}/playlists/{id}/tracks`, paged by
 * `next`), with the developer token the Apple Music web app ships inside its own script — the
 * same request the site makes as a listener scrolls. Each page is retried on a 429 or a 5xx.
 * When the token cannot be read, the page's songs stand and the import says what is missing.
 */
object AppleMusicImporter {

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private const val WEB = "https://music.apple.com"
    private const val API = "https://amp-api.music.apple.com"

    /** Songs Apple prints on a playlist's page, and the most its catalog API answers at once. */
    internal const val PAGE_LIMIT = 300

    /** Songs the catalog API answers per page. Its maximum, so a long playlist is few calls. */
    private const val API_PAGE = PAGE_LIMIT

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** A playlist id: `pl.` and a hex id, or `pl.u-` and a shared-library id. */
    private val PLAYLIST_ID = Regex("""^pl\.(u-)?[A-Za-z0-9]{6,64}$""")
    private val EMBEDDED_URL = Regex("""https?://\S*music\.apple\.com/\S+""", RegexOption.IGNORE_CASE)
    private val SERVER_DATA = Regex(
        """<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val LD_JSON = Regex(
        """<script[^>]*type="application/ld\+json"[^>]*>(.*?)</script>""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /**
     * The canonical playlist URL in [input] — a link pasted alone or inside the share text
     * ("Listen to … on Apple Music: https://music.apple.com/…") — or null when it holds none.
     */
    fun extractPlaylistUrl(input: String): String? {
        val candidate = EMBEDDED_URL.find(input.trim())?.value?.trimEnd('.', ',', ')', '"') ?: return null
        val uri = runCatching { java.net.URI(candidate) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        if (host != "music.apple.com" && !host.endsWith(".music.apple.com")) return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val idx = segments.indexOf("playlist")
        if (idx == -1) return null
        val id = segments.drop(idx + 1).lastOrNull { PLAYLIST_ID.matches(it) } ?: return null
        val storefront = segments.firstOrNull()?.takeIf { it.length == 2 && it.all(Char::isLetter) } ?: "us"
        val slug = segments.getOrNull(idx + 1)?.takeIf { it != id } ?: "playlist"
        return "$WEB/$storefront/playlist/$slug/$id"
    }

    fun isAppleMusicLink(input: String): Boolean = extractPlaylistUrl(input) != null

    /** The playlist's first page only: what the dialog needs before paging the rest. */
    suspend fun fetchPlaylist(url: String): AppleMusicPlaylist = fetchPage(url).first

    /**
     * Every song of the playlist at [url]: the page's, then the rest from the catalog API.
     *
     * The page prints at most [PAGE_LIMIT] songs and no longer links to the ones after them,
     * so a page shorter than that is the whole playlist and a page that reaches it is only
     * the start. The rest comes from the catalog API's `tracks` relationship — the request
     * Apple's own web player makes — paged from where the page stopped until `next` runs out.
     *
     * When the web app's token cannot be read the page's songs stand and [ImportedPlaylist.cappedAt]
     * says how many arrived, so the dialog can name the reason instead of claiming the lot.
     */
    suspend fun fetchAll(
        url: String,
        onProgress: (read: Int, total: Int?) -> Unit = { _, _ -> },
    ): ImportedPlaylist = withContext(Dispatchers.IO) {
        val (page, html) = fetchPage(url)
        onProgress(page.tracks.size, null)
        ImportLog.i("apple: page holds ${page.tracks.size} songs (trackCount=${page.declaredCount})")
        if (pageHoldsWholePlaylist(page.tracks.size)) {
            return@withContext ImportedPlaylist(page.title, page.tracks, page.tracks.size)
        }
        val segments = java.net.URI(url).path.split('/').filter { it.isNotEmpty() }
        val storefront = segments.first()
        val id = segments.last()
        // Where the page stopped, in Apple's own numbering: a row that produced no song still
        // moved Apple's offset on, so paging starts at the page's size, never inside it.
        val start = maxOf(page.tracks.size, PAGE_LIMIT)
        val rest = runCatching { developerToken(html) }.fold(
            onSuccess = { token ->
                pageAll(start, onPage = { read, total -> onProgress(start + read, total) }) { offset ->
                    catalogPage(storefront, id, token, offset)
                }
            },
            onFailure = {
                ImportLog.i("apple: no developer token: ${it.message}")
                PagedTracks(emptyList(), null, stoppedBy = it)
            },
        )
        ImportLog.i(
            "apple: read past the page via the catalog API: ${rest.tracks.size} songs, " +
                "total=${rest.total}, stopped=${rest.stoppedBy?.message}",
        )
        val read = page.tracks.size + rest.tracks.size
        ImportedPlaylist(
            title = page.title,
            tracks = page.tracks + rest.tracks,
            // A read that ran to the end is the playlist, so its size is the count itself.
            declared = if (rest.stoppedBy == null) read else rest.total,
            stoppedBy = rest.stoppedBy,
            cappedAt = if (rest.stoppedBy != null) read else null,
        )
    }

    /** Whether a page of [size] songs is the playlist, or only the first part of one. */
    internal fun pageHoldsWholePlaylist(size: Int): Boolean = size < PAGE_LIMIT

    private suspend fun fetchPage(url: String): Pair<AppleMusicPlaylist, String> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        val html = try {
            withImportRetry { fetchBody(request) }
        } catch (e: ImportHttpException) {
            if (e.code == 404) error("Apple Music couldn't find that playlist. Check that it is shared publicly.")
            error("Failed to load the Apple Music playlist (HTTP ${e.code})")
        }
        val page = parsePage(html) ?: error("Could not read that Apple Music playlist. Make sure it is shared publicly.")
        page to html
    }

    /** The web app's developer token, read from the script the playlist page loads. Cached per process. */
    private suspend fun developerToken(html: String): String {
        cachedToken?.let { return it }
        val scripts = ImportPages.appleAppScripts(html).ifEmpty {
            // The page in hand may have been trimmed; the store front page always loads the app.
            ImportPages.appleAppScripts(withImportRetry { fetchBody(pageRequest("$WEB/us/browse")) })
        }
        for (path in scripts) {
            val script = withImportRetry { fetchBody(pageRequest("$WEB$path")) }
            ImportPages.appleDeveloperToken(script)?.let {
                cachedToken = it
                return it
            }
        }
        error("Apple Music's web app has no token to read past the playlist's first page")
    }

    private fun catalogPage(storefront: String, id: String, token: String, offset: Int): Pair<ImportPage, Int> {
        val body = try {
            fetchBody(
                Request.Builder()
                    .url("$API/v1/catalog/$storefront/playlists/$id/tracks?offset=$offset&limit=$API_PAGE")
                    .header("User-Agent", USER_AGENT)
                    .header("Authorization", "Bearer $token")
                    .header("Origin", WEB)
                    .header("Accept", "application/json")
                    .build(),
            )
        } catch (e: ImportHttpException) {
            // A stale token: drop it, so the next import reads a fresh one instead of failing.
            if (e.code == 401 || e.code == 403) cachedToken = null
            throw e
        }
        val page = ImportPages.appleTracks(body) ?: error("unreadable Apple Music page")
        // Every row moves Apple's offset on, even one that produced no song.
        return page to page.rows
    }

    private fun pageRequest(url: String) = Request.Builder()
        .url(url)
        .header("User-Agent", USER_AGENT)
        .header("Accept-Language", "en-US,en;q=0.9")
        .build()

    @Volatile
    private var cachedToken: String? = null

    /** Reads a playlist page's embedded data; null when the page holds no songs. */
    fun parsePage(html: String): AppleMusicPlaylist? =
        SERVER_DATA.find(html)?.groupValues?.get(1)?.let { parseServerData(it) }
            ?: LD_JSON.findAll(html).firstNotNullOfOrNull { parseLdJson(it.groupValues[1]) }

    private fun parseServerData(raw: String): AppleMusicPlaylist? {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return null
        val sections = findArrays(root, "sections").flatten().mapNotNull { it as? JsonObject }
        if (sections.isEmpty()) return null
        val header = sections
            .firstOrNull { it.str("itemKind")?.contains("HeaderLockup", ignoreCase = true) == true }
            ?.items()
            ?.firstOrNull()
        val tracks = sections
            .filter { it.str("itemKind") == "trackLockup" }
            .flatMap { it.items() }
            .mapNotNull { item ->
                val title = item.str("title")?.trim().orEmpty()
                if (title.isEmpty()) return@mapNotNull null
                val artist = item.str("artistName")
                    ?: (item["subtitleLinks"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonObject)?.str("title") }
                        ?.joinToString(", ")
                // The row carries the runtime and the album the song is on; the matcher uses
                // both to tell the album cut from the live take, the remix and the loop.
                SpotifyImportTrack(
                    title = title,
                    artist = artist?.trim().orEmpty(),
                    durationMs = item["duration"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    album = (item["tertiaryLinks"] as? JsonArray)
                        ?.firstOrNull()
                        ?.let { (it as? JsonObject)?.str("title")?.trim() }
                        ?.takeIf { it.isNotEmpty() },
                )
            }
        if (tracks.isEmpty()) return null
        return AppleMusicPlaylist(
            title = header?.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: "Imported Apple Music Playlist",
            artworkUrl = (header?.get("artwork") as? JsonObject)?.let(::artworkUrl),
            tracks = tracks,
            declaredCount = header?.get("trackCount")?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
        )
    }

    private fun parseLdJson(raw: String): AppleMusicPlaylist? {
        val obj = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return null
        if (obj.str("@type") != "MusicPlaylist") return null
        val tracks = (obj["track"] as? JsonArray).orEmpty().mapNotNull { element ->
            val track = element as? JsonObject ?: return@mapNotNull null
            val title = track.str("name")?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            val artist = when (val by = track["byArtist"]) {
                is JsonArray -> by.mapNotNull { (it as? JsonObject)?.str("name") }.joinToString(", ")
                is JsonObject -> by.str("name").orEmpty()
                else -> ""
            }
            SpotifyImportTrack(title = title, artist = artist)
        }
        if (tracks.isEmpty()) return null
        return AppleMusicPlaylist(
            title = obj.str("name") ?: "Imported Apple Music Playlist",
            artworkUrl = obj.str("image"),
            tracks = tracks,
            declaredCount = obj["numTracks"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
        )
    }

    /** The artwork template (`…/{w}x{h}bb.{f}`) filled in at the size a playlist cover wants. */
    private fun artworkUrl(artwork: JsonObject): String? {
        val dict = artwork["dictionary"] as? JsonObject ?: artwork
        return dict.str("url")?.replace("{w}", "600")?.replace("{h}", "600")?.replace("{f}", "jpg")
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.items(): List<JsonObject> =
        (this["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private fun findArrays(element: JsonElement, key: String): List<JsonArray> = when (element) {
        is JsonObject -> element.entries.flatMap { (k, v) ->
            if (k == key && v is JsonArray) listOf(v) else findArrays(v, key)
        }
        is JsonArray -> element.flatMap { findArrays(it, key) }
        else -> emptyList()
    }
}
