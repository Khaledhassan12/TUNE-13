/*
 * Copyright (C) 2026 Melo Project
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 *
 * Ported from Melo's ui/theme/MeloLayout.kt. What changed: Melo's ladder has
 * been mapped onto this app's own measurements, and everything the app has a
 * token for now reads that token rather than a second copy of the number.
 */
package khaled.hassan.tune13.ui.components.books

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import khaled.hassan.tune13.ui.components.LIBRARY_GRID_SPACING
import khaled.hassan.tune13.ui.components.PAGE_GUTTER
import khaled.hassan.tune13.ui.components.SHELF_CARD_WIDTH

/**
 * Every measurement the books pages need, named once.
 *
 * The books pages arrived as a port of Melo, and with them Melo's own ladder: a
 * 4dp scale, 8/12/20dp corners, 64dp rows and 132dp cards. On their own those
 * are fine numbers; beside this app's they are a second design system, which is
 * why the audiobooks pages read as a screen from another app dropped into this
 * one. A card was 132dp wide where every other card in the app is 150, the gap
 * between two cards was 8 where the app's grid gap is 12, and a book's cover in
 * a row was 64 where a song's artwork is 52.
 *
 * So the values with an app equivalent are that token, not a copy of it: the
 * page inset is [PAGE_GUTTER], the gap between cards is [LIBRARY_GRID_SPACING]
 * and a card is [SHELF_CARD_WIDTH]. Change the app's shelf card and the books
 * shelf moves with it, which is the point of a token. What is left is what the
 * app has no equivalent for — the book covers' own size in a page header, the
 * touch target on a book page's bar, the room the mini player takes.
 */
object BooksLayout {
    // The app's 4dp steps, for the spaces between things on a page.
    val Space1 = 4.dp
    val Space2 = 8.dp

    /** Gap between two cards in a row, and between rows of a grid: the app's own. */
    val Space3 = LIBRARY_GRID_SPACING
    val Space4 = 16.dp
    val Space6 = 24.dp

    /** The left and right inset of every page's content: the app's page inset. */
    val PageGutter = PAGE_GUTTER

    // One corner for a cover and the card it sits on, as ShelfCard draws both.
    val CornerCard = 12.dp
    val ArtworkShape = RoundedCornerShape(CornerCard)
    val CardShape = RoundedCornerShape(CornerCard)
    val PillShape = RoundedCornerShape(percent = 50)
    val ArtistShape = CircleShape

    /** Touch targets. Never smaller than [ControlSize], whatever the glyph inside. */
    val ButtonLarge = 56.dp
    val ControlSize = 48.dp

    /** The size of a book's cover in a list row (a song row's artwork), and in a page header. */
    val RowArtwork = 52.dp
    val HeaderArtwork = 128.dp

    /**
     * The hairline over a cover that says how far into a book he is. Thin enough
     * to read as the cover's own edge rather than as a bar laid over the picture.
     */
    val CoverProgress = 3.dp

    /** A "continue listening" card — the app's shelf card — and the gap under its cover. */
    val ContinueCardWidth = SHELF_CARD_WIDTH
    val ContinueCardGap = 10.dp

    /** Room left under a list for the mini player, as Melo leaves it. */
    val MiniPlayerInset = 38.dp
}
