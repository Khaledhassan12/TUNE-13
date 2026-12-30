/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.feeds

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * One episode of a feed the listener brought: what it is called, where its audio lives, and what
 * the feed says about it.
 *
 * [url] is the episode's identity. It is the enclosure the feed hands out - unique across every
 * feed, stable for as long as the publisher keeps the file where it is - which is what makes it
 * work as the track id the queue carries and as the key the heard and resume marks are kept
 * under. Two feeds carrying the same enclosure really are the same recording, and sharing the
 * mark between them is right.
 */
data class FeedEpisode(
    val url: String,
    val title: String,
    /** Null when the feed does not say, which is common: the player then reads the real length. */
    val durationSec: Int? = null,
    /** Epoch milliseconds, or 0 when the feed gave a date this app could not read. */
    val publishedAt: Long = 0L,
    val summary: String = "",
)

/**
 * A podcast or an audiobook feed the listener subscribed to by pasting its address.
 *
 * [id] is derived from [feedUrl] rather than stored, so the same feed subscribed on two devices
 * gets the same id, and so nothing has to be repaired when a feed is fetched again.
 */
data class Feed(
    val feedUrl: String,
    val siteUrl: String = "",
    val title: String,
    val author: String = "",
    val description: String = "",
    val coverUrl: String? = null,
    /** Newest first, as the page lists them, and bounded by [MAX_EPISODES]. */
    val episodes: List<FeedEpisode> = emptyList(),
    /** When this copy was fetched, so the page can say how old it is. */
    val fetchedAt: Long = 0L,
) {
    val id: String get() = feedIdOf(feedUrl)

    /** The feed as a summary the page can hold across rotation, without its episodes. */
    fun summary() = Feed(feedUrl, siteUrl, title, author, description, coverUrl, emptyList(), fetchedAt)

    companion object {
        /** A feed's own list can run to thousands of rows; the page needs the recent ones. */
        const val MAX_EPISODES = 300
    }
}

/**
 * What the library holds: the feeds, the episodes already heard, and where the listener stopped
 * in each episode.
 *
 * Kept apart from [FeedStore] and pure, so the rules that matter - subscribing twice, unsubscribing
 * cleaning up after itself, counting what is still unheard - are testable without a phone.
 */
internal data class FeedLibrary(
    val feeds: List<Feed> = emptyList(),
    /** Episode url to when it was heard. A presence check, the time is only for pruning. */
    val heard: Map<String, Long> = emptyMap(),
    /** Episode url to the position in milliseconds the listener stopped at. */
    val progress: Map<String, Long> = emptyMap(),
) {
    /** Subscribing to a feed already here replaces its copy and keeps what was heard of it. */
    fun with(feed: Feed): FeedLibrary {
        val others = feeds.filterNot { it.feedUrl == feed.feedUrl }
        return copy(feeds = (listOf(feed) + others).sortedByDescending { it.fetchedAt })
    }

    /** Removes the feed and every mark that belonged to its episodes. */
    fun without(feedId: String): FeedLibrary {
        val gone = feeds.firstOrNull { it.id == feedId } ?: return this
        val urls = gone.episodes.map { it.url }.toSet()
        return FeedLibrary(
            feeds = feeds.filterNot { it.id == feedId },
            heard = heard.filterKeys { it !in urls },
            progress = progress.filterKeys { it !in urls },
        )
    }

    fun feed(feedId: String): Feed? = feeds.firstOrNull { it.id == feedId }

    fun feedAt(url: String): Feed? = feeds.firstOrNull { it.feedUrl == url }

    fun episode(url: String): Pair<Feed, FeedEpisode>? {
        for (feed in feeds) {
            val found = feed.episodes.firstOrNull { it.url == url } ?: continue
            return feed to found
        }
        return null
    }

    fun isHeard(url: String): Boolean = heard.containsKey(url)

    /** Episodes of [feed] that have not been played yet, which is the number its badge shows. */
    fun unheard(feed: Feed): Int = feed.episodes.count { !heard.containsKey(it.url) }

    fun heard(url: String, at: Long): FeedLibrary = copy(heard = heard + (url to at))

    fun stoppedAt(url: String, positionMs: Long): FeedLibrary =
        copy(progress = progress + (url to positionMs.coerceAtLeast(0L)))

    /**
     * One tick of the player: where it got to, and the length the decoder reports for the file.
     *
     * [decodedLengthMs] is zero when the player has not resolved a length yet, and the feed's own
     * duration stands in for it then. A listener who pauses halfway and comes back has a position
     * that picks up where it left off, which is what makes this the honest test of "heard" - the
     * wall-clock the sampler counts is reset by every pause.
     */
    fun tick(url: String, positionMs: Long, decodedLengthMs: Long, now: Long): FeedLibrary {
        val (_, episode) = episode(url) ?: return this
        val length = decodedLengthMs.takeIf { it > 0 } ?: (episode.durationSec?.times(1000L) ?: 0L)
        var next = stoppedAt(url, positionMs)
        if (reachedTheEnd(positionMs, length)) next = next.heard(url, now)
        return next
    }

    /** Feeds whose title, author or description holds every word of [query]. */
    fun matching(query: String): List<Feed> {
        val words = query.lowercase().split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return feeds.filter { feed ->
            val haystack = "${feed.title}\n${feed.author}\n${feed.description}".lowercase()
            words.all { haystack.contains(it) }
        }
    }
}

