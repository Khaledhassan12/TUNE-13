/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.feeds.Feed
import khaled.hassan.tune13.data.feeds.FeedEpisode
import khaled.hassan.tune13.data.feeds.FeedFetch
import khaled.hassan.tune13.data.feeds.FeedLookup
import khaled.hassan.tune13.data.feeds.FeedStore
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.podcasts.KnownShow
import khaled.hassan.tune13.data.podcasts.PodcastDirectory
import khaled.hassan.tune13.data.podcasts.PodcastSearch
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.data.sources.SourceKind
import khaled.hassan.tune13.data.sources.SourceRegistry
import dev.chrisbanes.haze.HazeState
import khaled.hassan.tune13.ui.components.ConfirmationAlert
import khaled.hassan.tune13.ui.components.scrollEdges
import khaled.hassan.tune13.ui.components.books.BooksArtwork
import khaled.hassan.tune13.ui.components.books.BooksControlBar
import khaled.hassan.tune13.ui.components.books.BooksIconButton
import khaled.hassan.tune13.ui.components.books.BooksLayout
import khaled.hassan.tune13.ui.components.books.BooksPageScaffold
import khaled.hassan.tune13.ui.components.books.BooksPagePull
import khaled.hassan.tune13.ui.components.books.BooksPageTitle
import khaled.hassan.tune13.ui.components.books.BooksPrimaryButton
import khaled.hassan.tune13.ui.components.books.BooksSearchField
import khaled.hassan.tune13.ui.components.books.BooksSectionHeader
import khaled.hassan.tune13.ui.components.books.BooksStatusCard
import khaled.hassan.tune13.ui.components.books.BooksTextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** A copy fetched this recently is what the page was just opened on; it is not fetched again. */
private const val JUST_FETCHED_MS = 120_000L

/** How many of a feed's newest episodes the preview lists before subscribing. */
private const val PREVIEW_EPISODES = 5

/**
 * The door the listener adds their own podcast or audiobook to: one address, read before anything
 * is stored, then a preview that says exactly what subscribing would bring in.
 *
 * Nothing is written until Subscribe is tapped - the feed the preview shows is the feed that was
 * fetched, held in memory only - which is what makes a wrong address cost a tap rather than a
 * library entry to clean up afterwards.
 */
