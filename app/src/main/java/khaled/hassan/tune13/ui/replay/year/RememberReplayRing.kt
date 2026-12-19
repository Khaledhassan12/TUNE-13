package khaled.hassan.tune13.ui.replay.year

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.ui.screens.ReplayRing

/**
 * What the ring on Home needs: how many chapters the year has, how many are
 * still unwatched, what a screen reader hears, and what the line beside the
 * mark says.
 *
 * A composable of its own rather than a block in the app's body, because that
 * body is a single JVM method and it was already close to the 64 KB ceiling
 * when the ring arrived. Everything the ring reads and works out lives here
 * now, so adding a chapter or a string later costs this function a few bytes
 * instead of costing the whole app a compile failure.
 *
 * [onOpen] is the tap, which the app owns because it owns the story.
 */
@Composable
fun rememberReplayRing(year: ReplayYear?, onOpen: () -> Unit): ReplayRing? {
    val watchedChapters by AppSettings.replayChaptersWatched.collectAsStateWithLifecycle()
    val chapters = remember(year) { year?.let { ReplayChapter.of(it.slides) }.orEmpty() }
    val watched = year?.let { watchedChapters[it.year] }.orEmpty()
    val unwatched = chapters.count { it.name !in watched }

    val description = year?.let {
        if (unwatched == 0) {
            stringResource(R.string.replay_ring_watched, it.year.toString())
        } else {
            stringResource(R.string.replay_ring_unwatched, it.year.toString(), unwatched, chapters.size)
        }
    }

    // The line says what is left and says nothing once the year is done:
    // nothing watched yet gets the year's own invitation, part-way through
    // gets the count, and the end gets the ring on its own.
    val hint = year?.let {
        when {
            unwatched == 0 -> null
            unwatched == chapters.size ->
                stringResource(R.string.replay_ring_hint_fresh, it.year.toString())
            else -> pluralStringResource(R.plurals.replay_ring_left, unwatched, unwatched)
        }
    }

    return remember(year, chapters, unwatched, description, hint, onOpen) {
        year?.let {
            ReplayRing(
                year = it.year,
                chapters = chapters.size,
                unwatched = unwatched,
                contentDescription = description.orEmpty(),
                hint = hint,
                onOpen = onOpen,
            )
        }
    }
}
