/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.luck

import android.content.Context
import khaled.hassan.tune13.data.audiobooks.AudiobookProgress
import khaled.hassan.tune13.data.audiobooks.LibriVox
import khaled.hassan.tune13.data.model.TopPick
import khaled.hassan.tune13.data.model.TopPickKind
import khaled.hassan.tune13.data.sources.SourceRegistry
import khaled.hassan.tune13.data.stats.ListeningStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Builds the pool "your luck today" draws from, out of what this device already
 * knows: the Replay chart's own numbers, and where each book was left.
 *
 * Nothing here talks to the network. A pick can be drawn signed out, offline,
 * on a phone that has never opened the app's Home feed — the only requirement
 * is that the listener has played something, which is the same thing that
 * makes a card worth drawing at all.
 *
 * ## What is a candidate, and what is not
 *
 * The history holds more than YouTube tracks: a LibriVox chapter and a local
 * file are both filed there under ids of their own (`src:<config>::<item>/<file>`
 * and `content://…`), and handing one of those back as a song would queue
 * something the player cannot open. Those are left out of the song pool, and
 * the chapters are read as what they are instead — the weight behind the book
 * they belong to.
 */
object LuckSignals {

    /** A YouTube video id: eleven characters, and nothing that marks another source. */
    private fun isYouTubeId(id: String): Boolean =
        id.length == 11 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    /** The book a history entry is a chapter of, when it is one. */
    private fun bookOf(trackId: String): String? {
        val bare = SourceRegistry.parseTrackKey(trackId)?.second ?: trackId
        return LibriVox.chapterOf(bare)?.first
    }

    /** One track's totals, summed across the months it appears in. */
    private class TrackTally {
        var title = ""
        var artist = ""
        var art: String? = null
        var albumId: String? = null
        var ms = 0L
        var plays = 0
        var last = 0L
        var podcast = false
    }

    /** One album's totals, summed the same way. */
    private class AlbumTally {
        var name = ""
        var artist = ""
        var art: String? = null
        var ms = 0L
        var plays = 0
        var last = 0L
    }

    /**
     * Everything a draw may choose from, for the day [now] falls in.
     *
     * [nowPlayingId] is the track the player has now, if any: it is held back
     * with the rest of the recent plays, so the card cannot offer what is
     * already playing.
     */
    suspend fun library(
        context: Context,
        nowPlayingId: String? = null,
        now: Long = System.currentTimeMillis(),
    ): LuckLibrary = withContext(Dispatchers.IO) {
        val buckets = ListeningStats.exportAll()

        val tracks = LinkedHashMap<String, TrackTally>()
        val albums = LinkedHashMap<String, AlbumTally>()
        for (bucket in buckets) {
            for (track in bucket.tracks) {
                if (track.id.isBlank()) continue
                val tally = tracks.getOrPut(track.id) { TrackTally() }
                tally.ms += track.ms
                tally.plays += track.plays
                if (track.last > tally.last) tally.last = track.last
                if (tally.title.isBlank()) tally.title = track.title
                if (tally.artist.isBlank()) tally.artist = track.artist
                if (tally.art == null) tally.art = track.art
                if (tally.albumId == null) tally.albumId = track.albumId
                if (track.podcast) tally.podcast = true
            }
            for (album in bucket.albums) {
                // Keyed the way the history keys it: the browse id when there
                // is one, otherwise the title and artist. An album without an
                // id cannot be opened, so it is not a candidate either.
                val id = album.id?.takeIf { it.isNotBlank() } ?: continue
                val tally = albums.getOrPut(id) { AlbumTally() }
                tally.ms += album.ms
                tally.plays += album.plays
                if (tally.name.isBlank()) tally.name = album.name
                if (tally.artist.isBlank()) tally.artist = album.sub.orEmpty()
                if (tally.art == null) tally.art = album.art
            }
        }

        // An album's last play is its latest track's: the history keeps no
        // timestamp on the album entry itself.
        for (tally in tracks.values) {
            val albumId = tally.albumId?.takeIf { it.isNotBlank() } ?: continue
            val album = albums[albumId] ?: continue
            if (tally.last > album.last) album.last = tally.last
        }

        val candidates = ArrayList<LuckCandidate>(tracks.size + albums.size + 1)
        for ((id, tally) in tracks) {
            if (!isYouTubeId(id) || tally.title.isBlank()) continue
            candidates += LuckCandidate(
                kind = if (tally.podcast) LuckKind.EPISODE else LuckKind.SONG,
                id = id,
                title = tally.title,
                subtitle = tally.artist,
                artworkUrl = tally.art,
                plays = tally.plays,
                listenedMs = tally.ms,
                lastPlayedMs = tally.last,
            )
        }
        for ((id, tally) in albums) {
            if (tally.name.isBlank() || tally.plays <= 0) continue
            candidates += LuckCandidate(
                kind = LuckKind.ALBUM,
                id = id,
                title = tally.name,
                subtitle = tally.artist,
                artworkUrl = tally.art,
                plays = tally.plays,
                listenedMs = tally.ms,
                lastPlayedMs = tally.last,
            )
        }
        bookCandidate(context, tracks)?.let(candidates::add)

        val recent = tracks.entries
            .filter { it.value.last > 0 }
            .sortedByDescending { it.value.last }
            .take(LuckPicker.RECENT_PLAYS_HELD_BACK)
            .map { it.key }
            .toMutableList()
        if (nowPlayingId != null) recent.add(nowPlayingId)

        LuckLibrary(
            candidates = candidates,
            recentIds = recent,
            seed = LuckPicker.daySeed(LocalDate.now().toEpochDay()),
            nowMs = now,
        )
    }