/**
 * How close to the end of an episode counts as having heard it: a player stops a second or two
 * short of the figure it reports, and a queue that runs dry never reports the very last tick.
 */
internal const val FEED_END_SLACK_MS = 5_000L

/**
 * Whether playback that reached [positionMs] of an episode whose real length is [lengthMs] got to
 * its end.
 *
 * The figure is the player's own position, not the time spent listening: a paused episode keeps
 * its position and loses its wall-clock, so a rule counting seconds would only ever fire for an
 * episode played start to finish in one sitting.
 *
 * The length is the decoder's own figure whenever there is one, because a feed's duration is
 * missing often enough that a rule which needed it would leave the badge on for ever. A length of
 * zero means nobody knows how long the episode is, and nothing is claimed then.
 */
internal fun reachedTheEnd(positionMs: Long, lengthMs: Long): Boolean =
    lengthMs > 0 && positionMs >= lengthMs - FEED_END_SLACK_MS

/**
 * The listener's own feeds, kept on the phone.
 *
 * Nothing here is fetched by itself: [FeedFetch] turns a pasted address into a [Feed] and this
 * remembers what came back. The audiobooks page reads [feeds] as a flow, so subscribing on one
 * screen shows on the next without anything asking again.
 */
object FeedStore {
    private const val PREFS = "tune13_feeds"
    private const val KEY = "library"
    /** Whether the Library's podcasts section is open. The listener's own choice, kept. */
    private const val KEY_EXPANDED = "podcasts_expanded"
    /** Feeds, not episodes: a few hundred episodes each is still a small file. */
    private const val MAX_FEEDS = 200

    /** How often a moving position is written; a structural change is always written at once. */
    private const val PROGRESS_PERSIST_MS = 15_000L

    private lateinit var prefs: SharedPreferences
    private var persistedAt = 0L
    private val mutableLibrary = MutableStateFlow(FeedLibrary())
    private val mutableFeeds = MutableStateFlow<List<Feed>>(emptyList())
    private val mutableExpanded = MutableStateFlow(true)

    /**
     * Whether this launch could not open the library's own store.
     *
     * False until [init] has tried. [init] raises it while it opens the store and lowers it once
     * the store is open, so true means the open threw. The Library reads it to say so where the
     * podcasts would be: an empty list and an unopened store look identical on screen, and only
     * one of them is a listener with no subscriptions. A subscription taken on such a launch is
     * gone at the next one, because [publish] skips the write when the store is not open.
     */
    val storeUnavailable = MutableStateFlow(false)

