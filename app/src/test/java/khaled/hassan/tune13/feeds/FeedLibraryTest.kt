package khaled.hassan.tune13.feeds

import khaled.hassan.tune13.data.feeds.Feed
import khaled.hassan.tune13.data.feeds.FeedEpisode
import khaled.hassan.tune13.data.feeds.FeedLibrary
import khaled.hassan.tune13.data.feeds.FeedStore
import khaled.hassan.tune13.data.feeds.feedIdOf
import khaled.hassan.tune13.data.feeds.reachedTheEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules the listener's own library follows: subscribing twice is one feed, what is unheard is
 * counted honestly, and unsubscribing takes its marks with it.
 *
 * All of this is pure - the same functions the store writes its file through - because the part
 * that can go wrong is the bookkeeping, not the preferences file it lands in.
 */
class FeedLibraryTest {

    private fun episode(name: String, seconds: Int? = 600) = FeedEpisode(
        url = "https://cdn.example.com/$name.mp3",
        title = name,
        durationSec = seconds,
        publishedAt = 1_700_000_000_000,
    )

    private fun feed(url: String, title: String, author: String = "", vararg episodes: FeedEpisode) = Feed(
        feedUrl = url,
        title = title,
        author = author,
        episodes = episodes.toList(),
        fetchedAt = 1_700_000_000_000,
    )

    private val one = feed("https://example.com/one.xml", "One", "Hana", episode("a"), episode("b"))
    private val two = feed("https://example.com/two.xml", "Two", "Omar", episode("c"))

    @Test
    fun `subscribing twice keeps one copy of the feed`() {
        val library = FeedLibrary().with(one).with(one)
        assertEquals(1, library.feeds.size)
        assertEquals("One", library.feeds.first().title)
    }

    @Test
    fun `a subscribed feed is found by its address and by its id`() {
        val library = FeedLibrary().with(one)
        assertEquals("One", library.feedAt("https://example.com/one.xml")?.title)
        assertEquals("One", library.feed(one.id)?.title)
        assertTrue(library.isHeard(episode("a").url).not())
    }

    @Test
    fun `what is unheard is what has not been played`() {
        val library = FeedLibrary().with(one)
        assertEquals(2, library.unheard(one))
        val afterOne = library.heard(one.episodes[0].url, 1L)
        assertEquals(1, afterOne.unheard(one))
        // The mark belongs to the episode's own address, not to the feed it was found in.
        assertEquals(0, afterOne.unheard(one.copy(title = "One, again", episodes = listOf(one.episodes[0]))))
    }

    @Test
    fun `an episode is found across the feeds that hold it`() {
        val library = FeedLibrary().with(one).with(two)
        val found = library.episode("https://cdn.example.com/c.mp3")
        assertEquals("Two", found?.first?.title)
        assertEquals("c", found?.second?.title)
        assertNull(library.episode("https://cdn.example.com/nope.mp3"))
    }

    @Test
    fun `unsubscribing takes the feed and its marks with it`() {
        val library = FeedLibrary()
            .with(one)
            .with(two)
            .heard(one.episodes[0].url, 1L)
            .stoppedAt(one.episodes[0].url, 30_000L)
            .heard(two.episodes[0].url, 1L)

        val after = library.without(one.id)

        assertEquals(1, after.feeds.size)
        assertEquals("Two", after.feeds.first().title)
        // Its episodes' marks are gone, not left behind to be counted against a feed nobody has.
        assertFalse(after.isHeard(one.episodes[0].url))
        assertEquals(0L, after.progress[one.episodes[0].url] ?: 0L)
        // The other feed's marks are untouched.
        assertTrue(after.isHeard(two.episodes[0].url))
        assertNull(after.episode(one.episodes[0].url))
    }

    @Test
    fun `unsubscribing something that is not there changes nothing`() {
        val library = FeedLibrary().with(one)
        assertTrue(library.without("nothing") === library)
    }

    @Test
    fun `a search finds a feed by its title, author or description`() {
        val library = FeedLibrary().with(one).with(two)
        assertEquals(listOf("Two"), library.matching("omar").map { it.title })
        assertEquals(listOf("One"), library.matching("hana").map { it.title })
        assertTrue(library.matching("nothing at all").isEmpty())
        assertTrue(library.matching("  ").isEmpty())
    }

