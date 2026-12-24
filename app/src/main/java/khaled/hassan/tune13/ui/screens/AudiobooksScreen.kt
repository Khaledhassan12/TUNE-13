/*
 * Copyright (C) 2026 Melo Project
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import khaled.hassan.tune13.data.audiobooks.Audiobook
import khaled.hassan.tune13.data.audiobooks.AudiobookBookmark
import khaled.hassan.tune13.data.audiobooks.AudiobookProgress
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.audiobooks.LibriVox
import androidx.compose.ui.res.stringResource
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.sources.SourceRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Audiobooks, read by LibriVox's volunteers and streamed from the Internet Archive.
 *
 * Two levels, as the feature was built: a list of books with a search box and a "continue"
 * shelf, and a book's own page with its chapters in reading order. The chapters play as an
 * ordinary queue, so the player, the notification and the watch all behave as they do for music.
 *
 * The page owns no navigation of its own: [onBack] is the way up from a book, and the host decides
 * where this sits. Playing is raised through [onPlay] for the same reason: the host hands the
 * queue to the player (`MediaController.playSongs`) and this screen never touches it.
 */
@Composable
fun AudiobooksScreen(
    contentPadding: PaddingValues,
    onPlay: (chapters: List<Song>, startIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var opened by rememberSaveable(stateSaver = AudiobookSummarySaver) { mutableStateOf<AudiobookSummary?>(null) }
    val open = opened
    if (open == null) {
        AudiobookList(
            contentPadding = contentPadding,
            context = context,
            onOpenBook = { opened = it },
            modifier = modifier,
        )
    } else {
        AudiobookDetail(
            summary = open,
            contentPadding = contentPadding,
            context = context,
            onBack = { opened = null },
            onPlay = onPlay,
            modifier = modifier,
        )
    }
}

/** Keeps the open book across rotation: an id, a title, an author and a runtime. */
private val AudiobookSummarySaver = androidx.compose.runtime.saveable.listSaver<AudiobookSummary?, String>(
    save = { book -> book?.let { listOf(it.id, it.title, it.author, it.runtime) } ?: emptyList() },
    restore = { saved -> saved.takeIf { it.size == 4 }?.let { AudiobookSummary(it[0], it[1], it[2], it[3]) } },
)

/** How long a burst of keystrokes settles before the catalogue is asked. */
private const val SEARCH_DEBOUNCE_MS = 350L

@Composable
private fun AudiobookList(
    contentPadding: PaddingValues,
    context: android.content.Context,
    onOpenBook: (AudiobookSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var books by remember { mutableStateOf<List<AudiobookSummary>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(1) }
    var loadingMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    val bookmarks by AudiobookProgress.bookmarks(context).collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(query, retry) {
        // Typing is not a request: the archive is a non-profit with a public API, so a burst of
        // keystrokes waits here and only the last one is asked.
        if (query.isNotBlank()) kotlinx.coroutines.delay(SEARCH_DEBOUNCE_MS)
        loading = true
        failed = false
        try {
            val found = LibriVox.search(query.trim())
            books = found.books
            hasMore = found.hasMore
            page = 1
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = null) } }
                } else null,
                placeholder = { Text(stringResource(R.string.audiobooks_search_hint)) },
            )
        }
        if (query.isBlank() && bookmarks.isNotEmpty()) {
            item("continue") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(stringResource(R.string.audiobooks_continue))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(bookmarks, key = { it.book.id }) { mark ->
                            ContinueCard(mark) { onOpenBook(mark.book) }
                        }
                    }
                }
            }
        }
        item("list-title") {
            SectionTitle(stringResource(if (query.isBlank()) R.string.audiobooks_popular else R.string.audiobooks_results))
        }
        when {
            loading && books.isEmpty() -> item("loading") {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator()
                }
            }
            failed && books.isEmpty() -> item("error") {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.audiobooks_error), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { retry += 1 }) { Text(stringResource(R.string.audiobooks_retry)) }
                }
            }
            books.isEmpty() && !loading -> item("empty") {
                Text(
                    stringResource(R.string.audiobooks_empty),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(books, key = { it.id }) { book ->
            BookRow(book) { onOpenBook(book) }
        }
        if (hasMore && books.isNotEmpty()) {
            item("more") {
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
                    TextButton(
                        enabled = !loadingMore,
                        onClick = {
                            loadingMore = true
                            scope.launch {
                                try {
                                    val next = LibriVox.search(query.trim(), page = page + 1)
                                    if (next.books.isEmpty()) {
                                        hasMore = false
                                    } else {
                                        books = (books + next.books).distinctBy(AudiobookSummary::id)
                                        hasMore = next.hasMore
                                        page += 1
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    // The list that is already here stays; the button can be pressed again.
                                } finally {
                                    loadingMore = false
                                }
                            }
                        },
                    ) {
                        if (loadingMore) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.audiobooks_load_more))
                        }
                    }
                }
            }
        }
        item("credit") {
            Text(
                stringResource(R.string.audiobooks_credit),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AudiobookDetail(
    summary: AudiobookSummary,
    contentPadding: PaddingValues,
    context: android.content.Context,
    onBack: () -> Unit,
    onPlay: (chapters: List<Song>, startIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var book by remember(summary.id) { mutableStateOf<Audiobook?>(null) }
    var loading by remember(summary.id) { mutableStateOf(true) }
    var failed by remember(summary.id) { mutableStateOf(false) }
    var retry by remember(summary.id) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val marks by AudiobookProgress.bookmarks(context).collectAsStateWithLifecycle()
    val bookmark = marks.firstOrNull { it.book.id == summary.id }

    LaunchedEffect(summary.id, retry) {
        loading = true
        failed = false
        try {
            book = LibriVox.book(summary.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    val loaded = book
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("header") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.audiobooks_back)) }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        loaded?.title ?: summary.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val byline = listOfNotNull(loaded?.author ?: summary.author.takeIf { it.isNotBlank() }, (loaded?.runtime ?: summary.runtime).takeIf { it.isNotBlank() })
                        .joinToString(" · ")
                    if (byline.isNotBlank()) {
                        Text(
                            byline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (loading) {
            item("loading") {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            }
        } else if (failed || loaded == null) {
            item("error") {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.audiobooks_book_error), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { retry += 1 }) { Text(stringResource(R.string.audiobooks_retry)) }
                }
            }
        } else {
            item("play") {
                val chapters = remember(loaded) { loaded.tracksOf(summary) }
                TextButton(
                    onClick = {
                        val start = bookmark?.fileName
                            ?.let { file -> loaded.chapters.indexOfFirst { it.fileName == file } }
                            ?.takeIf { it >= 0 } ?: 0
                        onPlay(chapters, start)
                        val chapter = loaded.chapters[start]
                        AudiobookProgress.save(
                            context,
                            AudiobookBookmark(summary, chapter.fileName, bookmark?.positionMs ?: 0L, System.currentTimeMillis()),
                        )
                    },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (bookmark == null) R.string.audiobooks_play else R.string.audiobooks_continue_book))
                }
            }
            if (loaded.description.isNotBlank()) {
                item("about") {
                    Text(
                        loaded.description,
                        modifier = Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            item("chapters-title") { SectionTitle(stringResource(R.string.audiobooks_chapters)) }
            items(loaded.chapters.size, key = { loaded.chapters[it].fileName }) { index ->
                val chapter = loaded.chapters[index]
                val chapters = remember(loaded) { loaded.tracksOf(summary) }
                ChapterRow(
                    number = index + 1,
                    title = chapter.title,
                    durationSec = chapter.durationSec,
                    playing = bookmark?.fileName == chapter.fileName,
                    onClick = {
                        onPlay(chapters, index)
                        AudiobookProgress.save(context, AudiobookBookmark(summary, chapter.fileName, 0L, System.currentTimeMillis()))
                    },
                )
            }
        }
    }
}

/** The book's chapters as queue entries, each pinned to the LibriVox source by its id. */
private fun Audiobook.tracksOf(summary: AudiobookSummary): List<Song> {
    val config = SourceRegistry.configs.value.firstOrNull { it.kind == khaled.hassan.tune13.data.sources.SourceKind.LIBRIVOX }
    // The kind is seeded by SourceRegistry.init, so its absence is a wiring bug. Falling back to a
    // bare item/file id would queue a "video" the resolver cannot open and fail quietly; say so.
    val configId = checkNotNull(config?.id) { "LibriVox source is not registered with SourceRegistry" }
    return chapters.map { chapter ->
        Song(
            videoId = SourceRegistry.trackKey(configId, LibriVox.trackIdOf(id, chapter.fileName)),
            title = chapter.title,
            artist = author.ifBlank { summary.author },
            albumName = title,
            thumbnailUrl = LibriVox.coverOf(id),
            durationText = chapter.durationSec?.let { seconds -> String.format("%d:%02d", seconds / 60, seconds % 60) },
            sourceQuality = "MP3",
            isExplicit = false,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun BookRow(book: AudiobookSummary, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = LibriVox.coverOf(book.id),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val details = listOf(book.author, book.runtime).filter(String::isNotBlank).joinToString(" · ")
            if (details.isNotBlank()) {
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ContinueCard(mark: AudiobookBookmark, onClick: () -> Unit) {
    Column(
        Modifier.width(124.dp).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AsyncImage(
            model = LibriVox.coverOf(mark.book.id),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(124.dp).clip(RoundedCornerShape(12.dp)),
        )
        Text(mark.book.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(mark.book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChapterRow(number: Int, title: String, durationSec: Int?, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            number.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(22.dp),
        )
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (durationSec != null) {
            Text(
                String.format("%d:%02d", durationSec / 60, durationSec % 60),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
