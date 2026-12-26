package khaled.hassan.tune13

import khaled.hassan.tune13.data.model.HomeShelf
import khaled.hassan.tune13.data.model.ShelfItem
import khaled.hassan.tune13.ui.screens.matchesLibraryQuery
import khaled.hassan.tune13.ui.screens.usesShelfPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two rules the shelf page is reached by and searched with: which shelves
 * open it, and which cards survive the search field.
 */
class LibrarySearchTest {

    private fun item(title: String, subtitle: String = "Playlist") = ShelfItem(
        title = title,
        subtitle = subtitle,
        thumbnailUrl = null,
        videoId = null,
        browseId = "VL$title",
    )

    @Test
    fun `playlists and albums open the shelf page`() {
        assertTrue(usesShelfPage(HomeShelf("Playlists", emptyList())))
        assertTrue(usesShelfPage(HomeShelf("Albums", emptyList())))
    }

    @Test
    fun `the shelf page is reached whatever the case and spacing of the title`() {
        assertTrue(usesShelfPage(HomeShelf("playlists", emptyList())))
        assertTrue(usesShelfPage(HomeShelf("  Albums ", emptyList())))
    }

    @Test
    fun `artists and on device keep the plain grid`() {
        assertFalse(usesShelfPage(HomeShelf("Artists", emptyList())))
        assertFalse(usesShelfPage(HomeShelf("On device", emptyList())))
        assertFalse(usesShelfPage(HomeShelf("", emptyList())))
        // "Playlist" is a card's kind, not a shelf: it must not match "Playlists".
        assertFalse(usesShelfPage(HomeShelf("Playlist", emptyList())))
    }

    @Test
    fun `a card matches every word of the query in its title or subtitle`() {
        val card = item("Chill Beats", "Playlist • Khaled")
        assertTrue(card.matchesLibraryQuery("chill"))
        assertTrue(card.matchesLibraryQuery("BEATS khaled"))
        assertTrue(card.matchesLibraryQuery("  chill   beats  "))
    }

    @Test
    fun `an empty query keeps every card`() {
        assertTrue(item("Chill Beats").matchesLibraryQuery(""))
        assertTrue(item("Chill Beats").matchesLibraryQuery("   "))
    }

    @Test
    fun `a search filters a shelf down to the cards it names`() {
        val shelf = listOf(item("Chill Vibes"), item("Gym"), item("Chill Hop"))

        val kept = shelf.filter { it.matchesLibraryQuery("chill") }.map { it.title }

        assertEquals(listOf("Chill Vibes", "Chill Hop"), kept)
    }

    @Test
    fun `a word the card does not carry drops it`() {
        assertFalse(item("Chill Beats", "Playlist").matchesLibraryQuery("chill techno"))
        assertFalse(item("Chill Beats", "Playlist").matchesLibraryQuery("beatz"))
    }
}