    /**
     * What Home has already loaded, as things the card can offer a listener it
     * knows nothing about yet.
     *
     * Only the cards that are a release with a page of their own. A station is
     * a queue rather than a thing, and offering "your Supermix" would be
     * offering the page the listener is already looking at; a release opens,
     * and plays from its first track exactly as an album off the history does.
     * Nothing here is given plays or a time, because nothing here has been
     * played yet — see [LuckPicker.pickFromFeed].
     */
    fun feedOf(topPicks: List<TopPick>): List<LuckCandidate> = topPicks.mapNotNull { pick ->
        // A release, not just anything with a page: an artist's page carries a
        // browse id too, and opening one as an album would be a card that
        // promises a record and hands over a discography.
        if (pick.kind != TopPickKind.LATEST_RELEASE) return@mapNotNull null
        val browseId = pick.browseId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val title = pick.title.ifBlank { pick.artistName.orEmpty() }
        if (title.isBlank()) return@mapNotNull null
        LuckCandidate(
            kind = LuckKind.ALBUM,
            id = browseId,
            title = title,
            subtitle = pick.subtitle.ifBlank { pick.artistName.orEmpty() },
            artworkUrl = pick.images.firstOrNull(),
        )
    }

    /**
     * The chapter a book was left at, when there is one to offer.
     *
     * Its weight is the book's own listening — every chapter of it the history
     * has — so a book being read weighs what a track being listened to weighs,
     * rather than the nothing a bookmark on its own would score.
     */
    private fun bookCandidate(
        context: Context,
        tracks: Map<String, TrackTally>,
    ): LuckCandidate? {
        val bookmark = AudiobookProgress.bookmarks(context).value
            .maxByOrNull { it.updatedAt }
            ?: return null
        val chapters = bookmark.chapters
        if (chapters.size < 2) return null

        val book = bookmark.book
        val chapterIndex = chapters.indexOfFirst { it.fileName == bookmark.fileName }.coerceAtLeast(0)
        var ms = 0L
        var plays = 0
        for ((id, tally) in tracks) {
            if (bookOf(id) != book.id) continue
            ms += tally.ms
            plays += tally.plays
        }
        return LuckCandidate(
            kind = LuckKind.CHAPTER,
            id = book.id,
            title = book.title,
            subtitle = book.author,
            artworkUrl = LibriVox.coverOf(book.id),
            plays = plays,
            listenedMs = ms,
            lastPlayedMs = bookmark.updatedAt,
            place = LuckPlace(
                chapterIndex = chapterIndex,
                chapterCount = chapters.size,
                positionMs = bookmark.positionMs,
            ),
        )
    }
}
