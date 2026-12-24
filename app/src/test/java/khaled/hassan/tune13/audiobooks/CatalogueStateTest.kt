package khaled.hassan.tune13.audiobooks

import androidx.compose.runtime.saveable.SaverScope
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import khaled.hassan.tune13.data.podcasts.KnownShow
import khaled.hassan.tune13.data.podcasts.PodcastEpisodeHit
import khaled.hassan.tune13.data.podcasts.PodcastShow
import khaled.hassan.tune13.ui.screens.BooksAnswer
import khaled.hassan.tune13.ui.screens.CatalogueState
import khaled.hassan.tune13.ui.screens.PodcastsAnswer
import khaled.hassan.tune13.ui.screens.catalogueStateSaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules the books catalogue's state is kept by.
 *
 * The bug behind these: the catalogue's search lived inside the catalogue, so a show opened from a
 * result replaced the screen that search was on, and Back came back to an empty box. The state is
 * held one level up now - that part is a wiring change no unit test here can prove - and what is
 * tested is what the held state promises: an answer belongs to the term it answers, a retry is a
 * new question even for the same words, and a page that arrives after the box has moved on is
 * dropped rather than written over the term now on screen.
 */
class CatalogueStateTest {

    private val show = PodcastShow(
        id = "1",
        feedUrl = "https://feeds.example.com/thaqa",
        title = "بكل ثقة",
        author = "Asharq Podcasts",
        coverUrl = "https://img.example.com/thaqa.jpg",
        episodeCount = 49,
    )

    private fun book() = AudiobookSummary(
        id = "book-1",
        title = "A Book",
        author = "An Author",
        runtime = "1:00:00",
    )

    @Test
    fun `a page that arrives after the box moved on is dropped, not written over the term on screen`() {
        val state = CatalogueState()
        state.query = "ثقة"
        state.answerBooks(BooksAnswer(term = "ثقة", retry = 0, books = listOf(book()), hasMore = true))

        // He types the next word while a further page of the old term is still on its way.
        state.query = "بودكاست"
        state.answerBooks(BooksAnswer(term = "ثقة", retry = 0, books = emptyList(), hasMore = false))

        // The old term's answer is the one that asked for it and it is still what it was.
        assertEquals(1, state.booksFor("ثقة")?.books?.size)
        assertTrue(state.booksFor("ثقة")?.hasMore == true)
        // And the new question is not answered with the old term's page.
        assertNull(state.booksFor("بودكاست"))
    }

    @Test
    fun `an answer for the term on screen is written`() {
        val state = CatalogueState()
        state.query = "ثقة"
        state.answerPodcasts(PodcastsAnswer(term = "ثقة", retry = 0, shows = listOf(show)))

        assertEquals(listOf(show), state.podcastsFor("ثقة")?.shows)
    }

    @Test
    fun `a new question shows none of the last one's rows`() {
        val state = CatalogueState()
        state.query = "ثقة"
        state.answerPodcasts(PodcastsAnswer(term = "ثقة", retry = 0, shows = listOf(show)))
        state.answerBooks(BooksAnswer(term = "ثقة", retry = 0, books = listOf(book())))

        state.query = "بودكاست"

        assertNull(state.podcastsFor("بودكاست"))
        assertNull(state.booksFor("بودكاست"))
        // The old answer is not thrown away either: back on that term it is there, unasked.
        assertEquals(listOf(show), state.podcastsFor("ثقة")?.shows)
    }

    @Test
    fun `a retry is a new question even for the same words`() {
        val state = CatalogueState()
        state.query = "ثقة"
        state.answerBooks(BooksAnswer(term = "ثقة", retry = 0, failed = true))

        assertTrue("the answer on hand answers this ask", state.booksAnswered("ثقة", 0))

        // Try again: the same words, asked again. The failed answer must not stand in for it, or
        // the tap is swallowed and nothing is ever asked.
        state.booksRetry += 1
        assertFalse(state.booksAnswered("ثقة", state.booksRetry))
    }

    @Test
    fun `retrying the podcasts keeps the books that already arrived`() {
        val state = CatalogueState()
        state.query = "ثقة"
        state.answerBooks(BooksAnswer(term = "ثقة", retry = 0, books = listOf(book())))
        state.answerPodcasts(PodcastsAnswer(term = "ثقة", retry = 0, failed = true))

        state.podcastsRetry += 1

        assertEquals(1, state.booksFor("ثقة")?.books?.size)
        // And the archive is not asked again for something it already answered.
        assertEquals(0, state.booksRetry)
        assertTrue(state.podcastsAnswered("ثقة", 0))
        assertFalse(state.podcastsAnswered("ثقة", state.podcastsRetry))
    }

    @Test
    fun `the box survives the activity being rebuilt and the answers do not`() {
        val state = CatalogueState().apply {
            query = "ثقة"
            answerPodcasts(PodcastsAnswer(term = "ثقة", retry = 0, shows = listOf(show)))
        }

        val saved = with(catalogueStateSaver) { SaverScope { true }.save(state) }
        val restored = catalogueStateSaver.restore(saved!!)

        assertEquals("ثقة", restored?.query)
        assertNull("an answer is asked for again rather than carried through a rebuild", restored?.podcasts)
    }

    @Test
    fun `a search row becomes the heading of its page with nothing invented`() {
        val known = KnownShow.of(show)

        assertEquals("بكل ثقة", known.title)
        assertEquals("Asharq Podcasts", known.author)
        assertEquals("https://img.example.com/thaqa.jpg", known.coverUrl)
        assertEquals(49, known.episodeCount)
        assertNull(known.episode)

        // A row that does not say how many episodes there are does not get a number from nowhere.
        assertEquals(0, KnownShow.of(show.copy(episodeCount = 0)).episodeCount)
    }

    @Test
    fun `an episode row opens its show with that one episode in hand`() {
        val hit = PodcastEpisodeHit(
            id = "42",
            title = "تعلم أن تقول لا",
            show = "بكل ثقة",
            feedUrl = "https://feeds.example.com/thaqa",
            coverUrl = "https://img.example.com/thaqa.jpg",
            publishedAt = 1_700_000_000_000L,
            durationSec = 551,
        )

        val known = KnownShow.of(hit)

        assertEquals("بكل ثقة", known.title)
        assertEquals(hit, known.episode)
        assertEquals(0, known.episodeCount)
    }
}