    /**
     * Called once from the application, before any screen asks. Every reader below works from
     * what this loaded, so a source resolving a queued episode needs no Context of its own.
     */
    fun init(context: Context) {
        storeUnavailable.value = true
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = prefs.getString(KEY, null)?.let { runCatching { decode(it) }.getOrNull() } ?: FeedLibrary()
        mutableLibrary.value = loaded
        mutableFeeds.value = loaded.feeds
        mutableExpanded.value = prefs.getBoolean(KEY_EXPANDED, true)
        storeUnavailable.value = false
    }

    /** Subscribed feeds, most recently fetched first. */
    fun feeds(): StateFlow<List<Feed>> = mutableFeeds.asStateFlow()

    /** Whether the Library's podcasts section is open; open until the listener shuts it. */
    fun libraryExpanded(): StateFlow<Boolean> = mutableExpanded.asStateFlow()

    fun setLibraryExpanded(expanded: Boolean) {
        mutableExpanded.value = expanded
        if (::prefs.isInitialized) prefs.edit { putBoolean(KEY_EXPANDED, expanded) }
    }

    internal fun library(): FeedLibrary = mutableLibrary.value

    fun feed(feedId: String): Feed? = mutableLibrary.value.feed(feedId)

    fun isSubscribed(feedUrl: String): Boolean = mutableLibrary.value.feedAt(feedUrl) != null

    fun subscribe(feed: Feed) {
        val trimmed = feed.copy(episodes = feed.episodes.take(Feed.MAX_EPISODES))
        val next = mutableLibrary.value.with(trimmed)
        // A library that grows without bound is a preferences file that grows without bound.
        val bounded = if (next.feeds.size > MAX_FEEDS) next.copy(feeds = next.feeds.take(MAX_FEEDS)) else next
        publish(bounded)
    }

    /** Removes the feed, its episodes, and the heard and resume marks that pointed into it. */
    fun unsubscribe(feedId: String) {
        val next = mutableLibrary.value.without(feedId)
        if (next === mutableLibrary.value) return
        publish(next)
    }

    fun episode(url: String): Pair<Feed, FeedEpisode>? = mutableLibrary.value.episode(url)

    /** Whether a queued track still belongs to a feed the listener has. */
    fun knowsEpisode(url: String): Boolean = mutableLibrary.value.episode(url) != null

    fun isHeard(url: String): Boolean = mutableLibrary.value.isHeard(url)

    fun unheard(feed: Feed): Int = mutableLibrary.value.unheard(feed)

    /**
     * Where the listener got to in an episode, written from the player's own progress ticker -
     * see [khaled.hassan.tune13.data.audiobooks.AudiobookProgress.record], which is the one place
     * the app already turns a queue id into a place.
     *
     * An episode the player reached the end of counts as heard, so the badge comes off without
     * the listener having to do anything else. [decodedLengthMs] is the player's own figure for the
     * file, and is what makes this work for the feeds that state no duration at all.
     */
    fun record(url: String, positionMs: Long, decodedLengthMs: Long = 0L) {
        if (episode(url) == null) return
        val before = mutableLibrary.value
        val next = before.tick(url, positionMs, decodedLengthMs, System.currentTimeMillis())
        // A feed that stated no duration is covered here by the decoder's figure, which is the
        // length the player actually has; the position is the player's own, so a pause in the
        // middle does not lose it.
        val finished = !before.isHeard(url) && next.isHeard(url)
        val known = before.progress[url]
        val moved = known == null || kotlin.math.abs(known - positionMs) >= 4_000
        if (!finished && !moved) return
        // The player reports a position about once a second. Re-encoding the whole library that
        // often would be a file write every second of every episode, so a moving position is
        // written every [PROGRESS_PERSIST_MS] and anything that changes the library at all - a
        // finished episode, a subscription - is written immediately.
        val due = System.currentTimeMillis() - persistedAt >= PROGRESS_PERSIST_MS
        publish(next, persist = finished || due)
    }

