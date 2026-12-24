/*
 * Copyright (C) 2026 Melo Project
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.audiobooks

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A book as the catalogue's search lists it. */
data class AudiobookSummary(
    val id: String,
    val title: String,
    val author: String,
    /** As the catalogue writes it, `h:mm:ss`; blank when it gives none. */
    val runtime: String = "",
)

/** One recorded section of a book: a chapter, or a few read together. */
data class AudiobookChapter(val fileName: String, val title: String, val durationSec: Int?)

/** A book with its chapters, in reading order. */
data class Audiobook(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val runtime: String,
    val language: String,
    val chapters: List<AudiobookChapter>,
)

/** A page of search results, and where the next one starts. */
data class AudiobookPage(
    val books: List<AudiobookSummary>,
    val hasMore: Boolean,
    /** The page to ask for next, or null at the end of the list. */
    val nextPage: Int? = null,
)

/**
 * LibriVox's public-domain audiobooks, read by volunteers. The recordings live in the Internet
 * Archive's `librivoxaudio` collection, which is searched (most listened first) and read from
 * directly: no account, no DRM, plain MP3 files.
 *
 * Nothing here talks to the player. [khaled.hassan.tune13.data.sources.LibriVoxSource] turns a
 * chapter into a stream; this file is only the catalogue and its parsing.
 */
object LibriVox {
    private const val TAG = "Tune 13"
    private const val ARCHIVE = "https://archive.org"
    const val PAGE_SIZE = 30

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun coverOf(id: String): String = "$ARCHIVE/services/img/$id"

    /** Books whose title or author holds every word of [query]; with none, the most listened. */
    suspend fun search(query: String, page: Int = 1): AudiobookPage {
        val url = "$ARCHIVE/advancedsearch.php".toHttpUrl().newBuilder()
            .addQueryParameter("q", searchQuery(query))
            .apply { listOf("identifier", "title", "creator", "runtime").forEach { addQueryParameter("fl[]", it) } }
            .addQueryParameter("sort[]", "downloads desc")
            .addQueryParameter("rows", PAGE_SIZE.toString())
            .addQueryParameter("page", page.coerceAtLeast(1).toString())
            .addQueryParameter("output", "json")
            .build()
        val body = get(url) ?: throw java.io.IOException("LibriVox could not be reached.")
        return parseSearch(body, page)
    }

    /** The book [id] with its chapters, or null when the archive has no such recording. */
    suspend fun book(id: String): Audiobook? {
        if (!isItemId(id)) return null
        val body = get("$ARCHIVE/metadata/$id".toHttpUrl()) ?: throw java.io.IOException("LibriVox could not be reached.")
        return parseBook(id, body)
    }

    /** The file behind a chapter, built from its id alone, without asking the network. */
    fun streamUrl(trackId: String): String? {
        val (item, file) = splitTrackId(trackId) ?: return null
        return streamUrlOf(item, file)
    }

    /** The same URL from the two parts, which the parser already holds apart. */
    internal fun streamUrlOf(item: String, file: String): String =
        "$ARCHIVE/download/".toHttpUrl().newBuilder().addPathSegment(item).addPathSegments(file).build().toString()

    /**
     * What the archive is serving for this chapter file.
     *
     * LibriVox keeps the original encode beside a 64 kbps copy, and a book recorded only once may
     * have nothing but the copy. The file name says which, so the row claims what it will really
     * get rather than a flat 128.
     */
    fun kbpsOf(fileName: String): Int = if (fileName.contains("_64kb", ignoreCase = true)) 64 else 128

    /** This source's own id for one chapter, which travels through the queue as a source track key. */
    fun trackIdOf(item: String, fileName: String): String = "$item/$fileName"

    /** The book a chapter id belongs to, and the chapter file, when the id is one of ours. */
    fun chapterOf(trackId: String): Pair<String, String>? = splitTrackId(trackId)

    internal fun splitTrackId(trackId: String): Pair<String, String>? {
        val item = trackId.substringBefore('/', "")
        val file = trackId.substringAfter('/', "")
        if (!isItemId(item) || !isChapterFile(file)) return null
        return item to file
    }

    private val ITEM_ID = Regex("[A-Za-z0-9._-]+")

    internal fun isItemId(id: String) = id.isNotEmpty() && id.length <= 120 && ITEM_ID.matches(id) && id != "." && id != ".."

    private fun isChapterFile(file: String) = file.isNotBlank() && file.endsWith(".mp3", ignoreCase = true) &&
        file.split('/').none { it.isEmpty() || it == "." || it == ".." }

    /** The archive's query language takes field searches; the words are reduced to plain letters and digits. */
    internal fun searchQuery(query: String): String {
        val words = query.lowercase().split(Regex("[^\\p{L}\\p{N}']+")).map { it.trim('\'') }.filter { it.isNotEmpty() }.take(8)
        val base = "collection:librivoxaudio AND mediatype:audio"
        if (words.isEmpty()) return base
        val all = words.joinToString(" AND ")
        return "$base AND (title:($all) OR creator:($all))"
    }

