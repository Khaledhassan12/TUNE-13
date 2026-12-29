/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.feeds

import khaled.hassan.tune13.data.sources.cleartextPermitted

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import org.jsoup.Jsoup
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.xml.parsers.SAXParserFactory

/**
 * What a pasted address turned out to be.
 *
 * The distinction the page draws is between "there is nothing here to subscribe to" and "we could
 * not get there": the first is a fact about the address, the second is a connection that may work
 * next time. Telling somebody their link is wrong when the network was down is the kind of thing
 * that makes a page feel broken.
 */
sealed interface FeedLookup {
    /** A feed, read and ready to show before anything is stored. */
    data class Found(val feed: Feed) : FeedLookup

    /** A page that declares no feed anywhere. */
    data class NoFeed(val pageUrl: String) : FeedLookup

    /** The address was not a link this app can open at all. */
    data class NotALink(val input: String) : FeedLookup

    /** The address answered, but with something this app could not read as a feed. */
    data class Unreadable(val url: String) : FeedLookup

    /** Nothing answered: the network, the host, or a timeout. */
    data class Unreachable(val url: String) : FeedLookup
}

/**
 * A pasted address, turned into a [Feed] without storing anything.
 *
 * Two shapes of input, one door: an address that already points at a feed is read as one, and an
 * address that points at a website is searched for the feed it declares - a `link` element with
 * `rel="alternate"` and a feed type, which is how a site tells the world where its feed is. When a
 * site declares none, that is said plainly instead of failing quietly, and a page whose feed is
 * only reachable through an ordinary link that looks like one is given that chance too.
 *
 * Nothing here is copied from another app: the flow is the ordinary one - read, discover, parse,
 * show - and the parsing is this app's own.
 */
object FeedFetch {
    /** A page is small; a feed can be large, but not unbounded. */
    private const val MAX_BYTES = 8_000_000L

    /** How much is asked for in one read; the loop below keeps asking until the body ends. */
    private const val CHUNK_BYTES = 64 * 1024L

    /** Feed types a `link` element may declare. */
    private val FEED_TYPES = setOf(
        "application/rss+xml",
        "application/atom+xml",
        "application/rdf+xml",
        "application/xml",
        "text/xml",
        "application/feed+json",
        "application/json",
    )

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // The whole exchange, not just one read: a feed of a couple of megabytes has to
            // arrive before this runs out, and at 30s that asked for a faster server than a
            // podcast feed on a slow connection gives. A stalled server is still caught by the
            // connect and read timeouts above, which bound each step rather than the total.
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /**
     * The address [input] names, as something openable: a bare `example.com/feed` gains its
     * scheme, `feed://` is the `https://` it always meant, and anything that is not a link at all
     * comes back null.
     */
    fun normalize(input: String): String? {
        var value = input.trim().trim('"', '\'', '<', '>').trim()
        if (value.isEmpty()) return null
        if (value.startsWith("feed://", ignoreCase = true)) value = "https://" + value.substring("feed://".length)
        if (value.startsWith("podcast://", ignoreCase = true)) value = "https://" + value.substring("podcast://".length)
        if (!value.contains("://")) {
            // A bare host or host/path is what a person types; it is not a relative path.
            if (value.startsWith("/") || value.startsWith(".")) return null
            value = "https://$value"
        }
        val url = value.toHttpUrlOrNull() ?: return null
        if (url.scheme != "http" && url.scheme != "https") return null
        if (url.host.isBlank() || '.' !in url.host && url.host != "localhost") return null
        return url.toString()
    }

    /** Reads [input] and everything it points at, without keeping any of it. */
    suspend fun resolve(input: String, http: OkHttpClient = client): FeedLookup = withContext(Dispatchers.IO) {
        val url = normalize(input) ?: return@withContext FeedLookup.NotALink(input)
        val page = fetch(http, url) ?: return@withContext FeedLookup.Unreachable(url)

        if (looksLikeFeed(page.contentType, page.body)) {
            val feed = FeedXml.parse(page.body, url)
            return@withContext if (feed == null) FeedLookup.Unreadable(url) else FeedLookup.Found(feed)
        }

        // Not a feed itself: a website, which may say where its feed is.
        val candidates = feedCandidates(page.body, page.url)
        for (candidate in candidates) {
            val next = fetch(http, candidate) ?: continue
            if (!looksLikeFeed(next.contentType, next.body)) continue
            val feed = FeedXml.parse(next.body, candidate) ?: continue
            return@withContext FeedLookup.Found(feed)
        }
        FeedLookup.NoFeed(page.url)
    }

