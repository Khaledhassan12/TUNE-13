/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.podcasts

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.util.Locale

/**
 * A show a directory found: what to call it, who makes it, and the feed that subscribing reads.
 *
 * [feedUrl] is empty on a row that came from a chart, because a chart lists ids and not addresses;
 * the page then asks for the feed when the row is tapped. Every row a search returns arrives with
 * both, which is what lets a listener subscribe from the result itself.
 */
data class PodcastShow(
    val id: String,
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val coverUrl: String? = null,
    val episodeCount: Int = 0,
)

/**
 * An episode a directory matched, with the show it belongs to and that show's feed.
 *
 * The feed travels with the episode on purpose: an author or a book name is far more often found
 * in an episode title than in a show title, so an episode hit is the way into a show the show
 * search never returned.
 */
data class PodcastEpisodeHit(
    val id: String,
    val title: String,
    val show: String,
    val feedUrl: String,
    val coverUrl: String? = null,
    val publishedAt: Long = 0L,
    val durationSec: Int? = null,
)

/**
 * What a directory already knows about a show before its feed has been read.
 *
 * A search row carries the cover, the name, the publisher and how many episodes there are; the
 * feed carries them again, and its own copy wins once it arrives. Held here so a tapped row can
 * open its page at once with what the search already said, instead of a page that has nothing on
 * it until a feed has been fetched over the network.
 *
 * [episode] is the episode he tapped, when an episode is what opened the page: one real row to
 * show under the heading while the rest of the show is still being read.
 */
data class KnownShow(
    val title: String,
    val author: String = "",
    val coverUrl: String? = null,
    val episodeCount: Int = 0,
    val episode: PodcastEpisodeHit? = null,
) {
    companion object {
        /** The show a search row names, with nothing guessed: a field the row leaves out stays out. */
        fun of(show: PodcastShow): KnownShow = KnownShow(
            title = show.title,
            author = show.author,
            coverUrl = show.coverUrl,
            episodeCount = show.episodeCount,
        )

        /** The show an episode row belongs to, with the episode itself kept to be shown. */
        fun of(hit: PodcastEpisodeHit): KnownShow = KnownShow(
            title = hit.show,
            coverUrl = hit.coverUrl,
            episode = hit,
        )
    }
}

/** What one search found, as the page shows it. */
data class PodcastResults(
    val shows: List<PodcastShow> = emptyList(),
    val episodes: List<PodcastEpisodeHit> = emptyList(),
    /** A source answered with nothing this app could read, so the page can say part is missing. */
    val incomplete: Boolean = false,
)

/**
 * The podcast directories this app can read, as addresses and as parsers.
 *
 * Kept apart from the network on purpose: everything here is a string in and a list out, so the
 * rules that matter - which fields a row needs before it is worth showing, how two sources are
 * merged, which address an Apple link names - are testable without a phone or a connection.
 *
 * Nothing here needs a key, an account or a payment. Apple's search is public and documented; the
 * second source is the public JSON behind podcastindex.org's own search box, which is not part of
 * their keyed API. It is a bonus rather than a requirement: when it does not answer the page still
 * shows Apple's results, and says that some of them could not load.
 */
object PodcastSearch {
    const val APPLE = "https://itunes.apple.com"

    /** podcastindex.org's public search, the one endpoint of theirs that answers without a key. */
    const val DIRECTORY = "https://api.podcastindex.org"

    /** A screenful and change; Apple caps one answer at 200. */
    const val PAGE = 50

    /** How much less a row is worth for coming second in the second source rather than the first. */
    private const val SOURCE_STEP = 0.2

    /** A directory's answer for a name does not change within a day. */
    const val CACHE_MS = 24 * 60 * 60 * 1000L

    /** Shows whose title, author or publisher holds [term]. */
    fun showsUrl(term: String, country: String, limit: Int = PAGE): String =
        "$APPLE/search?media=podcast&entity=podcast&term=${encoded(term)}" +
            "&country=${country.lowercase(Locale.ROOT)}&limit=$limit"

