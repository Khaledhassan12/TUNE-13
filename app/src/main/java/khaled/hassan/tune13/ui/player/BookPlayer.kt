/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.ui.player

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.audiobooks.AudiobookCache
import khaled.hassan.tune13.data.audiobooks.AudiobookProgress
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import khaled.hassan.tune13.data.audiobooks.LibriVox
import khaled.hassan.tune13.data.audiobooks.asMarks
import khaled.hassan.tune13.data.audiobooks.audiobookPlace
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.sources.SourceRegistry
import khaled.hassan.tune13.playback.PlaybackPosition
import khaled.hassan.tune13.playback.SleepTimer
import khaled.hassan.tune13.ui.screens.audiobookTimeLeft
import java.util.Locale

/**
 * The book behind the track the player is showing, or null when that track is
 * not a chapter of one — which is the answer for every song, and why music gets
 * none of the book chrome.
 *
 * Nothing is passed down a new route to get here. A chapter's track id carries
 * the book and the file it plays (`src:<config>::<book>/<file>`), and the books
 * page already keeps the place reached in each book; the book itself is in the
 * page cache while it is being listened to, and in the bookmark's own copy of
 * the summary after a restart. The one thing read from the player is the
 * playhead, and only inside the lambdas that draw it.
 */
@Composable
fun rememberBookPlayer(
    song: Song,
    position: PlaybackPosition,
    onSleepTimer: () -> Unit,
): BookPlayerUi? {
    val context = LocalContext.current
    // The language the app is showing, not the phone's: a phone set to English
    // with the app in Arabic still writes its numbers in Arabic.
    val locale = LocalConfiguration.current.locales[0]
    val chapter = remember(song.videoId) {
        val chapterId = SourceRegistry.parseTrackKey(song.videoId)?.second ?: song.videoId
        LibriVox.chapterOf(chapterId)
    } ?: return null
    val bookId = chapter.first
    val fileName = chapter.second

    // Read once per book rather than followed: the bookmark is rewritten every
    // few seconds while a book plays, and a value that followed it would
    // recompose the whole player on each of those ticks for a number the bar
    // already reads from the playhead itself.
    val mark = remember(bookId) { AudiobookProgress.of(context, bookId) }
    val cached = remember(bookId) { AudiobookCache.books[bookId] }
    // The bookmark carries the book's name and author across a restart; the page
    // cache has the same book with its chapters' titles while the book is open.
    val summary: AudiobookSummary = mark?.book ?: cached?.let {
        AudiobookSummary(id = it.id, title = it.title, author = it.author, runtime = it.runtime)
    } ?: return null
    val chapters = remember(bookId) {
        cached?.chapters?.asMarks()?.takeIf { it.isNotEmpty() } ?: mark?.chapters.orEmpty()
    }
    val index = remember(chapters, fileName) { chapters.indexOfFirst { it.fileName == fileName } }
    if (index < 0) return null

    val chapterFormat = stringResource(R.string.book_player_chapter)
    val wholeFormat = stringResource(R.string.book_player_whole)
    val percentFormat = stringResource(R.string.audiobooks_history_percent)
    // A book is long, and its length is said the long way, as the books pages
    // say it: "11 h 32 min", the key the listening history added. The short
    // form belongs to the sleep chip, where the number is not a book.
    val hoursFormat = stringResource(R.string.hours_minutes_long)
    val minutesFormat = stringResource(R.string.minutes_short)
    val sleepName = stringResource(R.string.sleep_timer)
    val sleepArmedFormat = stringResource(R.string.book_player_sleep_armed)
    val sleepAfterFormat = stringResource(R.string.book_player_sleep_after)
    val chaptersLabel = stringResource(R.string.audiobooks_chapters)

    val chapterLine = String.format(
        locale,
        chapterFormat,
        index + 1,
        chapters.size,
        song.title,
    )

    // The timer is the player's own: the chip reports the one running and opens
    // the same picker the ⋯ menu offers, so the two can never disagree.
    val sleepMinutes by SleepTimer.minutes.collectAsStateWithLifecycle()
    val sleepDeadline by SleepTimer.deadline.collectAsStateWithLifecycle()
    val sleepAfterTrack by SleepTimer.afterTrack.collectAsStateWithLifecycle()
    val runningFor = sleepDeadline?.let {
        ((it - SystemClock.elapsedRealtime()) / 60_000L).toInt().coerceAtLeast(1)
    } ?: sleepMinutes
    val sleepChipLabel = when {
        runningFor != null -> String.format(
            locale,
            sleepArmedFormat,
            span(runningFor, hoursFormat, minutesFormat, locale),
        )
        sleepAfterTrack -> sleepAfterFormat
        else -> sleepName
    }

    return remember(
        bookId,
        fileName,
        summary.title,
        summary.author,
        chapterLine,
        sleepChipLabel,
        chaptersLabel,
        chapters,
        wholeFormat,
        percentFormat,
        hoursFormat,
        minutesFormat,
        locale,
    ) {
        BookPlayerUi(
            title = summary.title,
            author = summary.author,
            chapterLine = chapterLine,
            // Both read where they are drawn: the playhead ticks twice a second,
            // and a number read here would recompose the whole player with it.
            bookFraction = { audiobookPlace(fileName, position.positionMs, chapters)?.fraction ?: 0f },
            bookLine = {
                val place = audiobookPlace(fileName, position.positionMs, chapters)
                // A book that is finished, or one whose chapters do not all have a
                // length, has no time left to give: a countdown from a total the
                // book does not have is a wrong number that looks right, and
                // "1 min left" on the last page of a book is the same mistake.
                // The history screen answers this question, so the player asks it
                // the same way rather than deciding on its own.
                val left = audiobookTimeLeft(place, place?.finished ?: false)
                when {
                    place == null -> ""
                    left == null -> percentOf(place.percent, percentFormat, locale)
                    else -> String.format(
                        locale,
                        wholeFormat,
                        percentOf(place.percent, percentFormat, locale),
                        span((left / 60_000L).toInt(), hoursFormat, minutesFormat, locale),
                    )
                }
            },
            sleepLabel = { sleepChipLabel },
            chaptersLabel = chaptersLabel,
            onSleepTimer = onSleepTimer,
        )
    }
}

/**
 * A figure inside a sentence, isolated so an Arabic line keeps it the right way
 * round: unisolated, "8%" renders as "%8".
 */
private fun percentOf(percent: Int, format: String, locale: Locale): String =
    "\u2066" + String.format(locale, format, percent) + "\u2069"

/** [minutes] as the books pages say a length: "11 h 32 min", or "48 min" under the hour. */
private fun span(minutes: Int, hoursFormat: String, minutesFormat: String, locale: Locale): String {
    val safe = minutes.coerceAtLeast(1)
    return if (safe >= 60) {
        String.format(locale, hoursFormat, safe / 60, safe % 60)
    } else {
        String.format(locale, minutesFormat, safe)
    }
}