    internal fun parseSearch(body: String, page: Int): AudiobookPage {
        val response = JSONObject(body).optJSONObject("response") ?: return AudiobookPage(emptyList(), false)
        val docs = response.optJSONArray("docs") ?: JSONArray()
        val books = (0 until docs.length()).mapNotNull { i ->
            val doc = docs.optJSONObject(i) ?: return@mapNotNull null
            val id = doc.optString("identifier").takeIf(::isItemId) ?: return@mapNotNull null
            val title = text(doc.opt("title")).ifBlank { return@mapNotNull null }
            AudiobookSummary(id, cleanTitle(title), text(doc.opt("creator")), text(doc.opt("runtime")))
        }
        val found = response.optInt("numFound", 0)
        // The next page comes from the archive's own offset, not from how many rows
        // survived parsing: a document dropped here leaves the service's list where it
        // was, so a page derived from books.size asked for the same page forever.
        val start = response.optInt("start", (page - 1) * PAGE_SIZE)
        val nextStart = start + PAGE_SIZE
        val nextPage = if (nextStart < found) nextStart / PAGE_SIZE + 1 else null
        return AudiobookPage(books, hasMore = nextPage != null, nextPage = nextPage)
    }

    internal fun parseBook(id: String, body: String): Audiobook? {
        val root = JSONObject(body)
        val meta = root.optJSONObject("metadata") ?: return null
        val files = root.optJSONArray("files") ?: return null
        val mp3s = (0 until files.length()).mapNotNull { files.optJSONObject(it) }
            .filter { it.optString("name").endsWith(".mp3", ignoreCase = true) && isChapterFile(it.optString("name")) }
        // The original encode (about 128 kbps) where there is one, the 64 kbps copy otherwise.
        val chosen = FORMAT_PREFERENCE.firstNotNullOfOrNull { format ->
            mp3s.filter { it.optString("format").equals(format, ignoreCase = true) }.takeIf { it.isNotEmpty() }
        } ?: mp3s
        val chapters = chosen
            .sortedWith(compareBy<JSONObject>({ trackNumber(it.optString("track")) ?: Int.MAX_VALUE }, { it.optString("name") }))
            .map { file ->
                val name = file.optString("name")
                AudiobookChapter(
                    fileName = name,
                    title = text(file.opt("title")).ifBlank { name.substringAfterLast('/').removeSuffix(".mp3").removeSuffix("_64kb") },
                    durationSec = parseLength(file.optString("length")),
                )
            }
        if (chapters.isEmpty()) return null
        return Audiobook(
            id = id,
            title = cleanTitle(text(meta.opt("title")).ifBlank { id }),
            author = text(meta.opt("creator")),
            description = plainText(text(meta.opt("description"))),
            runtime = text(meta.opt("runtime")),
            language = text(meta.opt("language")),
            chapters = chapters,
        )
    }

    private val FORMAT_PREFERENCE = listOf("VBR MP3", "128Kbps MP3", "64Kbps MP3")

    /** `"3/37"` or `"3"`. */
    internal fun trackNumber(track: String): Int? = track.substringBefore('/').trim().toIntOrNull()

    /** Seconds from `"1133.07"`, `"18:52"` or `"1:02:03"`. */
    internal fun parseLength(length: String): Int? {
        val value = length.trim().ifEmpty { return null }
        if (':' !in value) return value.toDoubleOrNull()?.takeIf { it > 0 }?.toInt()
        val parts = value.split(':').map { it.trim().toDoubleOrNull() ?: return null }
        if (parts.size > 3) return null
        return parts.fold(0.0) { total, part -> total * 60 + part }.toInt().takeIf { it > 0 }
    }

    /** The catalogue's titles are often suffixed with the project, which the page already says. */
    private fun cleanTitle(title: String): String = title.replace(Regex("\\s*\\((?:LibriVox|Librivox)[^)]*\\)\\s*$"), "").trim()

    /** Fields come as a string, or as a list of them. */
    private fun text(value: Any?): String = when (value) {
        is JSONArray -> (0 until value.length()).map { value.optString(it) }.filter(String::isNotBlank).joinToString(", ")
        null, JSONObject.NULL -> ""
        else -> value.toString()
    }.trim()

    /** Descriptions are HTML; the page shows them as plain paragraphs. */
    internal fun plainText(html: String): String = html
        .replace(Regex("(?i)<br\\s*/?>|</p>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#039;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .lines().joinToString("\n") { it.trim() }
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

    private suspend fun get(url: HttpUrl): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) { Log.w(TAG, "LibriVox HTTP ${response.code}"); null } else response.body?.string()
            }
        }.onFailure { failure ->
            // A cancelled search is not a failed one: the caller is gone and wants the cancellation.
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            Log.w(TAG, "LibriVox request: ${failure.javaClass.simpleName}")
        }.getOrNull()
    }
}
