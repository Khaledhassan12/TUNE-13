/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import khaled.hassan.tune13.ui.haptics.Haptic
import khaled.hassan.tune13.ui.haptics.rememberHaptics
import khaled.hassan.tune13.ui.icons.Tune13Icons

/**
 * What the player says about a book, when a book is what is playing.
 *
 * A book reaches the player as a queue of chapters — one song a chapter, named
 * after the chapter and credited to the author — so on its own the player can
 * only ever say "chapter four", by a writer, and nothing about the book those
 * chapters belong to. This is the rest of it: the book, who wrote it, where the
 * chapter sits in it, and how much of the whole book is behind the listener.
 *
 * Every number in here is read from the place the books page already keeps for
 * a book, and [bookFraction] and [bookLine] are asked for where they are drawn
 * rather than handed over as values: the playhead ticks twice a second, and a
 * value read one level up would recompose the whole player with it. See
 * [PlaybackPosition].
 *
 * The player is given this or nothing. Nothing is music — every track that is
 * not a chapter of a book — and with nothing, every surface below draws exactly
 * what it drew before books existed.
 */
@Immutable
class BookPlayerUi(
    /** The book's name, which is the line the chapter's own title never was. */
    val title: String,
    /** Who wrote it, in the line the artist's name used to hold. */
    val author: String,
    /** "Chapter 4 of 37 · The Whale" — where this chapter sits, and its name. */
    val chapterLine: String,
    /** 0 to 1 across the whole book, by the chapters' own lengths. */
    val bookFraction: () -> Float,
    /** "32% of the book · 3 h 12 m left", read where it is drawn. */
    val bookLine: () -> String,
    /** "Sleep timer", or how long is left on one already running. */
    val sleepLabel: () -> String,
    /** "Chapters" — the word this app's books pages already use. */
    val chaptersLabel: String,
    /** Opens the sleep timer where the player's menu keeps it. */
    val onSleepTimer: () -> Unit,
)

/** The corner every bar and chip in here is cut to: the pill the app uses for a status. */
private val BookPill = RoundedCornerShape(percent = 50)

/**
 * The book's credits, in the two lines the player has room for over the sleeve.
 *
 * The header these sit in is a fixed 60dp band — the sleeve's collapse is
 * measured against it — so a third line here would push the credits out of
 * their own box. The chapter's place in the book goes where the current lyric
 * would be, directly above the chapter's own bar: see [BookChapterStrip].
 */
@Composable
internal fun BookCredits(
    book: BookPlayerUi,
    scrolling: Boolean,
    modifier: Modifier = Modifier,
) {
    var titleOverflowing by remember { mutableStateOf(false) }
    Column(modifier) {
        MarqueeText(
            text = book.title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
            color = Color.White,
            enabled = scrolling,
            onOverflowChange = { titleOverflowing = it },
        )
        MarqueeText(
            text = book.author,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.W500,
                fontSize = 20.sp,
            ),
            color = chromeWhite(0.55f),
            enabled = scrolling,
            // The same beat the artist line waits for when the title crawls.
            startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
        )
    }
}

/**
 * The chapter's place in the book, in the slot above the scrubber that a song
 * fills with its current lyric.
 *
 * A chapter has no lyrics to sing, so that slot is otherwise empty on a book;
 * the one thing worth saying there is which chapter of how many this is and
 * what it is called. Nudged down into the slider's own dead space exactly as
 * the lyric line is, so both sit the same distance off the bar.
 */
@Composable
internal fun BookChapterStrip(
    book: BookPlayerUi,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().offset(y = 6.dp)) {
        Text(
            text = book.chapterLine,
            style = MaterialTheme.typography.bodyMedium,
            color = chromeWhite(0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The whole book's bar, under the chapter's own.
 *
 * The scrubber above is the chapter: it is what is playing, and its two times
 * are the chapter's. A book is longer than any one chapter, and "how far into
 * the book am I" is the question a listener asks between chapters, so it gets a
 * second, quieter bar of its own with the figure beside it. Both are real: the
 * chapter's comes from the player, the book's from the chapter's length and the
 * lengths of the chapters behind it.
 */
@Composable
internal fun BookWholeBar(
    book: BookPlayerUi,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(BookPill)
                .background(chromeWhite(0.18f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(book.bookFraction().coerceIn(0f, 1f))
                    .height(3.dp)
                    .clip(BookPill)
                    .background(chromeWhite(0.8f)),
            )
        }
        Text(
            text = book.bookLine(),
            style = MaterialTheme.typography.labelSmall,
            color = chromeWhite(0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/**
 * The two controls a book at night needs, named rather than drawn as glyphs:
 * the sleep timer, and the chapter list.
 *
 * Both already exist in the player — the timer is the one its menu sets, and
 * the chapters are the queue the chapters play from — so these are doors, not
 * new rooms. They are written out because a book is listened to with the screen
 * half-lit and one hand: "Sleep timer" is easier to find than a glyph that has
 * always meant something else.
 */
@Composable
internal fun BookChips(
    book: BookPlayerUi,
    onChapters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookChip(
            icon = Tune13Icons.Clock,
            label = book.sleepLabel(),
            onClick = book.onSleepTimer,
        )
        Spacer(Modifier.width(8.dp))
        BookChip(
            icon = Tune13Icons.ListView,
            label = book.chaptersLabel,
            onClick = onChapters,
        )
    }
}

/** One of the two chips: a glyph, its word, and the player's own translucent fill. */
@Composable
private fun BookChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        Modifier
            .clip(BookPill)
            .background(chromeWhite(0.14f))
            .clickable {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = chromeWhite(0.85f),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = chromeWhite(0.9f),
            maxLines = 1,
        )
    }
}
