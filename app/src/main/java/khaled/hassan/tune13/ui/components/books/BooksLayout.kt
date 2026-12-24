/*
 * Copyright (C) 2026 Melo Project
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 *
 * Ported from Melo's ui/theme/MeloLayout.kt. What changed: only Melo's own design values are
 * kept. Melo picks between four designs (its own, Apple, Material 3 and Neo-Brutalism) and reads
 * its adaptive sizes from its sharedUi module; this app has one design, so those branches and
 * that dependency are gone and the numbers are written out.
 */
package khaled.hassan.tune13.ui.components.books

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Every measurement the books pages need, named once, at Melo's own values. */
object BooksLayout {
    // A 4dp ladder. Gaps are always one of these.
    val Space1 = 4.dp
    val Space2 = 8.dp
    val Space3 = 12.dp
    val Space4 = 16.dp
    val Space5 = 20.dp
    val Space6 = 24.dp
    val Space8 = 32.dp
    val Space12 = 48.dp

    /** The left and right inset of every page's content. */
    val PageGutter = Space4

    /** Gap between items in a shelf or grid. */
    val ItemGap = Space2

    /** Gap above a section header, between one shelf and the next. */
    val SectionGap = Space8

    /** Gap between a section header and its content. */
    val HeaderGap = Space2

    // Corners, at Melo's values: artwork stays sharp-ish, larger surfaces get rounder.
    val CornerArtwork = 8.dp
    val CornerCard = 12.dp
    val CornerPanel = 20.dp

    val SmallArtworkShape = RoundedCornerShape(6.dp)
    val ArtworkShape = RoundedCornerShape(CornerArtwork)
    val CardShape = RoundedCornerShape(CornerCard)
    val PanelShape = RoundedCornerShape(CornerPanel)
    val PillShape = RoundedCornerShape(percent = 50)
    val ArtistShape = CircleShape

    /** Touch targets. Never smaller than [ControlSize], whatever the glyph inside. */
    val ButtonLarge = 56.dp
    val ControlSize = 48.dp
    val RowHeight = 64.dp

    /** The size of a book's cover in a list row, and in the page header. */
    val RowArtwork = 64.dp
    val HeaderArtwork = 128.dp

    /** A "continue listening" card, and its gap. */
    val ContinueCardWidth = 132.dp
    val ContinueCardGap = 6.dp

    /** Room left under a list for the mini player, as Melo leaves it. */
    val MiniPlayerInset = 38.dp
}
