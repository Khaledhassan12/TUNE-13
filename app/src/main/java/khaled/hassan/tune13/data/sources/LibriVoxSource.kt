/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.sources

import khaled.hassan.tune13.data.TrackLog
import khaled.hassan.tune13.data.audiobooks.LibriVox
import khaled.hassan.tune13.data.model.Song

private const val TAG = "Tune 13"

/**
 * Public-domain audiobooks from LibriVox, read by volunteers and stored in the Internet Archive.
 *
 * It is a source rather than a screen so that a chapter is an ordinary queued track: the player
 * asks [stream] for a URL and gets a plain MP3, with no YouTube match and no fallback. The
 * browsing page sits on top of this, in the audiobooks screen.
 *
 * Nothing is unlocked and nothing is paid for: the recordings are public domain, the archive asks
 * for no account, and the only requests made are the catalogue search and the files themselves.
 */
class LibriVoxSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    override val configId: String get() = config.id
    override val kind: SourceKind get() = SourceKind.LIBRIVOX
    override val displayName: String get() = config.label.ifBlank { SourceKind.LIBRIVOX.label }

    /** Nothing to authenticate: the catalogue is open. */
    override suspend fun health(): SourceHealth = SourceHealth.Ok()

    /**
     * Chapters of the first few books the query finds.
     *
     * A song-shaped search box can still be useful here: the chapters of the top matches are
     * playable rows, and each carries its book's name in the album field so the queue says where
     * it came from. The dedicated page does the real browsing, book by book.
     */
    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
        target: TrackMatcher.Target?,
    ): List<Song> {
        TrackLog.d(TAG, "▶ LibriVox search() query=\"$query\" limit=$limit")
        val page = LibriVox.search(query)
        val rows = mutableListOf<Song>()
        for (summary in page.books.take(BOOKS_TO_OPEN)) {
            val book = runCatching { LibriVox.book(summary.id) }.getOrNull() ?: continue
            rows += book.chapters.map { chapter ->
                songOf(book.id, book.title, book.author, chapter.fileName, chapter.title, chapter.durationSec)
            }
            if (rows.size >= limit) break
        }
        TrackLog.d(TAG, "  ✓ LibriVox returned ${rows.size} chapters from ${page.books.size} books")
        return rows.take(limit)
    }

    /** The chapter's own MP3, from its id alone. A malformed id is a miss, not an error. */
    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        val url = LibriVox.streamUrl(trackId)
        if (url == null) {
            TrackLog.w(TAG, "  ✗ LibriVox does not recognise chapter $trackId")
            return null
        }
        val chapter = LibriVox.chapterOf(trackId)?.second.orEmpty()
        return SourceStream(
            url = url,
            format = StreamFormat(codec = "mp3", kbps = LibriVox.kbpsOf(chapter)),
            // A 64 kbps copy is what the archive had, not what was asked for.
            belowRequest = LibriVox.kbpsOf(chapter) < 128,
        )
    }

    private fun songOf(
        bookId: String,
        bookTitle: String,
        author: String,
        fileName: String,
        chapterTitle: String,
        durationSec: Int?,
    ): Song = Song(
        videoId = SourceRegistry.trackKey(config.id, LibriVox.trackIdOf(bookId, fileName)),
        title = chapterTitle,
        artist = author,
        albumName = bookTitle,
        thumbnailUrl = LibriVox.coverOf(bookId),
        durationText = durationSec?.let { seconds -> String.format("%d:%02d", seconds / 60, seconds % 60) },
        sourceQuality = "MP3",
        isExplicit = false,
    )

    private companion object {
        /** How many books one search opens to reach its chapters: three catalogue calls at most. */
        const val BOOKS_TO_OPEN = 3
    }
}