    @Test
    fun `what was subscribed survives being written and read back`() {
        val library = FeedLibrary()
            .with(one)
            .with(two)
            .heard(one.episodes[0].url, 1L)
            .stoppedAt(one.episodes[0].url, 42_000L)

        val restored = FeedStore.decode(FeedStore.encode(library))

        assertEquals(2, restored.feeds.size)
        val again = restored.feedAt("https://example.com/one.xml")!!
        assertEquals("One", again.title)
        assertEquals("Hana", again.author)
        assertEquals(2, again.episodes.size)
        assertEquals(600, again.episodes[0].durationSec)
        assertEquals(1_700_000_000_000, again.episodes[0].publishedAt)
        assertTrue(restored.isHeard(one.episodes[0].url))
        assertEquals(42_000L, restored.progress[one.episodes[0].url])
    }

    @Test
    fun `a refreshed feed keeps what was heard and where it stopped`() {
        val library = FeedLibrary()
            .with(one)
            .heard(one.episodes[0].url, 1L)
            .stoppedAt(one.episodes[0].url, 90_000L)

        // What opening the page again does: the same feed, freshly fetched, with a new episode.
        val refreshed = one.copy(
            episodes = listOf(episode("d")) + one.episodes,
            fetchedAt = 1_800_000_000_000,
        )
        val after = library.with(refreshed)

        assertEquals(1, after.feeds.size)
        assertEquals(3, after.feeds.first().episodes.size)
        assertEquals(1_800_000_000_000, after.feeds.first().fetchedAt)
        // The marks belong to episodes, not to the copy of the feed that listed them.
        assertTrue(after.isHeard(one.episodes[0].url))
        assertEquals(90_000L, after.progress[one.episodes[0].url])
        // The episode that arrived with the refresh has not been heard.
        assertEquals(2, after.unheard(after.feeds.first()))
    }

    @Test
    fun `an episode the feed gives no length for still clears from the badge once it is played through`() {
        // Most podcasts state no duration at all, so the only length there is is the decoder's.
        val unknown = feed(
            "https://example.com/three.xml",
            "Three",
            "Hana",
            episode("x", seconds = null),
            episode("y", seconds = null),
        )
        val library = FeedLibrary().with(unknown)
        assertEquals(2, library.unheard(unknown))

        // What the player's sampler reports: ten minutes decoded, ten minutes played.
        assertTrue(reachedTheEnd(599_000L, 600_000L))
        assertTrue(reachedTheEnd(600_000L, 600_000L))
        assertFalse("a third of the way in is not the end", reachedTheEnd(200_000L, 600_000L))
        assertFalse("an unknown length claims nothing", reachedTheEnd(600_000L, 0L))

        val after = library.heard(unknown.episodes[0].url, 1L)
        assertEquals(1, after.unheard(unknown))
    }

    @Test
    fun `an episode paused halfway still clears from the badge when it is finished`() {
        // A pause in the middle is what the sampler could not survive: it counts the seconds spent
        // and resets them on every pause, so a listener who comes back tomorrow starts again at
        // zero. The player's position does not reset, and that is what these ticks carry.
        val paused = feed("https://example.com/four.xml", "Four", "Hana", episode("p", seconds = null))
        val url = paused.episodes[0].url
        var library = FeedLibrary().with(paused)

        // First sitting: ten minutes in, then a pause.
        library = library.tick(url, 600_000L, 3_600_000L, 1L)
        assertFalse(library.isHeard(url))
        assertEquals(600_000L, library.progress[url])

        // Second sitting: resumed where it stopped, not at the beginning.
        library = library.tick(url, 602_000L, 3_600_000L, 2L)
        assertFalse("ten minutes into an hour is not the end", library.isHeard(url))

        library = library.tick(url, 3_597_000L, 3_600_000L, 3L)
        assertTrue("the position, not the seconds spent, says heard", library.isHeard(url))
        assertEquals(0, library.unheard(paused))
    }

    @Test
    fun `with no length from the decoder the feed's own stands in`() {
        val library = FeedLibrary().with(one)
        val url = one.episodes[0].url
        assertFalse(library.tick(url, 300_000L, 0L, 1L).isHeard(url))
        assertTrue(library.tick(url, 598_000L, 0L, 2L).isHeard(url))
    }

    @Test
    fun `a feed keeps the id its address gives it`() {
        assertEquals(feedIdOf("https://example.com/one.xml"), feedIdOf(" https://example.com/one.xml "))
        assertNotEquals(feedIdOf("https://example.com/one.xml"), feedIdOf("https://example.com/two.xml"))
        assertEquals(16, feedIdOf("https://example.com/one.xml").length)
    }
}
