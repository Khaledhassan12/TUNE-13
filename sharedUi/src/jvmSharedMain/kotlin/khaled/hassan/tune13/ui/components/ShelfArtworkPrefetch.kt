package khaled.hassan.tune13.ui.components

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.request.ImageRequest
import khaled.hassan.tune13.data.model.CARD_ART_PX
import khaled.hassan.tune13.data.model.HomeShelf
import khaled.hassan.tune13.data.model.ROW_ART_PX
import khaled.hassan.tune13.data.model.ShelfLayout
import khaled.hassan.tune13.data.model.artworkAt

/** How many shelves at the head of the feed are warmed before the first touch. */
internal const val WARMED_SHELVES = 3

/** One cover a shelf is about to ask for, and the size it asks for it in. */
internal data class CoverRequest(val url: String, val px: Int)

/**
 * The shelves worth warming: the head of the feed, plus the first list shelf —
 * Recents, Listen again or Quick picks, whichever comes first — because the
 * first scroll goes through one of those as well.
 */
internal fun shelvesToWarm(feed: List<HomeShelf>, head: Int = WARMED_SHELVES): List<HomeShelf> {
    val first = feed.take(head)
    val list = feed.firstOrNull { it.layout == ShelfLayout.LIST }
    return if (list == null || first.any { it === list }) first else first + list
}

/**
 * The covers [shelves] are about to ask for, in the order they are drawn, as
 * the cards themselves ask for them.
 *
 * The url is the whole of it: a card asks through a plain request with no
 * transformation and no memory key of its own, so the url it asks for is the
 * key Coil files the cover under, in memory and on disk. Warming that same
 * string is what makes the card find the cover rather than start a fetch.
 * [CARD_ART_PX] and [ROW_ART_PX] are the two sizes the cards ask at; a video
 * shelf draws the still it was handed, so that is the string warmed for it.
 */
internal fun shelfCoverRequests(shelves: List<HomeShelf>): List<CoverRequest> =
    shelves.flatMap { shelf ->
        val px = if (shelf.layout == ShelfLayout.LIST) ROW_ART_PX else CARD_ART_PX
        shelf.items.take(SHELF_MAX_CARDS).mapNotNull { item ->
            val url = when (shelf.layout) {
                ShelfLayout.VIDEO -> item.thumbnailUrl
                else -> item.thumbnailUrl.artworkAt(px)
            }
            url?.let { CoverRequest(it, px) }
        }
    }.distinctBy { it.url }

/**
 * Asks [loader] for [covers] and keeps none of them: they land in Coil's
 * caches, which is the whole of the point — the cards then draw from there
 * instead of each starting its own fetch as it is composed.
 */
internal fun prefetchCovers(
    context: PlatformContext,
    loader: ImageLoader,
    covers: List<CoverRequest>,
) {
    covers.forEach { cover ->
        loader.enqueue(
            ImageRequest.Builder(context)
                .data(cover.url)
                .size(cover.px, cover.px)
                .build(),
        )
    }
}
