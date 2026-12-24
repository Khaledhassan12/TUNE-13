/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.sources

import khaled.hassan.tune13.data.feeds.FeedStore
import khaled.hassan.tune13.data.model.Song
import java.util.Locale

/**
 * The podcasts and audiobook feeds the listener brought themselves.
 *
 * A source rather than a screen, for the same reason LibriVox is one: an episode is then an
 * ordinary queued track - the player asks for a stream URL and gets the file the feed points at -
 * so nothing in the player, the notification or the watch has to know where it came from.
 *
 * What it is asked is narrow. The catalogue it searches is empty on purpose: the audiobooks page
 * matches the listener's own feeds itself, against the copy kept on the phone, because searching
 * them is a question about that copy and not about a server. What this source does is answer for a
 * track id that is an episode's own address - the enclosure the feed published - and refuse one
 * whose feed has since been unsubscribed, so a stale queue entry ends as a miss rather than as a
 * request to a file nobody asked for any more.
 */
class FeedSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    override val configId: String get() = config.id
    override val kind: SourceKind get() = SourceKind.FEEDS
    override val displayName: String get() = config.label.ifBlank { SourceKind.FEEDS.label }

    /** Nothing to authenticate and nothing to reach: the feeds are the listener's own. */
    override suspend fun health(): SourceHealth = SourceHealth.Ok()

    /** The page searches the stored feeds itself; see [FeedStore.matching]. */
    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
        target: TrackMatcher.Target?,
    ): List<Song> = emptyList()

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        val url = trackId.trim()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return null
        if (!FeedStore.knowsEpisode(url)) return null
        return SourceStream(url = url, format = StreamFormat(codec = codecOf(url)))
    }

    /**
     * What the address says the file is. A feed is the only place the format is knowable before
     * the bytes arrive, and most publishers do put the extension on the enclosure; when they do
     * not, saying nothing is better than guessing wrong - the player reports the decoder's own
     * answer either way.
     */
    private fun codecOf(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val file = path.substringAfterLast('/')
        return when {
            file.endsWith(".mp3") -> "mp3"
            file.endsWith(".m4a") || file.endsWith(".m4b") || file.endsWith(".aac") -> "aac"
            file.endsWith(".ogg") || file.endsWith(".oga") -> "vorbis"
            file.endsWith(".opus") -> "opus"
            file.endsWith(".flac") -> "flac"
            file.endsWith(".wav") -> "wav"
            else -> null
        }
    }
}
