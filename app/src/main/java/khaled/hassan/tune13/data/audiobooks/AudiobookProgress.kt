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

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Where the listener is in a book: the chapter file and the position in it. */
data class AudiobookBookmark(
    val book: AudiobookSummary,
    val fileName: String,
    val positionMs: Long,
    val updatedAt: Long,
    /**
     * The book's chapters as they were when the bookmark was last written, so
     * the history can say which chapter and how far in on a cold start, before
     * anything has been fetched. Empty for a bookmark written by a build that
     * did not keep them, until the book is opened once.
     */
    val chapters: List<AudiobookChapterMark> = emptyList(),
)

/**
 * The place reached in each book, kept on the phone. A book is remembered once it is opened, and
 * the page moves its bookmark as the chapters play, so the book resumes where it was left even
 * after another queue played in between.
 */
object AudiobookProgress {
    private const val PREFS = "tune13_audiobooks"
    private const val KEY = "bookmarks"
    private const val MAX_BOOKS = 30

    private val mutableBookmarks = MutableStateFlow<List<AudiobookBookmark>>(emptyList())
    private var loaded = false

    /** Most recently listened first. */
    fun bookmarks(context: Context): StateFlow<List<AudiobookBookmark>> {
        load(context)
        return mutableBookmarks.asStateFlow()
    }

    fun of(context: Context, bookId: String): AudiobookBookmark? {
        load(context)
        return mutableBookmarks.value.firstOrNull { it.book.id == bookId }
    }

    /** Remembers [book] as being listened to, starting at [fileName]. */
    fun start(
        context: Context,
        book: AudiobookSummary,
        chapters: List<AudiobookChapterMark>,
        fileName: String,
        positionMs: Long = 0,
    ) {
        load(context)
        save(context, AudiobookBookmark(book, fileName, positionMs, System.currentTimeMillis(), chapters))
    }

    /**
     * Gives a bookmark written before chapters were kept the ones the page now
     * holds, so its row gains its numbers without the book having to be played
     * again. The bookmark stays where it is in the list: this is a repair, not
     * a fresh listen.
     */
    fun adopt(context: Context, bookId: String, chapters: List<AudiobookChapterMark>) {
        load(context)
        val known = mutableBookmarks.value.firstOrNull { it.book.id == bookId } ?: return
        if (known.chapters.isNotEmpty() || chapters.isEmpty()) return
        mutableBookmarks.value = mutableBookmarks.value.map {
            if (it.book.id == bookId) it.copy(chapters = chapters) else it
        }
        write(context)
    }

    /**
     * Moves the bookmark of a remembered book from what the player reports; anything else the
     * player says is ignored. This is the writer the page reads, so Continue and the chapter
     * marker follow playback rather than the last tap.
     */
    fun record(context: Context, queueId: String, positionMs: Long) {
        // The queue carries a source track key (`src:<config>::<item>/<file>`), so the chapter id
        // is the part after the key; a bare id is accepted too, for callers that already hold one.
        val chapterId = khaled.hassan.tune13.data.sources.SourceRegistry.parseTrackKey(queueId)?.second ?: queueId
        val (bookId, file) = LibriVox.chapterOf(chapterId) ?: return
        load(context)
        val known = mutableBookmarks.value.firstOrNull { it.book.id == bookId } ?: return
        // Written from a ticker that runs about once a second: four seconds of movement is
        // enough to keep the page honest without rewriting the file on every tick.
        if (known.fileName == file && kotlin.math.abs(known.positionMs - positionMs) < 4_000) return
        save(context, known.copy(fileName = file, positionMs = positionMs.coerceAtLeast(0), updatedAt = System.currentTimeMillis()))
    }

    fun forget(context: Context, bookId: String) {
        load(context)
        mutableBookmarks.value = mutableBookmarks.value.filterNot { it.book.id == bookId }
        write(context)
    }

    /** The places kept in each book, as a backup holds them. */
    fun exportJson(context: Context): String = encode(bookmarks(context).value)

    /** Makes the books of a backup's [exportJson] the places kept. */
    fun restore(context: Context, books: List<AudiobookBookmark>) {
        load(context)
        mutableBookmarks.value = books.take(MAX_BOOKS)
        write(context)
    }

    private fun save(context: Context, bookmark: AudiobookBookmark) {
        mutableBookmarks.value = (listOf(bookmark) + mutableBookmarks.value.filterNot { it.book.id == bookmark.book.id })
            .take(MAX_BOOKS)
        write(context)
    }

    private fun write(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putString(KEY, encode(mutableBookmarks.value)) }
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return
        mutableBookmarks.value = runCatching { decode(raw) }.getOrDefault(emptyList())
    }

    internal fun encode(books: List<AudiobookBookmark>): String = JSONArray().apply {
        books.forEach { mark ->
            put(
                JSONObject()
                    .put("id", mark.book.id)
                    .put("title", mark.book.title)
                    .put("author", mark.book.author)
                    .put("runtime", mark.book.runtime)
                    .put("file", mark.fileName)
                    .put("position", mark.positionMs)
                    .put("at", mark.updatedAt)
                    // [file, length] a chapter: a place needs nothing else, and this
                    // file is rewritten as the book plays.
                    .put("chapters", JSONArray().apply {
                        mark.chapters.forEach { chapter ->
                            put(JSONArray().put(chapter.fileName).put(chapter.durationSec ?: JSONObject.NULL))
                        }
                    }),
            )
        }
    }.toString()

    internal fun decode(raw: String): List<AudiobookBookmark> {
        // Total, not throwing: the file this reads can be anything at all - truncated, hand-edited,
        // written by a build that stored a different shape - and a bookmark list is never worth a
        // crash. An unreadable file reads as no bookmarks.
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val id = row.optString("id").ifBlank { return@mapNotNull null }
            val file = row.optString("file").ifBlank { return@mapNotNull null }
            AudiobookBookmark(
                book = AudiobookSummary(
                    id = id,
                    title = row.optString("title"),
                    author = row.optString("author"),
                    runtime = row.optString("runtime"),
                ),
                fileName = file,
                positionMs = row.optLong("position", 0L),
                updatedAt = row.optLong("at", 0L),
                chapters = row.optJSONArray("chapters").toChapterMarks(),
            )
        }
    }
}

/** The chapters a bookmark kept, as they were written; anything unreadable is dropped. */
private fun JSONArray?.toChapterMarks(): List<AudiobookChapterMark> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { index ->
        val pair = optJSONArray(index) ?: return@mapNotNull null
        val file = pair.optString(0).ifBlank { return@mapNotNull null }
        val length = if (pair.isNull(1)) null else pair.optInt(1).takeIf { it > 0 }
        AudiobookChapterMark(file, length)
    }
}
