package khaled.hassan.tune13.ui.components

import khaled.hassan.tune13.data.model.CARD_ART_PX
import khaled.hassan.tune13.data.model.HomeShelf
import khaled.hassan.tune13.data.model.ROW_ART_PX
import khaled.hassan.tune13.data.model.ShelfItem
import khaled.hassan.tune13.data.model.ShelfLayout
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The covers the feed asks for ahead of the cards that draw them.
 *
 * The point of warming is that the card finds the cover under the key it asks
 * for, so what is checked here is that string and that size — the two things a
 * card's own request carries and the only things Coil files a cover under.
 */
class ShelfArtworkPrefetchTest {

    private fun song(id: String) = ShelfItem(
        title = "Song $id",
        subtitle = "Artist",
        thumbnailUrl = "https://lh3.googleusercontent.com/$id=w120-h120-l90-rj",
        videoId = id,
        browseId = null,
    )

    private fun cards(title: String, count: Int = 3) =
        HomeShelf(title, (1..count).map { song("$title$it") })

    @Test
    fun `a card shelf is warmed at the size its cards draw`() {
        val covers = shelfCoverRequests(listOf(cards("Albums", 2)))

        assertEquals(
            listOf(
                CoverRequest("https://lh3.googleusercontent.com/Albums1=w$CARD_ART_PX-h$CARD_ART_PX-l90-rj", CARD_ART_PX),
                CoverRequest("https://lh3.googleusercontent.com/Albums2=w$CARD_ART_PX-h$CARD_ART_PX-l90-rj", CARD_ART_PX),
            ),
            covers,
        )
    }

    @Test
    fun `a list shelf is warmed at the size its rows draw`() {
        val recents = HomeShelf("Recents", listOf(song("a")), layout = ShelfLayout.LIST)

        assertEquals(
            listOf(CoverRequest("https://lh3.googleusercontent.com/a=w$ROW_ART_PX-h$ROW_ART_PX-l90-rj", ROW_ART_PX)),
            shelfCoverRequests(listOf(recents)),
        )
    }

    @Test
    fun `a video shelf is warmed with the still it was handed`() {
        val still = "https://i.ytimg.com/vi/abc/maxresdefault.jpg"
        val videos = HomeShelf(
            "Recommended music videos",
            listOf(ShelfItem("Video", "Artist", still, "abc", null, isVideo = true)),
            layout = ShelfLayout.VIDEO,
        )

        assertEquals(listOf(CoverRequest(still, CARD_ART_PX)), shelfCoverRequests(listOf(videos)))
    }

    @Test
    fun `no more than the shelf's ceiling of covers is asked for`() {
        val covers = shelfCoverRequests(listOf(cards("Hits", SHELF_MAX_CARDS + 7)))

        assertEquals(SHELF_MAX_CARDS, covers.size)
    }

    @Test
    fun `a cover two shelves both draw is asked for once`() {
        val one = song("same")
        val covers = shelfCoverRequests(
            listOf(
                HomeShelf("Albums", listOf(one)),
                HomeShelf("Singles", listOf(one)),
            ),
        )

        assertEquals(1, covers.size)
    }

    @Test
    fun `a cover with no art is left out`() {
        val noArt = ShelfItem("Local", "File", null, null, "local:downloads")

        assertEquals(emptyList(), shelfCoverRequests(listOf(HomeShelf("Albums", listOf(noArt)))))
    }

    @Test
    fun `the head of the feed and the first list shelf are warmed`() {
        val feed = listOf(
            cards("One"),
            cards("Two"),
            cards("Three"),
            cards("Four"),
            HomeShelf("Recents", listOf(song("r")), layout = ShelfLayout.LIST),
        )

        assertEquals(
            listOf("One", "Two", "Three", "Recents"),
            shelvesToWarm(feed).map { it.title },
        )
    }

    @Test
    fun `a list shelf already in the head is not warmed twice`() {
        val feed = listOf(
            HomeShelf("Recents", listOf(song("r")), layout = ShelfLayout.LIST),
            cards("One"),
            cards("Two"),
            cards("Three"),
        )

        // Recents is already the head's first shelf, so nothing is added to it.
        assertEquals(listOf("Recents", "One", "Two"), shelvesToWarm(feed).map { it.title })
    }

    @Test
    fun `a feed shorter than the head is warmed whole`() {
        val feed = listOf(cards("One"), cards("Two"))

        assertEquals(listOf("One", "Two"), shelvesToWarm(feed).map { it.title })
    }
}