    fun progressOf(url: String): Long = mutableLibrary.value.progress[url] ?: 0L

    /** Feeds matching a search, so the page can put them beside the catalogue's own results. */
    fun matching(query: String): List<Feed> = mutableLibrary.value.matching(query)

    private fun publish(next: FeedLibrary, persist: Boolean = true) {
        mutableLibrary.value = next
        mutableFeeds.value = next.feeds
        if (!persist || !::prefs.isInitialized) return
        persistedAt = System.currentTimeMillis()
        prefs.edit { putString(KEY, encode(next)) }
    }

    // ── Stored shape ────────────────────────────────────────────────────

    internal fun encode(library: FeedLibrary): String {
        val root = JSONObject()
        val feeds = JSONArray()
        library.feeds.forEach { feed ->
            val json = JSONObject()
            json.put("feedUrl", feed.feedUrl)
            json.put("siteUrl", feed.siteUrl)
            json.put("title", feed.title)
            json.put("author", feed.author)
            json.put("description", feed.description)
            json.put("coverUrl", feed.coverUrl ?: JSONObject.NULL)
            json.put("fetchedAt", feed.fetchedAt)
            val episodes = JSONArray()
            feed.episodes.forEach { episode ->
                val row = JSONObject()
                row.put("url", episode.url)
                row.put("title", episode.title)
                row.put("durationSec", episode.durationSec ?: JSONObject.NULL)
                row.put("publishedAt", episode.publishedAt)
                row.put("summary", episode.summary)
                episodes.put(row)
            }
            json.put("episodes", episodes)
            feeds.put(json)
        }
        root.put("feeds", feeds)
        root.put("heard", JSONObject(library.heard as Map<*, *>))
        root.put("progress", JSONObject(library.progress as Map<*, *>))
        return root.toString()
    }

    internal fun decode(text: String): FeedLibrary {
        val root = JSONObject(text)
        val feeds = mutableListOf<Feed>()
        val rows = root.optJSONArray("feeds") ?: JSONArray()
        for (i in 0 until rows.length()) {
            val json = rows.optJSONObject(i) ?: continue
            val feedUrl = json.optString("feedUrl")
            if (feedUrl.isBlank()) continue
            val episodes = mutableListOf<FeedEpisode>()
            val listed = json.optJSONArray("episodes") ?: JSONArray()
            for (j in 0 until listed.length()) {
                val row = listed.optJSONObject(j) ?: continue
                val url = row.optString("url")
                if (url.isBlank()) continue
                episodes += FeedEpisode(
                    url = url,
                    title = row.optString("title"),
                    durationSec = row.optInt("durationSec", 0).takeIf { it > 0 },
                    publishedAt = row.optLong("publishedAt", 0L),
                    summary = row.optString("summary"),
                )
            }
            feeds += Feed(
                feedUrl = feedUrl,
                siteUrl = json.optString("siteUrl"),
                title = json.optString("title"),
                author = json.optString("author"),
                description = json.optString("description"),
                coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
                episodes = episodes,
                fetchedAt = json.optLong("fetchedAt", 0L),
            )
        }
        return FeedLibrary(feeds = feeds, heard = marks(root.optJSONObject("heard")), progress = marks(root.optJSONObject("progress")))
    }

    private fun marks(json: JSONObject?): Map<String, Long> {
        if (json == null) return emptyMap()
        val out = mutableMapOf<String, Long>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            out[key] = json.optLong(key, 0L)
        }
        return out
    }
}

/**
 * A feed's id: sixteen hex characters of its address's SHA-1.
 *
 * Derived rather than counted, so a feed keeps its id when it is fetched again, and short enough
 * to sit inside a queue's track key without crowding it.
 */
internal fun feedIdOf(feedUrl: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(feedUrl.trim().toByteArray())
    return digest.take(8).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}
