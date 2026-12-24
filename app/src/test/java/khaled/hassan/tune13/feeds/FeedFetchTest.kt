package khaled.hassan.tune13.feeds

import khaled.hassan.tune13.data.feeds.FeedFetch
import khaled.hassan.tune13.data.feeds.FeedLookup
import khaled.hassan.tune13.data.feeds.FeedXml
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The door that turns a pasted address into a feed.
 *
 * Two halves, both of them the kind that fails quietly when it is wrong: what the parser makes of
 * the XML publishers actually ship, and what the lookup does with an address - a feed, a website
 * that declares one, and a website that declares none. The second half runs against a real HTTP
 * server, because the interesting bugs are in what comes back, not in a fake's assumptions.
 */
class FeedFetchTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val rss = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
          <channel>
            <title>The Long Listen</title>
            <link>https://example.com/show</link>
            <description>&lt;p&gt;A show about &lt;b&gt;long things&lt;/b&gt;.&lt;/p&gt;</description>
            <itunes:author>Hana Saleh</itunes:author>
            <itunes:image href="https://example.com/cover.jpg"/>
            <item>
              <title>Episode one</title>
              <enclosure url="https://cdn.example.com/one.mp3" type="audio/mpeg" length="1"/>
              <itunes:duration>1:02:03</itunes:duration>
              <pubDate>Tue, 03 Jun 2025 10:00:00 +0000</pubDate>
              <description>First of the two.</description>
            </item>
            <item>
              <title>Episode two</title>
              <enclosure url="https://cdn.example.com/two.mp3" type="audio/mpeg" length="1"/>
              <itunes:duration>62:03</itunes:duration>
              <pubDate>Tue, 10 Jun 2025 10:00:00 +0000</pubDate>
              <description>Second of the two.</description>
            </item>
            <item>
              <title>No audio here</title>
              <pubDate>Tue, 17 Jun 2025 10:00:00 +0000</pubDate>
            </item>
          </channel>
        </rss>
    """.trimIndent()

    private val atom = """
        <?xml version="1.0" encoding="utf-8"?>
        <feed xmlns="http://www.w3.org/2005/Atom">
          <title>Quiet Lectures</title>
          <subtitle>Lectures, quietly.</subtitle>
          <icon>https://example.com/atom.png</icon>
          <author><name>Omar Fathy</name></author>
          <entry>
            <title>On beginnings</title>
            <id>tag:example.com,2025:1</id>
            <published>2025-05-01T08:00:00Z</published>
            <summary>The first lecture.</summary>
            <link rel="enclosure" type="audio/mpeg" href="https://cdn.example.com/atom-one.mp3"/>
          </entry>
        </feed>
    """.trimIndent()

    @Test
    fun `rss keeps the channel's title author and cover`() {
        val feed = FeedXml.parse(rss, "https://example.com/feed.xml")!!
        assertEquals("The Long Listen", feed.title)
        assertEquals("Hana Saleh", feed.author)
        assertEquals("https://example.com/cover.jpg", feed.coverUrl)
        assertEquals("https://example.com/show", feed.siteUrl)
        // The description arrives as HTML and is shown as text.
        assertFalse(feed.description.contains("<"))
        assertTrue(feed.description.contains("long things"))
    }

    @Test
    fun `rss keeps only the episodes that have audio, newest first`() {
        val feed = FeedXml.parse(rss, "https://example.com/feed.xml")!!
        assertEquals(2, feed.episodes.size)
        assertEquals("Episode two", feed.episodes[0].title)
        assertEquals("https://cdn.example.com/two.mp3", feed.episodes[0].url)
        assertEquals("Episode one", feed.episodes[1].title)
    }

    @Test
    fun `durations come in the three shapes feeds use`() {
        assertEquals(3723, FeedXml.duration("1:02:03"))
        assertEquals(3723, FeedXml.duration("62:03"))
        assertEquals(3723, FeedXml.duration("3723"))
        assertEquals(3723, FeedXml.duration("3723.4"))
        assertNull(FeedXml.duration(""))
        assertNull(FeedXml.duration("soon"))
    }

    @Test
    fun `dates are read from rss and atom shapes`() {
        assertEquals(1748944800000L, FeedXml.date("Tue, 03 Jun 2025 10:00:00 +0000"))
        assertEquals(1746086400000L, FeedXml.date("2025-05-01T08:00:00Z"))
        assertEquals(0L, FeedXml.date("sometime last week"))
    }

    @Test
    fun `atom keeps its title author cover and enclosure`() {
        val feed = FeedXml.parse(atom, "https://example.com/atom.xml")!!
        assertEquals("Quiet Lectures", feed.title)
        assertEquals("Omar Fathy", feed.author)
        assertEquals("https://example.com/atom.png", feed.coverUrl)
        assertEquals(1, feed.episodes.size)
        assertEquals("https://cdn.example.com/atom-one.mp3", feed.episodes[0].url)
        assertEquals("On beginnings", feed.episodes[0].title)
    }

    @Test
    fun `something that is not a feed is not read as one`() {
        assertNull(FeedXml.parse("<html><body><p>hi</p></body></html>", "https://example.com/"))
        assertNull(FeedXml.parse("", "https://example.com/"))
    }

    @Test
    fun `a feed that arrives in many chunks is read whole`() {
        // A real podcast feed is megabytes and arrives as dozens of chunks. Reading only the
        // first one leaves the parser half a document, which is how a perfectly good Simplecast
        // feed answered "that address isn't a feed" in 1.16.0.
        val padding = "x".repeat(12_000)
        val long = rss.replace("</channel>", "<copyright>" + padding + "</copyright></channel>")
        assertTrue(long.length > 8_192)
        server.enqueue(MockResponse().setChunkedBody(long, 1_024))

        val result = runBlocking { FeedFetch.resolve(server.url("/feed").toString()) }

        val found = result as FeedLookup.Found
        assertEquals("The Long Listen", found.feed.title)
        assertTrue(found.feed.episodes.isNotEmpty())
    }

    @Test
    fun `a feed that never ends is refused at the size limit`() {
        // A chunked answer declares no length, so the limit has to hold while reading. A server
        // that keeps talking must not be able to fill memory with a "feed".
        val padding = "x".repeat(9_000_000)
        server.enqueue(MockResponse().setChunkedBody(rss.replace("</channel>", "<copyright>" + padding + "</copyright></channel>"), 64 * 1_024))

        val result = runBlocking { FeedFetch.resolve(server.url("/feed").toString()) }

        assertTrue(result is FeedLookup.Unreachable)
    }

    @Test
    fun `a page that declares its feed is followed to it`() {
        val html = """
            <html><head>
              <link rel="alternate" type="application/rss+xml" href="/feed.xml">
              <link rel="stylesheet" href="/style.css">
            </head><body>hi</body></html>
        """.trimIndent()
        assertEquals(listOf("https://example.com/feed.xml"), FeedFetch.feedCandidates(html, "https://example.com/show"))
    }

    @Test
    fun `a page with no declared feed offers nothing`() {
        val html = "<html><head><title>x</title></head><body><a href=\"/about\">about</a></body></html>"
        assertTrue(FeedFetch.feedCandidates(html, "https://example.com/").isEmpty())
    }

    @Test
    fun `a bare address gains its scheme and nonsense is refused`() {
        assertEquals("https://example.com/feed.xml", FeedFetch.normalize("example.com/feed.xml"))
        assertEquals("https://example.com/feed", FeedFetch.normalize(" feed://example.com/feed "))
        assertNull(FeedFetch.normalize("not a link at all"))
        assertNull(FeedFetch.normalize(""))
    }

    @Test
    fun `a pasted feed address is read without anything being stored`() = runBlocking {
        server.enqueue(MockResponse().setBody(rss).setHeader("Content-Type", "application/rss+xml"))
        val result = FeedFetch.resolve(server.url("/feed.xml").toString(), OkHttpClient())
        assertTrue(result is FeedLookup.Found)
        val feed = (result as FeedLookup.Found).feed
        assertEquals("The Long Listen", feed.title)
        assertEquals(2, feed.episodes.size)
    }

    @Test
    fun `a website's declared feed is found and read`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("<html><head><link rel=\"alternate\" type=\"application/rss+xml\" href=\"/feed.xml\"></head><body></body></html>")
                .setHeader("Content-Type", "text/html"),
        )
        server.enqueue(MockResponse().setBody(rss).setHeader("Content-Type", "application/rss+xml"))
        val result = FeedFetch.resolve(server.url("/show").toString(), OkHttpClient())
        assertTrue(result is FeedLookup.Found)
        assertEquals("The Long Listen", (result as FeedLookup.Found).feed.title)
    }

    @Test
    fun `a website with no feed says so instead of failing silently`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html><head></head><body>nothing</body></html>").setHeader("Content-Type", "text/html"))
        val result = FeedFetch.resolve(server.url("/show").toString(), OkHttpClient())
        assertTrue(result is FeedLookup.NoFeed)
    }

    @Test
    fun `an address that answers with something else is not a feed`() = runBlocking {
        server.enqueue(MockResponse().setBody("{\"not\":\"a feed\"}").setHeader("Content-Type", "application/json"))
        val result = FeedFetch.resolve(server.url("/feed.json").toString(), OkHttpClient())
        // JSON is not XML this app can read as a feed, and a page with no link is a page with no feed.
        assertTrue(result is FeedLookup.NoFeed)
    }

    @Test
    fun `a feed that will not parse is reported rather than dropped`() = runBlocking {
        server.enqueue(MockResponse().setBody("<rss><channel><title>Broken").setHeader("Content-Type", "application/rss+xml"))
        val result = FeedFetch.resolve(server.url("/feed.xml").toString(), OkHttpClient())
        assertTrue(result is FeedLookup.Unreadable)
    }

    @Test
    fun `an address nothing answers is unreachable`() = runBlocking {
        val url = server.url("/feed.xml").toString()
        server.shutdown()
        val result = FeedFetch.resolve(url, OkHttpClient())
        assertTrue(result is FeedLookup.Unreachable)
    }
}