    /**
     * The addresses [html] declares as feeds, best first: a `link` element that names a feed type,
     * then an ordinary link whose address ends like a feed. Relative addresses are resolved
     * against [baseUrl], since that is where they were found.
     */
    internal fun feedCandidates(html: String, baseUrl: String): List<String> {
        val document = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return emptyList()
        val declared = document.select("link").mapNotNull { element ->
            val rel = element.attr("rel").lowercase(Locale.ROOT)
            if ("alternate" !in rel && "feed" !in rel) return@mapNotNull null
            val type = element.attr("type").lowercase(Locale.ROOT).substringBefore(';').trim()
            val href = element.attr("href")
            if (href.isBlank()) return@mapNotNull null
            // A declared type must be one a feed can be; no type at all is allowed through, since
            // plenty of sites leave it off and the address still says what it is.
            if (type.isNotEmpty() && type !in FEED_TYPES) return@mapNotNull null
            element.absUrl("href").ifBlank { href }
        }
        val hinted = document.select("a[href]").mapNotNull { element ->
            val href = element.attr("href")
            val absolute = element.absUrl("href").ifBlank { href }
            if (absolute.isBlank() || !absolute.startsWith("http", ignoreCase = true)) return@mapNotNull null
            val path = absolute.substringAfter("://", "").substringAfter('/', "").lowercase(Locale.ROOT)
            val looks = path.endsWith(".rss") || path.endsWith(".atom") || path.endsWith(".rdf") ||
                path.endsWith("feed.xml") || path.endsWith("/feed") || path.endsWith("/rss") ||
                path.contains("feed=") || path.contains("/feeds/")
            if (looks) absolute else null
        }
        return (declared + hinted).filter { it.startsWith("http", ignoreCase = true) }.distinct().take(3)
    }

    /** Whether what came back is a feed rather than a page: said by its type, or by its first bytes. */
    internal fun looksLikeFeed(contentType: String?, body: String): Boolean {
        val type = contentType.orEmpty().lowercase(Locale.ROOT)
        if (type.contains("rss") || type.contains("atom") || type.contains("rdf")) return true
        val head = body.trimStart().take(600)
        if (head.isEmpty()) return false
        if (!head.startsWith("<")) return false
        return head.contains("<rss", ignoreCase = true) ||
            head.contains("<feed", ignoreCase = true) ||
            head.contains("<rdf:RDF", ignoreCase = true) ||
            (head.startsWith("<?xml", ignoreCase = true) && (head.contains("<channel", ignoreCase = true) || head.contains("<feed", ignoreCase = true)))
    }

    private class Page(val url: String, val contentType: String?, val body: String)

    private fun fetch(http: OkHttpClient, url: String): Page? {
        val target = url.toHttpUrlOrNull() ?: return null
        val request = Request.Builder()
            .url(target)
            .header("Accept", "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.9, text/html;q=0.8, */*;q=0.5")
            .header("User-Agent", "Tune 13")
            .build()
        return runCatching {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                if (body.contentLength() > MAX_BYTES) return null
                // A chunked answer declares no length at all, so the limit is kept while reading
                // and whatever turns out to be longer is refused: a feed is untrusted input from
                // the internet, and "8 MB" has to hold for one that never says how big it is.
                //
                // The read is a loop because one read is not the whole body: a source hands back
                // at most a buffer-full at a time, and a feed of a couple of megabytes - every
                // real podcast - arrives in dozens of them. Reading once kept the first 8 KB and
                // threw the rest away, which left the parser with half an XML document and the
                // listener with "that address isn't a feed" for a perfectly good feed.
                val buffer = Buffer()
                val source = body.source()
                while (source.read(buffer, CHUNK_BYTES) != -1L) {
                    if (buffer.size > MAX_BYTES) return null
                }
                val text = buffer.readUtf8()
                Page(response.request.url.toString(), response.header("Content-Type"), text)
            }
        }.getOrNull()
    }
}

