package khaled.hassan.tune13.podcasts

import khaled.hassan.tune13.data.podcasts.PodcastSearch
import khaled.hassan.tune13.data.podcasts.PodcastShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The directories' half of the search, on plain strings: what a row needs before it is worth
 * showing, how two sources become one list, and which address an Apple link names. Every body
 * below is the shape the real answers came back in, Arabic included.
 */
class PodcastSearchTest {

    @Test
    fun `shows keep their feed and drop the rows that have none`() {
        val body = """
            {"resultCount":3,"results":[
              {"wrapperType":"track","kind":"podcast","collectionId":1847596356,
               "artistName":"Global Digital Media","collectionName":"El Daheeh - الدحيح",
               "feedUrl":"https://feeds.simplecast.com/97g_Tzxn","trackCount":214,
               "artworkUrl600":"https://is1-ssl.mzstatic.com/image/thumb/a/600x600bb.jpg"},
              {"wrapperType":"track","kind":"podcast","collectionName":"No address","artistName":"Nobody"},
              {"wrapperType":"track","kind":"podcast","collectionName":"","feedUrl":"https://example.com/feed"}
            ]}
        """.trimIndent()

        val shows = PodcastSearch.parseShows(body)

        assertEquals(1, shows.size)
        val show = shows.first()
        assertEquals("El Daheeh - الدحيح", show.title)
        assertEquals("https://feeds.simplecast.com/97g_Tzxn", show.feedUrl)
        assertEquals("Global Digital Media", show.author)
        assertEquals(214, show.episodeCount)
        assertEquals("1847596356", show.id)
        assertTrue(PodcastSearch.subscribable(show.feedUrl))
    }

    @Test
    fun `an episode keeps the feed of its show, which is what makes an author findable`() {
        val body = """
            {"resultCount":2,"results":[
              {"wrapperType":"podcastEpisode","kind":"podcast-episode","trackId":1000699999,
               "trackName":"فتوة العطوف","collectionName":"الأعمال الكاملة لـ نجيب محفوظ",
               "feedUrl":"https://feeds.simplecast.com/8ZBlTdsD","trackTimeMillis":1845000,
               "releaseDate":"2024-05-01T07:00:00Z",
               "artworkUrl160":"https://is1-ssl.mzstatic.com/image/thumb/b/160x160bb.jpg"},
              {"wrapperType":"podcastEpisode","kind":"podcast-episode","trackName":"No feed"},
              {"wrapperType":"podcastEpisode","kind":"podcast-episode","trackName":"","feedUrl":"https://example.com/f"},
              {"wrapperType":"track","kind":"podcast","trackName":"A show, not an episode","feedUrl":"https://example.com/show"}
            ]}
        """.trimIndent()

        val episodes = PodcastSearch.parseEpisodes(body)

        assertEquals(1, episodes.size)
        val hit = episodes.first()
        assertEquals("فتوة العطوف", hit.title)
        assertEquals("الأعمال الكاملة لـ نجيب محفوظ", hit.show)
        assertEquals("https://feeds.simplecast.com/8ZBlTdsD", hit.feedUrl)
        assertEquals(1845, hit.durationSec)
        assertEquals(1714546800000L, hit.publishedAt)
    }

    @Test
    fun `a show both sources found is one row, and it outranks a show only one found`() {
        val apple = listOf(
            show("https://example.com/only-apple", "Only Apple"),
            show("https://example.com/both", "Both"),
        )
        val second = listOf(
            show("https://example.com/both", "Both"),
            show("https://example.com/only-second", "Only Second"),
        )

        val merged = PodcastSearch.mergeShows(apple, second)

        assertEquals(3, merged.size)
        assertEquals("Both", merged.first().title)
        assertEquals(setOf("https://example.com/only-apple", "https://example.com/only-second"),
            merged.drop(1).map { it.feedUrl }.toSet())
        // The feed is the identity: one show listed twice is one row.
        assertEquals(3, merged.map { it.feedUrl }.distinct().size)
    }

    @Test
    fun `the second source's first place sits between the first source's first and second`() {
        val first = (1..3).map { show("https://example.com/a$it", "A$it") }
        val second = listOf(show("https://example.com/b1", "B1"))

        val merged = PodcastSearch.mergeShows(first, second)

        assertEquals(listOf("A1", "B1", "A2", "A3"), merged.map { it.title })
    }