@Composable
fun AddFeedScreen(
    onBack: () -> Unit,
    onOpenFeed: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** An address to open already filled in, when a search result is what opened this page. */
    initialLink: String? = null,
    /**
     * What the search that opened this page already knew about the show - its cover, its name,
     * who makes it, how many episodes there are.
     *
     * The page has to read the feed over the network before it can list episodes or offer
     * Subscribe, and that read is the whole wait he used to sit through in front of an empty page.
     * Drawn from this, the page is the show from its first frame and the rest arrives under it.
     * Nothing here is invented: it is the row he tapped, said again.
     */
    known: KnownShow? = null,
) {
    var link by rememberSaveable { mutableStateOf(initialLink.orEmpty()) }
    var working by remember { mutableStateOf(false) }
    // Whether this page has tried to read the address it was handed. The box is what corrects a
    // wrong address, so it comes back once an attempt has failed - not between the tap and the
    // first attempt, where it would flash under the heading the search already fills in.
    var tried by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Feed?>(null) }
    var answer by remember { mutableStateOf<FeedLookup?>(null) }
    val scope = rememberCoroutineScope()
    val feeds by FeedStore.feeds().collectAsStateWithLifecycle()
    // Read once for the page: the preview's cover and the rows below it share the answer.
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    // The address box is the list's first row, so the keyboard's height comes off the list:
    // edge to edge, nothing else shortens it and the preview would open under the keyboard.
    val listState = rememberLazyListState()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

    BackHandler { onBack() }

    // The preview is a question about the address in the box; changing the address retires it
    // rather than leaving a Subscribe button pointing at something no longer typed there.
    fun lookUp() {
        val typed = link.trim()
        if (typed.isEmpty() || working) return
        // Set here rather than inside the coroutine: the page is already asking from this frame,
        // and a second tap between the two would ask again for the same address.
        working = true
        tried = true
        scope.launch {
            answer = null
            preview = null
            try {
                // An Apple Podcasts link names a show, not a feed. The directory is asked which
                // feed that show is, and the feed is then read the way any other address is, so
                // there is still one door into the library and one preview behind it.
                val appleId = PodcastSearch.appleId(typed)
                val address = if (appleId != null && typed.contains("apple", ignoreCase = true)) {
                    PodcastDirectory.feedUrlOf(appleId) ?: typed
                } else {
                    typed
                }
                val result = FeedFetch.resolve(address)
                answer = result
                preview = (result as? FeedLookup.Found)?.feed
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                answer = FeedLookup.Unreachable(typed)
            } finally {
                working = false
            }
        }
    }

    // An address handed over from a search result is looked up on arrival: the show was already
    // chosen, and asking him to press Find would be a second tap for something he has answered.
    LaunchedEffect(initialLink) {
        if (!initialLink.isNullOrBlank()) lookUp()
    }

    val shown = preview
    val already = shown != null && feeds.any { it.feedUrl == shown.feedUrl }

    BooksPageScaffold(
        topBar = {
            BooksControlBar(
                navigationIcon = { BooksIconButton(Icons.Rounded.ArrowBack, stringResource(R.string.audiobooks_back), onBack) },
            )
        },
        modifier = modifier,
        scrollState = listState,
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(listState, colour = MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(
                start = BooksLayout.PageGutter,
                end = BooksLayout.PageGutter,
                top = innerPadding.calculateTopPadding(),
                bottom = BooksLayout.MiniPlayerInset + BooksLayout.Space6 + imeBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        ) {
            item(key = "feeds_add_page_title") {
                // The list pads its own content, so the title takes no second gutter.
                BooksPageTitle(stringResource(R.string.feeds_add_title), gutter = 0.dp)
            }
            // The head of the show: the feed once it has been read, and until then the row he
            // tapped, which already carries the cover, the name, the publisher and how many
            // episodes there are. Either way the page is the show from its first frame.
            val heading = shown
            val row = known
            if (heading != null) item(key = "feed_preview_header", contentType = "feed-header") {
                FeedPreviewHeader(
                    title = heading.title,
                    author = heading.author,
                    coverUrl = heading.coverUrl,
                    episodeCount = heading.episodes.size,
                    reduceMotion = reduceMotion,
                )
            } else if (row != null) item(key = "feed_preview_header", contentType = "feed-header") {
                FeedPreviewHeader(
                    title = row.title,
                    author = row.author,
                    coverUrl = row.coverUrl,
                    episodeCount = row.episodeCount.takeIf { it > 0 },
                    reduceMotion = reduceMotion,
                )
            }
            // The read happens under a spinner, and nothing about it is said in words: an
            // address on screen and a line saying a feed is being looked for read as something
            // having gone wrong, when the page is only waiting for the show he already picked.
            if (working && shown == null) item(key = "feed_working", contentType = "note") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = BooksLayout.Space6),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            // An episode he tapped is in hand before the show's feed is: one real row under the
            // heading while the rest of the show is still being read.
            val tapped = known?.episode
            if (shown == null && tapped != null) item(key = "feed_preview_episode", contentType = "episode-row") {
                // The row he tapped, exactly as the search drew it: a fact about the show, not a
                // second way into it.
                PodcastEpisodeRow(tapped, reduceMotion)
            }
            // An address handed over from somewhere else - a show or an episode he tapped - is
            // not a box to fill in: it is looked up on arrival and the page is the show. The box
            // comes back only if that lookup fails, so a wrong address can still be corrected.
            // An address he typed is his own and stays on screen while it is read; an address
            // handed over from a search result is not something to show him at all, so the box
            // waits until the read has finished and only comes back if it failed.
            val showAddressField = initialLink.isNullOrBlank() || (shown == null && tried && !working)
            if (showAddressField) item(key = "feed_link", contentType = "feed-link") {
                Column(verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3)) {
                    Text(
                        stringResource(R.string.feeds_add_explain),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BooksSearchField(
                        value = link,
                        onValueChange = { typed ->
                            link = typed
                            answer = null
                            preview = null
                        },
                        placeholder = stringResource(R.string.feeds_add_hint),
                        leadingIcon = Icons.Rounded.Add,
                    )
                    BooksPrimaryButton(
                        // One label, whether or not it is working: the spinner above is what says
                        // the read is running, and a button whose word changes under the finger
                        // is the fetching text by another name.
                        text = stringResource(R.string.feeds_find),
                        icon = null,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { if (!working) lookUp() },
                    )
                }
            }
            val outcome = answer
            if (!working && shown == null && outcome != null) item(key = "feed_answer", contentType = "message") {
                val message = when (outcome) {
                    is FeedLookup.NotALink -> stringResource(R.string.feeds_not_a_link)
                    is FeedLookup.NoFeed -> stringResource(R.string.feeds_no_feed)
                    is FeedLookup.Unreadable -> stringResource(R.string.feeds_unreadable)
                    is FeedLookup.Unreachable -> stringResource(R.string.feeds_unreachable)
                    is FeedLookup.Found -> stringResource(R.string.feeds_unreadable)
                }
                BooksStatusCard(
                    title = stringResource(R.string.feeds_add_title),
                    message = message,
                    action = stringResource(R.string.audiobooks_retry),
                    onAction = { lookUp() },
                )
            }
            if (shown != null) {
                if (shown.description.isNotBlank()) item(key = "feed_preview_description", contentType = "about") {
                    Text(
                        shown.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item(key = "feed_preview_action", contentType = "action") {
                    Column(verticalArrangement = Arrangement.spacedBy(BooksLayout.Space2)) {
                        if (already) {
                            Text(
                                stringResource(R.string.feeds_already),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // What was fetched is offered as a refresh, not only as a way in: a
                            // feed he already has is exactly the one whose new episodes he wants,
                            // and pasting its address again is how he asks for them.
                            BooksPrimaryButton(
                                text = stringResource(R.string.feeds_refresh),
                                icon = null,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    FeedStore.subscribe(shown)
                                    onOpenFeed(shown.id)
                                },
                            )
                            BooksTextButton(stringResource(R.string.feeds_open)) { onOpenFeed(shown.id) }
                        } else if (shown.episodes.isNotEmpty()) {
                            // Nothing to subscribe to in a feed that listed no episodes: the line
                            // above says so, and a button that would store an empty feed is worse
                            // than no button at all.
                            BooksPrimaryButton(
                                text = stringResource(R.string.feeds_subscribe),
                                icon = null,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    FeedStore.subscribe(shown)
                                    onOpenFeed(shown.id)
                                },
                            )
                        }
                    }
                }
                if (shown.episodes.isEmpty()) item(key = "feed_preview_empty", contentType = "message") {
                    Text(
                        stringResource(R.string.feeds_no_episodes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (shown.episodes.isNotEmpty()) {
                    item(key = "feed_preview_latest", contentType = "section-header") {
                        BooksSectionHeader(stringResource(R.string.feeds_latest), contentPadding = PaddingValues(0.dp))
                    }
                    items(
                        shown.episodes.take(PREVIEW_EPISODES),
                        key = { "preview:${it.url}" },
                        contentType = { _ -> "episode-row" },
                    ) { episode ->
                        EpisodeRow(episode, reduceMotion, coverUrl = shown.coverUrl, playing = false, onClick = null)
                    }
                }
            }
        }
    }
}

/**
 * The head of a show's page: its cover, its name, who makes it, and how much of it there is.
 *
 * One shape for both moments the page has: what the search already said about the show, drawn
 * while its feed is being read, and what the feed itself says once it has been. [episodeCount] is
 * null when the count is not known yet, and the line is left out rather than filled with a zero.
 */
@Composable
private fun FeedPreviewHeader(
    title: String,
    author: String,
    coverUrl: String?,
    episodeCount: Int?,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BooksArtwork(
            url = coverUrl,
            contentDescription = null,
            shape = BooksLayout.ArtworkShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.size(BooksLayout.HeaderArtwork),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BooksLayout.Space1)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (author.isNotBlank()) {
                Text(
                    author,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (episodeCount != null && episodeCount > 0) {
                Text(
                    pluralStringResource(R.plurals.feeds_episode_count, episodeCount, episodeCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * One feed's own page: what it is, how far in the listener is, and every episode as a row that
 * queues the feed from there - the same way a chapter of a LibriVox book does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedDetailScreen(
    feedId: String,
    onBack: () -> Unit,
    onPlay: (chapters: List<Song>, startIndex: Int, startPositionMs: Long) -> Unit,
    hazeState: HazeState,
    /** The page's pull-to-refresh, as the page frame draws it. */
    pullState: PullToRefreshState = rememberPullToRefreshState(),
    refreshing: Boolean = false,
    onRefreshing: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val feeds by FeedStore.feeds().collectAsStateWithLifecycle()
    val feed = feeds.firstOrNull { it.id == feedId }
    // Read once for the page: every cover and row on it shares the answer.
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    /** Asks [feedUrl] for its current copy and stores it, keeping the marks that point into it. */
    suspend fun readFeed(feedUrl: String) {
        val result = runCatching { FeedFetch.resolve(feedUrl) }.getOrNull()
        val fresh = (result as? FeedLookup.Found)?.feed ?: return
        if (fresh.episodes.isNotEmpty()) FeedStore.subscribe(fresh)
    }

    // Opening the page asks the feed for its current copy: a podcast that never refreshes is a
    // podcast whose new episodes never appear. The stored marks survive the refresh, and the page
    // says when it last heard from the feed, so an update is something he can see.
    LaunchedEffect(feedId) {
        val known = FeedStore.feed(feedId) ?: return@LaunchedEffect
        // Subscribing reads the address, and the page opens on what was read a moment ago: asking
        // again here would be the same request twice for nothing.
        if (System.currentTimeMillis() - known.fetchedAt < JUST_FETCHED_MS) return@LaunchedEffect
        readFeed(known.feedUrl)
    }
    // Unsubscribed while it was open: there is no page left to be on.
    LaunchedEffect(feed) { if (feed == null) onBack() }
    BackHandler { onBack() }

    val shown = feed ?: return
    val listState = rememberLazyListState()
    val tracks = remember(shown) { feedTracks(shown) }
    val resumed = remember(shown) {
        shown.episodes.indexOfFirst { FeedStore.progressOf(it.url) > 0 }.takeIf { it >= 0 }
    }

    // The confirmation is an overlay, so it sits over the page rather than under the list.
    Box(modifier.fillMaxSize()) {
        BooksPageScaffold(
            // A pull asks this feed for its current copy now, rather than only when the page opens.
            pull = BooksPagePull(
                state = pullState,
                refreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        onRefreshing(true)
                        try {
                            readFeed(shown.feedUrl)
                        } finally {
                            onRefreshing(false)
                        }
                    }
                },
            ),
            topBar = {
                BooksControlBar(
                    navigationIcon = { BooksIconButton(Icons.Rounded.ArrowBack, stringResource(R.string.audiobooks_back), onBack) },
                )
            },
            modifier = Modifier.fillMaxSize(),
            scrollState = listState,
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEdges(listState, colour = MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(
                    start = BooksLayout.PageGutter,
                    end = BooksLayout.PageGutter,
                    top = innerPadding.calculateTopPadding(),
                    bottom = BooksLayout.MiniPlayerInset + BooksLayout.Space6,
                ),
                verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
            ) {
                item(key = "feed_header", contentType = "feed-header") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space4),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BooksArtwork(
                            url = shown.coverUrl,
                            contentDescription = null,
                            shape = BooksLayout.ArtworkShape,
                            reduceMotion = reduceMotion,
                            modifier = Modifier.size(BooksLayout.HeaderArtwork),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BooksLayout.Space1)) {
                            Text(
                                shown.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (shown.author.isNotBlank()) {
                                Text(shown.author, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                pluralStringResource(R.plurals.feeds_episode_count, shown.episodes.size, shown.episodes.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item(key = "feed_play", contentType = "feed-play") {
                    Column(verticalArrangement = Arrangement.spacedBy(BooksLayout.Space2)) {
                        BooksPrimaryButton(
                            text = stringResource(if (resumed != null) R.string.audiobooks_continue_book else R.string.audiobooks_play),
                            icon = Icons.Rounded.PlayArrow,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (tracks.isNotEmpty() && shown.episodes.isNotEmpty()) {
                                    val index = resumed ?: 0
                                    val position = if (resumed != null) FeedStore.progressOf(shown.episodes[index].url) else 0L
                                    onPlay(tracks, index, position)
                                }
                            },
                        )
                        // One tap that wipes the marks is not a thing to do by accident: it asks
                        // first, and says what goes with the feed.
                        BooksTextButton(stringResource(R.string.feeds_unsubscribe)) { confirming = true }
                    }
                }
                if (shown.description.isNotBlank()) item(key = "feed_description", contentType = "about") {
                    Text(
                        shown.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (shown.fetchedAt > 0) item(key = "feed_updated", contentType = "note") {
                    Text(
                        stringResource(
                            R.string.feeds_updated,
                            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(shown.fetchedAt)),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item(
                    key = "feed_episodes_title",
                    contentType = "section-header",
                ) {
                    BooksSectionHeader(stringResource(R.string.feeds_episodes))
                }
                items(
                    shown.episodes.size,
                    key = { shown.episodes[it].url },
                    contentType = { _ -> "episode-row" },
                ) { index ->
                    val episode = shown.episodes[index]
                    EpisodeRow(
                        episode = episode,
                        reduceMotion = reduceMotion,
                        coverUrl = shown.coverUrl,
                        playing = resumed == index,
                        onClick = { onPlay(tracks, index, FeedStore.progressOf(episode.url)) },
                    )
                }
            }
    }
        if (confirming) {
            ConfirmationAlert(
                hazeState = hazeState,
                title = stringResource(R.string.feeds_unsubscribe_confirm_title),
                description = stringResource(R.string.feeds_unsubscribe_confirm_message),
                confirmLabel = stringResource(R.string.feeds_unsubscribe),
                onConfirm = {
                    confirming = false
                    FeedStore.unsubscribe(shown.id)
                    onBack()
                },
                onDismiss = { confirming = false },
            )
        }
    }
}


/**
 * A feed's episodes as queue entries, pinned to the feeds source by their own addresses.
 *
 * The same shape as a LibriVox book's chapters: the player is handed ordinary tracks and asks the
 * source they name for a stream URL, so nothing about the queue is special-cased for a podcast.
 */
internal fun feedTracks(feed: Feed): List<Song> {
    val configId = SourceRegistry.configs.value.firstOrNull { it.kind == SourceKind.FEEDS }?.id ?: return emptyList()
    return feed.episodes.map { episode ->
        Song(
            videoId = SourceRegistry.trackKey(configId, episode.url),
            title = episode.title,
            artist = feed.author.ifBlank { feed.title },
            albumName = feed.title,
            thumbnailUrl = feed.coverUrl,
            durationText = episode.durationSec?.let { seconds -> String.format("%d:%02d", seconds / 60, seconds % 60) },
            sourceQuality = "MP3",
            isExplicit = false,
        )
    }
}

/** A subscribed feed on the audiobooks page's shelf, with how many of its episodes are unheard. */
@Composable
fun FeedShelfCard(feed: Feed, unheard: Int, reduceMotion: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(BooksLayout.ContinueCardWidth)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(BooksLayout.ContinueCardGap),
    ) {
        BooksArtwork(
            url = feed.coverUrl,
            contentDescription = null,
            shape = BooksLayout.CardShape,
            reduceMotion = reduceMotion,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Text(feed.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (unheard > 0) {
            Text(
                pluralStringResource(R.plurals.feeds_unheard, unheard, unheard),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (feed.author.isNotBlank()) {
            Text(
                feed.author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * A subscribed feed in a list: its cover, its name, and what is left of it.
 *
 * [source] is the label that tells the listener where a row came from when the search results
 * hold both their own feeds and the catalogue's; empty when there is nothing to tell apart.
 */
@Composable
fun FeedRow(
    feed: Feed,
    unheard: Int,
    source: String,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = BooksLayout.Space1)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BooksArtwork(
            url = feed.coverUrl,
            contentDescription = null,
            shape = BooksLayout.ArtworkShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.size(BooksLayout.RowArtwork),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                feed.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = listOf(
                feed.author,
                pluralStringResource(R.plurals.feeds_episode_count, feed.episodes.size, feed.episodes.size),
                if (unheard > 0) pluralStringResource(R.plurals.feeds_unheard, unheard, unheard) else "",
                source,
            ).filter(String::isNotBlank).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One episode: its name, and how long it runs and when it came out. */
@Composable
private fun EpisodeRow(
    episode: FeedEpisode,
    /** The page's own reading of the reduce-animation setting, so a list of episodes asks once. */
    reduceMotion: Boolean,
    /** The show's cover: an episode of a feed has no picture of its own, and a row of text alone is
     *  the one thing this page had that no other list in the app has. */
    coverUrl: String?,
    playing: Boolean,
    onClick: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = BooksLayout.Space2)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
    ) {
        BooksArtwork(
            url = coverUrl,
            contentDescription = null,
            shape = BooksLayout.ArtworkShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.size(BooksLayout.RowArtwork),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                episode.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (playing) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val published = if (episode.publishedAt > 0) {
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(episode.publishedAt))
            } else {
                ""
            }
            val facts = listOf(
                episode.durationSec?.let { seconds -> String.format("%d:%02d", seconds / 60, seconds % 60) }.orEmpty(),
                published,
            ).filter(String::isNotBlank).joinToString(" · ")
            if (facts.isNotEmpty()) {
                Text(
                    facts,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