/**
 * The XML of a feed, read into a [Feed].
 *
 * Written against the three shapes a podcast feed actually arrives in - RSS 2.0, RSS 1.0 (RDF) and
 * Atom - by matching element names without their prefixes, which is what the namespaces are there
 * for: `itunes:duration` and `duration` mean the same thing to a reader.
 *
 * Deliberately forgiving: a feed with an unreadable date, no cover or a missing author still
 * becomes a feed, because those are the fields publishers get wrong most often. Only something
 * that is not a feed at all comes back null.
 */
internal object FeedXml {

    fun parse(xml: String, feedUrl: String): Feed? {
        val handler = Handler()
        val parsed = runCatching {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = false
            factory.isValidating = false
            // No external entities: a feed is untrusted text from the internet, and a parser that
            // fetches what it is told to is a way to make this app read things it should not.
            runCatching {
                factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
                factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            factory.newSAXParser().parse(InputSource(StringReader(xml)), handler)
        }.isSuccess
        if (!parsed) return null

        val episodes = handler.episodes
            // A feed is somebody else's document, and an episode's address is
            // whatever that document says. https always; plain http only where
            // this app already allows it for an address a person typed in -
            // this phone and the local network - so a public episode cannot be
            // fetched in the clear and swapped on the way.
            .filter { it.url.isPlayableFeedUrl() }
            .distinctBy { it.url }
            .sortedWith(compareByDescending<FeedEpisode> { it.publishedAt })
            .take(Feed.MAX_EPISODES)
        val title = handler.title.trim().ifBlank { feedUrl.substringAfterLast('/') }
        if (episodes.isEmpty() && handler.title.isBlank()) return null
        return Feed(
            feedUrl = feedUrl,
            siteUrl = handler.link.trim(),
            title = title,
            author = handler.author.trim(),
            description = plain(handler.description),
            coverUrl = handler.cover?.trim()?.takeIf { it.isPlayableFeedUrl() },
            episodes = episodes,
            fetchedAt = System.currentTimeMillis(),
        )
    }

    /** A feed's HTML description as the page shows it: paragraphs of text, no tags. */
    internal fun plain(html: String): String {
        val text = runCatching { Jsoup.parse(html).text() }.getOrDefault(html)
        val trimmed = text.trim()
        return if (trimmed.length > 600) trimmed.take(600).trimEnd() + "…" else trimmed
    }

    /** Seconds from `"1:02:03"`, `"62:03"`, `"3723"` or `"3723.5"`; null when there is no number. */
    internal fun duration(text: String): Int? {
        val value = text.trim()
        if (value.isEmpty()) return null
        if (':' !in value) return value.toDoubleOrNull()?.takeIf { it > 0 }?.toInt()
        val parts = value.split(':').map { it.trim().toDoubleOrNull() ?: return null }
        if (parts.size > 3) return null
        return parts.fold(0.0) { total, part -> total * 60 + part }.toInt().takeIf { it > 0 }
    }

    /** Epoch milliseconds from an RSS date (`Tue, 03 Jun 2025 10:00:00 +0000`) or an Atom one. */
    internal fun date(text: String): Long {
        val value = text.trim()
        if (value.isEmpty()) return 0L
        runCatching { return OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        runCatching { return OffsetDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        // Feeds written by hand often carry a trailing comment or a stray timezone name.
        val cleaned = value.substringBefore(" (").trim()
        runCatching { return OffsetDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        return 0L
    }

    private class Handler : DefaultHandler() {
        private val names = ArrayDeque<String>()
        private val buffers = ArrayDeque<StringBuilder>()

        var title = ""
        var author = ""
        var description = ""
        var link = ""
        var cover: String? = null
        val episodes = mutableListOf<FeedEpisode>()

        private var item: Item? = null
        private var inImage = false

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            val name = elementName(localName, qName)
            names.addLast(name)
            buffers.addLast(StringBuilder())
            when (name) {
                "item", "entry" -> item = Item()
                "enclosure" -> {
                    val url = attribute(attributes, "url")
                    if (url != null && item != null && item!!.url.isBlank()) item!!.url = url
                }
                "link" -> {
                    val rel = attribute(attributes, "rel")?.lowercase(Locale.ROOT).orEmpty()
                    val href = attribute(attributes, "href")
                    if (href != null) {
                        when {
                            rel == "enclosure" && item != null && item!!.url.isBlank() -> item!!.url = href
                            rel == "self" -> Unit
                            item == null && link.isBlank() && (rel.isEmpty() || rel == "alternate") -> link = href
                        }
                    }
                }
                "image" -> {
                    // `itunes:image href="…"` carries the cover as an attribute; a channel's own
                    // `<image><url>…</url></image>` carries it as a child, handled below.
                    val href = attribute(attributes, "href")
                    if (href != null) {
                        if (cover.isNullOrBlank()) cover = href
                    } else {
                        inImage = true
                    }
                }
                "thumbnail" -> {
                    val href = attribute(attributes, "url") ?: attribute(attributes, "href")
                    if (href != null && cover.isNullOrBlank()) cover = href
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            buffers.lastOrNull()?.appendRange(ch, start, start + length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val name = elementName(localName, qName)
            val value = buffers.removeLastOrNull()?.toString()?.trim().orEmpty()
            names.removeLastOrNull()
            val parent = names.lastOrNull()
            val current = item

            when {
                name == "item" || name == "entry" -> {
                    current?.let { finished ->
                        val url = finished.url.trim()
                        if (url.isNotEmpty()) {
                            episodes += FeedEpisode(
                                url = url,
                                title = finished.title.trim().ifBlank { url.substringAfterLast('/') },
                                durationSec = finished.durationSec,
                                publishedAt = finished.publishedAt,
                                summary = plain(finished.summary),
                            )
                        }
                    }
                    item = null
                }
                current != null && name == "title" -> if (current.title.isBlank()) current.title = value
                current != null && name == "duration" -> if (current.durationSec == null) current.durationSec = duration(value)
                current != null && (name == "pubdate" || name == "published" || name == "updated" || name == "date") ->
                    if (current.publishedAt == 0L) current.publishedAt = date(value)
                current != null && (name == "summary" || name == "description" || name == "content" || name == "subtitle") ->
                    if (current.summary.isBlank()) current.summary = value
                current != null && name == "link" && current.url.isBlank() && value.startsWith("http", ignoreCase = true) ->
                    // RSS's `<link>https://…</link>` is the episode's page, not its audio; it is
                    // only used when the feed never gives an enclosure, which cannot be played
                    // anyway, so it is dropped rather than queued as a broken track.
                    Unit
                inImage && name == "url" -> if (cover.isNullOrBlank()) cover = value
                parent == "image" && name == "url" -> if (cover.isNullOrBlank()) cover = value
                name == "image" -> inImage = false
                parent == "channel" && name == "title" -> if (title.isBlank()) title = value
                parent == "channel" && name == "link" -> if (link.isBlank()) link = value
                parent == "channel" && name == "description" -> if (description.isBlank()) description = value
                parent == "channel" && (name == "managingeditor" || name == "author" || name == "creator" || name == "name" && author.isBlank()) ->
                    if (author.isBlank()) author = value
                parent == "feed" && name == "title" -> if (title.isBlank()) title = value
                parent == "feed" && name == "subtitle" -> if (description.isBlank()) description = value
                parent == "feed" && (name == "icon" || name == "logo") -> if (cover.isNullOrBlank()) cover = value
                parent == "author" && name == "name" -> if (author.isBlank()) author = value
            }
        }

        private fun elementName(localName: String?, qName: String?): String {
            val raw = if (!localName.isNullOrBlank()) localName else qName.orEmpty()
            return raw.substringAfterLast(':').lowercase(Locale.ROOT)
        }

        private fun attribute(attributes: Attributes?, name: String): String? {
            if (attributes == null) return null
            // Prefixes are not resolved here, so match on the tail: `itunes:image` declares `href`
            // exactly as `image` does.
            for (i in 0 until attributes.length) {
                val key = attributes.getQName(i).substringAfterLast(':').lowercase(Locale.ROOT)
                if (key == name) return attributes.getValue(i)
            }
            return null
        }
    }

    private class Item {
        var url = ""
        var title = ""
        var durationSec: Int? = null
        var publishedAt = 0L
        var summary = ""
    }
}

/**
 * Whether an address from a feed may be fetched at all.
 *
 * https is always fine. Plain http is allowed only for the hosts this app
 * already trusts for cleartext - this phone and the local network - because a
 * feed is a third party's document and its episode addresses are under that
 * third party's control: a public http episode would be played through
 * whatever the network handed back.
 */
private fun String.isPlayableFeedUrl(): Boolean = when {
    startsWith("https://", ignoreCase = true) -> true
    startsWith("http://", ignoreCase = true) -> cleartextPermitted(this)
    else -> false
}
