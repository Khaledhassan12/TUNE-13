/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.podcasts

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * The directories, asked.
 *
 * Everything a search needs is asked at once and answered as one: the shows Apple lists, the
 * episodes Apple lists, and the shows the second source lists. A source that fails is not a
 * failed search - the other answers are shown, and the page only says something is missing when
 * nothing at all came back.
 *
 * No key, no account, no payment: the addresses are in [PodcastSearch], and every one of them was
 * asked with an ordinary GET. The answers are kept for a day in [PodcastSearch.BodyCache], so
 * typing the same name again costs nothing.
 */
object PodcastDirectory {
    private const val TAG = "Tune 13"

    private val cache = PodcastSearch.BodyCache()

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    /** The storefront this phone belongs to, for the searches and the charts. */
    fun country(locale: Locale = Locale.getDefault()): String = PodcastSearch.countryOf(locale)

    /**
     * Everything the directories have for [term], as one answer.
     *
     * The two show sources are merged into one list, so a show both of them know is one row
     * ranked above a show only one of them knows. Episodes stay their own list: a book or an
     * author name is found there when it is in no show's title, and mixing them into the shows
     * would bury the shows under a season's worth of rows.
     */
    suspend fun search(term: String, country: String = country()): PodcastResults = coroutineScope {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return@coroutineScope PodcastResults()

        val appleShows = async { shows(trimmed, country) }
        val appleEpisodes = async { episodes(trimmed) }
        val directoryShows = async { directory(trimmed) }

        val first = appleShows.await()
        val second = directoryShows.await()
        val found = appleEpisodes.await()

        PodcastResults(
            shows = PodcastSearch.mergeShows(first.orEmpty(), second.orEmpty()),
            episodes = found.orEmpty(),
            incomplete = first == null || second == null || found == null,
        )
    }

    /** Shows Apple lists for [term]; null when the request itself failed. */
    suspend fun shows(term: String, country: String): List<PodcastShow>? =
        body(PodcastSearch.showsUrl(term, country))?.let(PodcastSearch::parseShows)

    /** Episodes Apple lists for [term], each carrying its show's feed; null when the request failed. */
    suspend fun episodes(term: String): List<PodcastEpisodeHit>? =
        body(PodcastSearch.episodesUrl(term))?.let(PodcastSearch::parseEpisodes)

    /** Shows the second source lists for [term]; null when it failed, which is allowed to happen. */
    suspend fun directory(term: String): List<PodcastShow>? =
        body(PodcastSearch.directoryUrl(term))?.let(PodcastSearch::parseShows)

    /**
     * A country's most listened shows, or one of its shelves.
     *
     * The charts are a browse, not a search: they are what the page shows before anything is
     * typed, and they are the only way a listener finds a show whose name he does not know.
     */
    suspend fun chart(country: String, genre: String? = null, limit: Int = 25): List<PodcastShow> =
        body(PodcastSearch.chartUrl(country, limit, genre))?.let(PodcastSearch::parseChart).orEmpty()

    /** The feed behind an Apple show id, which is how a pasted Apple link becomes subscribable. */
    suspend fun feedUrlOf(id: String): String? {
        if (id.isBlank()) return null
        val found = body(PodcastSearch.lookupUrl(id))?.let(PodcastSearch::parseShows) ?: return null
        return found.firstOrNull { PodcastSearch.subscribable(it.feedUrl) }?.feedUrl
    }

    /**
     * One address, asked once a day, and only ever answered with something this app can read.
     *
     * The directory is a public service and a search box is a person typing: a request that is
     * already answered in the cache is not made again, and a request that failed is not retried
     * in a loop. A 429 is logged and treated as a failure like any other, which is what lets the
     * page show the sources that did answer.
     *
     * A 200 carrying an error page, a block page or a truncated answer is a failed source, not an
     * empty one: the caller has to be able to tell the listener that nothing was asked, rather
     * than that nothing matched. Such a body is not kept, because a block page cached for a day
     * would make Try again answer instantly with the same page.
     */
    private suspend fun body(url: String): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache.get(url, now)?.let { return@withContext it }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Tune 13")
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Podcast directory HTTP ${response.code}")
                    null
                } else {
                    response.body?.string()
                        ?.takeIf(PodcastSearch::isJsonObject)
                        ?.also { cache.put(url, it, now) }
                }
            }
        }.onFailure { failure ->
            // A cancelled search is not a failed one: the caller has moved on and wants the cancel.
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            Log.w(TAG, "Podcast directory: ${failure.javaClass.simpleName}")
        }.getOrNull()
    }
}
