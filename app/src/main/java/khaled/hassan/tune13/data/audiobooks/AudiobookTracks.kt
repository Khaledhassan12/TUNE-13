/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.audiobooks

import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.sources.SourceKind
import khaled.hassan.tune13.data.sources.SourceRegistry

/**
 * The book's chapters as queue entries, pinned to the LibriVox source by their ids.
 *
 * The books page hands the player a whole chapter list rather than one track,
 * and so does the luck card when it lands on a book somebody is part-way
 * through; both need the same mapping, so it lives here rather than in either
 * of them.
 */
fun Audiobook.tracksOf(summary: AudiobookSummary): List<Song> {
    val config = SourceRegistry.configs.value.firstOrNull { it.kind == SourceKind.LIBRIVOX }
    // The kind is seeded by SourceRegistry.init, so its absence is a wiring bug. A bare item/file
    // id would queue a "video" the resolver cannot open and fail quietly; say so instead.
    val configId = checkNotNull(config?.id) { "LibriVox source is not registered with SourceRegistry" }
    return chapters.map { chapter ->
        Song(
            videoId = SourceRegistry.trackKey(configId, LibriVox.trackIdOf(id, chapter.fileName)),
            title = chapter.title,
            artist = author.ifBlank { summary.author },
            albumName = title,
            thumbnailUrl = LibriVox.coverOf(id),
            durationText = chapter.durationSec?.let { seconds -> String.format("%d:%02d", seconds / 60, seconds % 60) },
            sourceQuality = "MP3",
            isExplicit = false,
        )
    }
}

/**
 * The books Melo keeps in memory between visits, so a page is not fetched twice.
 *
 * Shared by the books page and by anything else that needs a book it may
 * already hold — the luck card's chapter pick fetches through here rather than
 * asking the archive again for a book that is already open.
 */
internal object AudiobookCache {
    // Both capped, as a visit is not a lifetime: a listener who searches all evening
    // would otherwise keep every page he ever read in memory.
    val pages = object : LinkedHashMap<String, AudiobookPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AudiobookPage>?) = size > 12
    }
    val books = object : LinkedHashMap<String, Audiobook>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Audiobook>?) = size > 12
    }
}