    /**
     * Episodes whose title holds [term], each carrying its show's feed.
     *
     * This is the call that makes an author or a book name work: Apple's show search is thin on
     * names it does not have a show for, while the episode search still finds the recordings.
     */
    fun episodesUrl(term: String, limit: Int = PAGE): String =
        "$APPLE/search?entity=podcastEpisode&media=podcast&limit=$limit&term=${encoded(term)}"

    /** One show by its Apple id, which is how a pasted Apple link becomes a feed address. */
    fun lookupUrl(id: String): String = "$APPLE/lookup?id=${encoded(id)}"

    /** The most listened shows of a country, or of one of its shelves when [genre] is given. */
    fun chartUrl(country: String, limit: Int = 25, genre: String? = null): String {
        val shelf = if (genre.isNullOrBlank()) "" else "/genre=$genre"
        return "$APPLE/${country.lowercase(Locale.ROOT)}/rss/toppodcasts/limit=$limit$shelf/explicit=true/json"
    }

    /** The second source's search, same question, different index. */
    fun directoryUrl(term: String): String = "$DIRECTORY/search?term=${encoded(term)}"

    /**
     * The storefront to ask for, from the phone's own country.
     *
     * A phone with no country set - or one Apple has no store in - falls back to the American
     * one, which carries every Arabic show the Egyptian store does and more.
     */
    fun countryOf(locale: Locale): String {
        val country = locale.country.lowercase(Locale.ROOT)
        return if (country.length == 2 && country.all { it in 'a'..'z' }) country else "us"
    }

    /** The id in a pasted Apple Podcasts or iTunes link, or a bare id typed in. */
    fun appleId(link: String): String? {
        val value = link.trim()
        if (value.isEmpty()) return null
        if (value.length in 5..20 && value.all(Char::isDigit)) return value
        return APPLE_LINK.find(value)?.groupValues?.getOrNull(1)
    }

