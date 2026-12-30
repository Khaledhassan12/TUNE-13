package khaled.hassan.tune13.ui.screens

import khaled.hassan.tune13.R

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.model.UiState
import khaled.hassan.tune13.data.model.playingRowMatcher
import khaled.hassan.tune13.data.settings.LibrarySort
import khaled.hassan.tune13.ui.AppUi
import khaled.hassan.tune13.ui.AppUiHost
import khaled.hassan.tune13.ui.components.MessageState
import khaled.hassan.tune13.ui.components.ROW_DIVIDER_INSET
import khaled.hassan.tune13.ui.components.SongRow
import khaled.hassan.tune13.ui.components.scrollEdges
import khaled.hassan.tune13.ui.components.songListSkeleton
import khaled.hassan.tune13.ui.theme.Tune13Theme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the account has been listening to, most recent first.
 *
 * A plain list rather than a page with a header: no single cover stands for a
 * history, and borrowing one — the newest track's, say — would claim the page
 * belonged to it.
 *
 * Tapping a row plays it with the rest of the history behind it, so the list
 * doubles as a queue that has already been approved once. That is the useful
 * reading of a history: not a receipt, but everything worth playing again.
 */
@Composable
fun HistoryScreen(
    state: UiState<List<Song>>,
    listState: LazyListState,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .scrollEdges(listState, colour = MaterialTheme.colorScheme.background),
        contentPadding = contentPadding,
    ) {
        when (state) {
            is UiState.Loading -> songListSkeleton(count = 10, keyPrefix = "skeleton:history")

            is UiState.Error -> item(key = "history:message", contentType = "message") {
                MessageState(
                    message = state.message,
                    actionLabel = stringResource(R.string.try_again),
                    onAction = onRetry,
                )
            }

            is UiState.Success -> {
                val songs = state.data
                val isCurrentRow = playingRowMatcher(songs, currentSong)
                // The videoId alone is not a key here: the feed is deduplicated
                // on it, but a list keyed on something that could repeat is one
                // bad response away from a crash. The index makes it total.
                itemsIndexed(songs) { index, song ->
                    SongRow(
                        song = song,
                        onClick = { onSongClick(songs, index) },
                        onLongPress = { onSongLongPress(song) },
                        onSwipeToQueue = { onSongSwipe(song) },
                        isCurrent = isCurrentRow(song),
                        isPlaying = isCurrentRow(song) && isPlaying,
                        searchPlayingStyle = true,
                    )
                    if (index < songs.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }
    }
}

/** Keyed on both, for the reason given at the call site. */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexed(
    songs: List<Song>,
    row: @Composable (Int, Song) -> Unit,
) = items(
    count = songs.size,
    key = { "${songs[it].videoId}:$it" },
    contentType = { _ -> "song-row" },
) { index -> row(index, songs[index]) }

private val sampleHistorySongs = listOf(
    Song(
        videoId = "song_1",
        title = "Midnight City",
        artist = "M83",
        thumbnailUrl = null,
        durationText = "4:03",
    ),
    Song(
        videoId = "song_2",
        title = "Starboy",
        artist = "The Weeknd, Daft Punk",
        thumbnailUrl = null,
        durationText = "3:50",
    ),
    Song(
        videoId = "song_3",
        title = "Get Lucky",
        artist = "Daft Punk, Pharrell Williams",
        thumbnailUrl = null,
        durationText = "4:08",
    ),
)

@Preview(showBackground = true)
@Composable
private fun HistoryScreenPreview() {
    if (LocalInspectionMode.current) {
        AppUi.install(object : AppUiHost {
            override val swipeToPlayNext: StateFlow<Boolean> = MutableStateFlow(false)
            override val pinnedPlaylists: StateFlow<List<String>> = MutableStateFlow(emptyList())
            override val librarySort: StateFlow<LibrarySort> = MutableStateFlow(LibrarySort.DEFAULT)
            @Composable
            override fun downloadedIds(): Set<String> = emptySet()
        })
    }
    Tune13Theme {
        HistoryScreen(
            state = UiState.Success(sampleHistorySongs),
            listState = rememberLazyListState(),
            onSongClick = { _, _ -> },
            onSongLongPress = {},
            onSongSwipe = {},
            onRetry = {},
            contentPadding = PaddingValues(0.dp),
            currentSong = sampleHistorySongs.firstOrNull(),
            isPlaying = true,
        )
    }
}

