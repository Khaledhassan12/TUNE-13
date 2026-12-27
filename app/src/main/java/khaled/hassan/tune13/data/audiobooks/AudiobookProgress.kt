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
import android.content.SharedPreferences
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
    /**
     * Time actually heard in this book, in milliseconds, as [AudiobookListening]
     * measured it. Counted from the build that started counting: a bookmark written
     * before it reads as zero rather than as an estimate of the time already spent, and
     * the totals line says so.
     *
     * Optional in the backup JSON for the same reason: a backup from before this field
     * still restores, with none of it.
     */
    val listened: Long = 0L,
)

/**
 * The place reached in each book, kept on the phone. A book is remembered once it is opened, and
 * the page moves its bookmark as the chapters play, so the book resumes where it was left even
 * after another queue played in between.
 *
 * The chapters are kept in their own entry rather than inside each bookmark. A bookmark is
 * rewritten every few seconds while a book plays; its chapters are written once, when the book is
 * opened, and a sixty-chapter book would otherwise be re-encoded into the file on every tick.
 */
object AudiobookProgress {
    private const val PREFS = "tune13_audiobooks"
    private const val KEY = "bookmarks"
    private const val CHAPTERS = "chapters"
    private const val MAX_BOOKS = 30

    private val mutableBookmarks = MutableStateFlow<List<AudiobookBookmark>>(emptyList())
    /** What the player has said since the last write, kept in memory (see [AudiobookListening]). */
    private val listening = AudiobookListening()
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
        // Opening a book again moves its place; it does not uncount the time already
        // heard in it, which is the one thing on the row that a fresh start would lose.
        val known = mutableBookmarks.value.firstOrNull { it.book.id == book.id }
        save(
            context,
            AudiobookBookmark(
                book = book,
                fileName = fileName,
                positionMs = positionMs,
                updatedAt = System.currentTimeMillis(),
                chapters = chapters,
                listened = known?.listened ?: 0L,
            ),
        )
        writeChapters(context)
        // The first sample after opening a book must not count the step from wherever
        // the player was before as listening: the tally starts where the book does.
        listening.anchor(book.id, fileName, positionMs)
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
        writeChapters(context)
    }

    /**
     * Moves the bookmark of a remembered book from what the player reports; anything else the
     * player says is ignored. This is the writer the page reads, so Continue and the chapter
     * marker follow playback rather than the last tap.
     */
    fun record(context: Context, queueId: String, positionMs: Long, decodedLengthMs: Long = 0L) {
        // The queue carries a source track key (`src:<config>::<item>/<file>`), so the chapter id
        // is the part after the key; a bare id is accepted too, for callers that already hold one.
        val chapterId = khaled.hassan.tune13.data.sources.SourceRegistry.parseTrackKey(queueId)?.second ?: queueId
        // A feed episode arrives through this same ticker and is kept by its own feed, where the
        // heard and resume marks live; it is not a LibriVox chapter and never becomes a bookmark.
        if (khaled.hassan.tune13.data.feeds.FeedStore.knowsEpisode(chapterId)) {
            khaled.hassan.tune13.data.feeds.FeedStore.record(chapterId, positionMs, decodedLengthMs)
            return
        }
        val (bookId, file) = LibriVox.chapterOf(chapterId) ?: return
        load(context)
        val known = mutableBookmarks.value.firstOrNull { it.book.id == bookId } ?: return
        // Every sample is offered to the tally, including the ones too small to write: a
        // second of listening is not worth rewriting the file, but it is still a second
        // heard, and it is written with the next tick that does.
        listening.sample(bookId, file, positionMs)
        // Written from a ticker that runs about once a second: four seconds of movement is
        // enough to keep the page honest without rewriting the file on every tick.
        if (known.fileName == file && kotlin.math.abs(known.positionMs - positionMs) < 4_000) return
        val heard = listening.commit()
        save(
            context,
            known.copy(
                fileName = file,
                positionMs = positionMs.coerceAtLeast(0),
                updatedAt = System.currentTimeMillis(),
                listened = known.listened + heard,
            ),
        )
    }

    fun forget(context: Context, bookId: String) {
        load(context)
        mutableBookmarks.value = mutableBookmarks.value.filterNot { it.book.id == bookId }
        writeBookmarks(context)
        writeChapters(context)
        listening.forget(bookId)
    }

    /** The places kept in each book, as a backup holds them. */
    fun exportJson(context: Context): String = encode(bookmarks(context).value)

    /** Makes the books of a backup's [exportJson] the places kept. */
    fun restore(context: Context, books: List<AudiobookBookmark>) {
        load(context)
        mutableBookmarks.value = books.take(MAX_BOOKS)
        writeBookmarks(context)
        writeChapters(context)
        // The list that was being followed is gone; the next book opened anchors again.
        listening.reset()
    }

    private fun save(context: Context, bookmark: AudiobookBookmark) {
        mutableBookmarks.value = (listOf(bookmark) + mutableBookmarks.value.filterNot { it.book.id == bookmark.book.id })
            .take(MAX_BOOKS)
        writeBookmarks(context)
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The bookmarks themselves: small, and written as the book plays. */
    private fun writeBookmarks(context: Context) {
        prefs(context).edit { putString(KEY, encode(mutableBookmarks.value, withChapters = false)) }
    }

    /** The chapters, in their own entry: written when a book is opened, not on every tick. */
    private fun writeChapters(context: Context) {
        prefs(context).edit { putString(CHAPTERS, encodeChapters(mutableBookmarks.value)) }
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val stored = prefs(context)
        val raw = stored.getString(KEY, null) ?: return
        val kept = runCatching { decode(raw) }.getOrDefault(emptyList())
        // Chapters live beside the bookmarks; a bookmark from a build that did not
        // keep them reads as one without, and gains them the first time its book is
        // opened (see [adopt]).
        val chapters = runCatching { decodeChapters(stored.getString(CHAPTERS, null)) }.getOrDefault(emptyMap())
        mutableBookmarks.value = kept.map { mark -> chapters[mark.book.id]?.let { mark.copy(chapters = it) } ?: mark }
        // A build before this one wrote the chapters inside each bookmark. The first
        // read moves them to where they are kept now, before the next tick rewrites
        // the bookmarks without them.
        if (chapters.isEmpty() && mutableBookmarks.value.any { it.chapters.isNotEmpty() }) {
            writeChapters(context)
            writeBookmarks(context)
        }
    }

    /** A backup carries the chapters inside each bookmark; the file on the phone keeps them apart. */
    internal fun encode(books: List<AudiobookBookmark>, withChapters: Boolean = true): String = JSONArray().apply {
        books.forEach { mark ->
            val row = JSONObject()
                .put("id", mark.book.id)
                .put("title", mark.book.title)
                .put("author", mark.book.author)
                .put("runtime", mark.book.runtime)
                .put("file", mark.fileName)
                .put("position", mark.positionMs)
                .put("at", mark.updatedAt)
                // Optional on the way back in: a backup written before this field
                // restores with no time counted rather than failing to restore.
                .put("listened", mark.listened)
            if (withChapters) row.put("chapters", encodeChapterList(mark.chapters))
            put(row)
        }
    }.toString()

    internal fun encodeChapters(books: List<AudiobookBookmark>): String = JSONObject().apply {
        books.forEach { mark ->
            if (mark.chapters.isNotEmpty()) put(mark.book.id, encodeChapterList(mark.chapters))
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
                listened = row.optLong("listened", 0L).coerceAtLeast(0L),
            )
        }
    }

    /** The chapters entry: one list per book, by the book's id. */
    internal fun decodeChapters(raw: String?): Map<String, List<AudiobookChapterMark>> {
        if (raw.isNullOrBlank()) return emptyMap()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val marks = mutableMapOf<String, List<AudiobookChapterMark>>()
        val ids = root.keys()
        while (ids.hasNext()) {
            val id = ids.next()
            root.optJSONArray(id)?.toChapterMarks()?.takeIf { it.isNotEmpty() }?.let { marks[id] = it }
        }
        return marks
    }
}

/** A chapter list as it is written: [file, length] a chapter, and no title, which a place never needs. */
private fun encodeChapterList(chapters: List<AudiobookChapterMark>): JSONArray = JSONArray().apply {
    chapters.forEach { chapter ->
        put(JSONArray().put(chapter.fileName).put(chapter.durationSec ?: JSONObject.NULL))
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