    /**
     * A show as the directories list it, dropping rows that cannot be subscribed to.
     *
     * A row needs an address and a name: without the address there is nothing to subscribe to,
     * and without the name there is nothing to show. Everything else is filled in when it is
     * there, because directories leave fields out often enough that requiring them would empty
     * the list.
     */
    fun parseShows(body: String): List<PodcastShow> {
        val results = results(body) ?: return emptyList()
        val out = LinkedHashMap<String, PodcastShow>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            val kind = row.optString("kind")
            if (kind.isNotEmpty() && kind != "podcast") continue
            val feed = row.optString("feedUrl").trim()
            val title = row.optString("collectionName").ifBlank { row.optString("trackName") }.trim()
            if (!feed.startsWith("http", ignoreCase = true) || title.isEmpty()) continue
            val show = PodcastShow(
                id = row.optString("collectionId").ifBlank { row.optString("trackId") },
                feedUrl = feed,
                title = title,
                author = row.optString("artistName").trim(),
                coverUrl = artwork(row),
                episodeCount = row.optInt("trackCount", 0).coerceAtLeast(0),
            )
            val key = key(show)
            if (!out.containsKey(key)) out[key] = show
        }
        return out.values.toList()
    }

    /** Episodes as the directories list them, each keeping the feed of the show it came from. */
    fun parseEpisodes(body: String): List<PodcastEpisodeHit> {
        val results = results(body) ?: return emptyList()
        val out = LinkedHashMap<String, PodcastEpisodeHit>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            // Apple writes the episode kind as `podcast-episode`, while the wrapper is the
            // camel-cased one; either says what the row is, and a row that says neither is a
            // show's own entry and is not an episode.
            val wrapper = row.optString("wrapperType")
            val kind = row.optString("kind")
            if (wrapper.isNotEmpty() && wrapper != "podcastEpisode") continue
            if (kind.isNotEmpty() && kind != "podcastEpisode" && kind != "podcast-episode") continue
            val feed = row.optString("feedUrl").trim()
            val title = row.optString("trackName").trim()
            if (!feed.startsWith("http", ignoreCase = true) || title.isEmpty()) continue
            val id = row.optString("trackId")
                .ifBlank { row.optString("episodeGuid") }
                .ifBlank { "$feed|$title" }
            if (out.containsKey(id)) continue
            out[id] = PodcastEpisodeHit(
                id = id,
                title = title,
                show = row.optString("collectionName").trim(),
                feedUrl = feed,
                coverUrl = artwork(row),
                publishedAt = date(row.optString("releaseDate")),
                durationSec = row.optLong("trackTimeMillis", 0L)
                    .takeIf { it > 0 }
                    ?.let { millis -> (millis / 1000L).toInt().takeIf { seconds -> seconds > 0 } },
            )
        }
        return out.values.toList()
    }

    /**
     * A chart as the shows it lists.
     *
     * A chart row carries an id and a name and no address, which is why [PodcastShow.feedUrl] is
     * empty here: the page turns the id into an address when the row is opened, one request for
     * the show the listener actually chose rather than twenty-five for a shelf.
     */
    fun parseChart(body: String): List<PodcastShow> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val feed = root.optJSONObject("feed") ?: return emptyList()
        val entry = feed.opt("entry") ?: return emptyList()
        val rows = when (entry) {
            is JSONArray -> (0 until entry.length()).mapNotNull { entry.optJSONObject(it) }
            is JSONObject -> listOf(entry)
            else -> emptyList()
        }
        return rows.mapNotNull { row ->
            val title = row.optJSONObject("im:name")?.optString("label").orEmpty().trim()
            val id = row.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id").orEmpty().trim()
            // Without an id there is no way from the row to its feed, so a row that cannot be
            // opened is not a row worth showing.
            if (title.isEmpty() || id.isEmpty()) return@mapNotNull null
            PodcastShow(
                id = id,
                feedUrl = "",
                title = title,
                author = row.optJSONObject("im:artist")?.optString("label").orEmpty().trim(),
                coverUrl = chartArtwork(row),
            )
        }
    }

    /**
     * Two sources' shows as one list, without the same show twice.
     *
     * A show is ranked by where each source put it - first place in the first source is worth
     * more than first place in the second, and a show both sources found outranks a show only one
     * did - so the order interleaves the two by rank rather than stacking one under the other.
     * When the same feed arrives twice, the copy that carries more of the show is the one kept.
     */
    fun mergeShows(vararg sources: List<PodcastShow>): List<PodcastShow> {
        val scores = LinkedHashMap<String, Double>()
        val kept = LinkedHashMap<String, PodcastShow>()
        sources.forEachIndexed { index, shows ->
            val weight = (1.0 - index * SOURCE_STEP).coerceAtLeast(0.1)
            shows.forEachIndexed { rank, show ->
                val key = key(show)
                if (key.isEmpty()) return@forEachIndexed
                scores[key] = (scores[key] ?: 0.0) + weight / (rank + 1)
                kept[key] = richer(kept[key], show)
            }
        }
        return kept.entries
            .sortedByDescending { scores[it.key] ?: 0.0 }
            .map { it.value }
    }

    /**
     * Whether a body is a JSON object this app can read, rather than an error page or a block
     * page served with a 200. A source that answers with something else has failed, and saying so
     * is the difference between "nothing matched" and "we could not ask".
     */
    fun isJsonObject(body: String): Boolean {
        val head = body.trimStart()
        if (!head.startsWith("{")) return false
        return runCatching { JSONObject(head) }.isSuccess
    }

    /** Whether an address a directory handed out is one this app can subscribe to. */
    fun subscribable(feedUrl: String): Boolean = feedUrl.startsWith("http", ignoreCase = true)

    /**
     * The answers to the same question, kept for a day.
     *
     * Keyed by the address asked, because the address is the whole question: the term, the
     * country and the shelf are already in it. Small and bounded, since a search box can be typed
     * into all afternoon.
     */
    internal class BodyCache(
        private val ttlMs: Long = CACHE_MS,
        private val limit: Int = 64,
    ) {
        private class Entry(val body: String, val at: Long)

        private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > limit
        }

        // Three searches land here at once, on IO threads, and the map reorders itself on every
        // read: an unsynchronised get is a structural change during another thread's get.
        @Synchronized
        fun get(url: String, now: Long): String? {
            val entry = entries[url] ?: return null
            if (now - entry.at > ttlMs) {
                entries.remove(url)
                return null
            }
            return entry.body
        }

        @Synchronized
        fun put(url: String, body: String, now: Long) {
            entries[url] = Entry(body, now)
        }

        @Synchronized
        fun clear() = entries.clear()
    }

    /** A term as a query parameter: UTF-8, and a space as %20 rather than a plus. */
    internal fun encoded(term: String): String =
        URLEncoder.encode(term.trim(), "UTF-8").replace("+", "%20")

    /**
     * What makes two rows the same show: its feed, since two directories listing one show are
     * listing one feed. A chart row has no feed, so it is its id instead.
     *
     * The address is reduced to the part that identifies the feed - host and path, without the
     * scheme, a trailing slash or a `www.` - because one directory writes a feed as http and the
     * other as https, and a listener does not have two of the same show.
     */
    internal fun key(show: PodcastShow): String {
        val feed = normalize(show.feedUrl)
        if (feed.isNotEmpty()) return feed
        val id = show.id.trim()
        return if (id.isEmpty()) "" else "id:$id"
    }

    /** A feed address as an identity: lower case, no scheme, no `www.`, no trailing slash. */
    internal fun normalize(feedUrl: String): String = feedUrl.trim()
        .lowercase(Locale.ROOT)
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
        .trimEnd('/')

    /** The copy of a show worth keeping: the one with an address, then the one that says more. */
    private fun richer(held: PodcastShow?, next: PodcastShow): PodcastShow {
        if (held == null) return next
        val heldScore = richness(held)
        val nextScore = richness(next)
        return if (nextScore > heldScore) next else held
    }

    private fun richness(show: PodcastShow): Int =
        (if (show.feedUrl.isNotBlank()) 4 else 0) +
            (if (show.author.isNotBlank()) 2 else 0) +
            (if (!show.coverUrl.isNullOrBlank()) 1 else 0) +
            (if (show.episodeCount > 0) 1 else 0)

    /** Apple's answers put their rows under `results`; a body that is not one has none. */
    private fun results(body: String): JSONArray? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return root.optJSONArray("results")
    }

    private fun artwork(row: JSONObject): String? =
        listOf("artworkUrl600", "artworkUrl100", "artworkUrl160", "artworkUrl60")
            .firstNotNullOfOrNull { name -> row.optString(name).trim().takeIf { it.startsWith("http", true) } }

    /** A chart lists its covers smallest first, so the last one is the largest. */
    private fun chartArtwork(row: JSONObject): String? {
        val images = row.optJSONArray("im:image") ?: return null
        return (0 until images.length())
            .mapNotNull { images.optJSONObject(it)?.optString("label")?.trim() }
            .lastOrNull { it.startsWith("http", true) }
    }

    /** Epoch milliseconds from an ISO instant (`2024-05-01T07:00:00Z`), or 0 when it is not one. */
    internal fun date(text: String): Long {
        val value = text.trim()
        if (value.isEmpty()) return 0L
        return runCatching { Instant.parse(value).toEpochMilli() }.getOrDefault(0L)
    }

    private val APPLE_LINK = Regex("""(?:podcasts|itunes)\.apple\.com/[^?#]*?/id(\d+)""", RegexOption.IGNORE_CASE)
}