    @Test
    fun `a chart row is read with its id, since a chart lists ids and not addresses`() {
        val body = """
            {"feed":{"entry":[
              {"im:name":{"label":"El Daheeh - الدحيح"},
               "im:image":[{"label":"https://is1-ssl.mzstatic.com/image/thumb/a/55x55bb.jpg"},
                           {"label":"https://is1-ssl.mzstatic.com/image/thumb/a/170x170bb.jpg"}],
               "im:artist":{"label":"Global Digital Media"},
               "id":{"label":"https://podcasts.apple.com/eg/podcast/id1847596356","attributes":{"im:id":"1847596356"}}}
            ]}}
        """.trimIndent()

        val chart = PodcastSearch.parseChart(body)

        assertEquals(1, chart.size)
        assertEquals("El Daheeh - الدحيح", chart.first().title)
        assertEquals("1847596356", chart.first().id)
        assertEquals("", chart.first().feedUrl)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/a/170x170bb.jpg", chart.first().coverUrl)
    }

    @Test
    fun `an Arabic term is asked for as it was typed, and the country is in the address`() {
        val url = PodcastSearch.showsUrl("الدحيح", "EG")

        assertTrue(url.startsWith("https://itunes.apple.com/search?"))
        assertTrue(url.contains("media=podcast"))
        assertTrue(url.contains("entity=podcast"))
        assertTrue(url.contains("country=eg"))
        // Percent-encoded UTF-8, not a transliteration and not a plus for the spaces.
        assertTrue(url.contains("term=%D8%A7%D9%84%D8%AF%D8%AD%D9%8A%D8%AD"))
        assertTrue(!url.contains("+"))
        assertTrue(PodcastSearch.episodesUrl("نجيب محفوظ").contains("entity=podcastEpisode"))
    }

    @Test
    fun `an Apple link names the show inside it`() {
        assertEquals(
            "1847596356",
            PodcastSearch.appleId("https://podcasts.apple.com/eg/podcast/el-daheeh-%D8%A7%D9%84%D8%AF%D8%AD%D9%8A%D8%AD/id1847596356?uo=4"),
        )
        assertEquals("1847596356", PodcastSearch.appleId("https://itunes.apple.com/us/podcast/name/id1847596356?mt=2"))
        assertEquals("1847596356", PodcastSearch.appleId("1847596356"))
        assertNull(PodcastSearch.appleId("https://feeds.simplecast.com/97g_Tzxn"))
        assertNull(PodcastSearch.appleId(""))
    }

    @Test
    fun `an answer is kept for a day and then asked for again`() {
        val cache = PodcastSearch.BodyCache(ttlMs = 1000L)
        cache.put("https://example.com/a", "body", now = 0L)

        assertEquals("body", cache.get("https://example.com/a", now = 500L))
        assertNull(cache.get("https://example.com/a", now = 1001L))
        assertNull(cache.get("https://example.com/other", now = 500L))
    }

    @Test
    fun `one feed written two ways is one show`() {
        val asHttp = show("http://example.com/feed/", "Same Show")
        val asHttps = show("https://example.com/feed", "Same Show")

        val merged = PodcastSearch.mergeShows(listOf(asHttp), listOf(asHttps))

        assertEquals(1, merged.size)
        assertEquals(PodcastSearch.key(asHttp), PodcastSearch.key(asHttps))
    }

    @Test
    fun `a chart row without an id is dropped, since it cannot be opened`() {
        val body = """
            {"feed":{"entry":[
              {"im:name":{"label":"No id"},"im:artist":{"label":"Nobody"}},
              {"im:name":{"label":"Has id"},"id":{"attributes":{"im:id":"1847596356"}}}
            ]}}
        """.trimIndent()

        val chart = PodcastSearch.parseChart(body)

        assertEquals(1, chart.size)
        assertEquals("Has id", chart.first().title)
    }

    @Test
    fun `an error page served with a 200 is not an empty answer`() {
        assertTrue(PodcastSearch.isJsonObject("""{"resultCount":0,"results":[]}"""))
        assertFalse(PodcastSearch.isJsonObject("<html><body>Access denied</body></html>"))
        assertFalse(PodcastSearch.isJsonObject(""))
        assertFalse(PodcastSearch.isJsonObject("""{"resultCount":0,"resu"""))
    }

    @Test
    fun `a phone with no country asks the American store`() {
        assertEquals("eg", PodcastSearch.countryOf(Locale.forLanguageTag("ar-EG")))
        assertEquals("us", PodcastSearch.countryOf(Locale.forLanguageTag("ar")))
        assertEquals("us", PodcastSearch.countryOf(Locale.ROOT))
    }

    private fun show(feedUrl: String, title: String) = PodcastShow(id = "", feedUrl = feedUrl, title = title)
}
