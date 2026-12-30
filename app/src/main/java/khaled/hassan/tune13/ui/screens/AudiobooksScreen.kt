/*
 * Copyright (C) 2026 Melo Project
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 *
 * Ported from Melo's presentation/screens/AudiobooksScreen.kt, one to one: the same order of
 * items, the same sizes and gaps (its MeloLayout values), the same shelves, the same load-more
 * behaviour and the same states. What changed: Melo's components are replaced by the ports in
 * ui/components/books, its icons by this app's, its colours by this app's theme, its navigation
 * by the callbacks below, and its strings by this app's resources.
 */
package khaled.hassan.tune13.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.data.audiobooks.AudiobookViewMode
import khaled.hassan.tune13.data.audiobooks.AudiobookWhen
import khaled.hassan.tune13.data.audiobooks.asMarks
import khaled.hassan.tune13.data.audiobooks.audiobookPlace
import khaled.hassan.tune13.data.audiobooks.audiobookWhen
import khaled.hassan.tune13.ui.icons.Tune13Icons
import java.text.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.audiobooks.Audiobook
import khaled.hassan.tune13.data.audiobooks.AudiobookBookmark
import khaled.hassan.tune13.data.audiobooks.AudiobookCardPlace
import khaled.hassan.tune13.data.audiobooks.audiobookCardPlace
import khaled.hassan.tune13.data.audiobooks.AudiobookChapterMark
import khaled.hassan.tune13.data.audiobooks.AudiobookPage
import khaled.hassan.tune13.data.audiobooks.AudiobookPlace
import khaled.hassan.tune13.data.audiobooks.AudiobookProgress
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import khaled.hassan.tune13.data.audiobooks.LibriVox
import khaled.hassan.tune13.data.audiobooks.AudiobookCache
import khaled.hassan.tune13.data.audiobooks.tracksOf
import khaled.hassan.tune13.data.feeds.Feed
import dev.chrisbanes.haze.HazeState
import khaled.hassan.tune13.data.feeds.FeedFetch
import khaled.hassan.tune13.data.feeds.FeedLookup
import khaled.hassan.tune13.data.feeds.FeedStore
import khaled.hassan.tune13.data.podcasts.KnownShow
import khaled.hassan.tune13.data.podcasts.PodcastDirectory
import khaled.hassan.tune13.data.podcasts.PodcastEpisodeHit
import khaled.hassan.tune13.data.podcasts.PodcastSearch
import khaled.hassan.tune13.data.podcasts.PodcastShow
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.ui.components.libraryGrid
import khaled.hassan.tune13.ui.components.EntryCard
import khaled.hassan.tune13.ui.components.books.BooksArtwork
import khaled.hassan.tune13.ui.components.books.BooksControlBar
import khaled.hassan.tune13.ui.components.books.BooksIconButton
import khaled.hassan.tune13.ui.components.books.BooksLayout
import khaled.hassan.tune13.ui.components.books.BooksPageScaffold
import khaled.hassan.tune13.ui.components.books.BooksPagePull
import khaled.hassan.tune13.ui.components.books.BooksPageTitle
import khaled.hassan.tune13.ui.components.books.BooksPrimaryButton
import khaled.hassan.tune13.ui.components.books.BooksProgressBar
import khaled.hassan.tune13.ui.components.books.BooksSearchField
import khaled.hassan.tune13.ui.components.books.BooksSectionHeader
import khaled.hassan.tune13.ui.components.books.BooksShelfPlaceholder
import khaled.hassan.tune13.ui.components.books.BooksStatusCard
import khaled.hassan.tune13.ui.components.books.BooksTextButton
import khaled.hassan.tune13.ui.components.SHELF_MAX_CARDS
import khaled.hassan.tune13.ui.components.scrollEdges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * How long a burst of keystrokes settles before anything is asked.
 *
 * Half a second, because three requests now leave on the same keystroke - the archive's, the
 * shows', the episodes' - and a directory that is asked on every letter is a directory that
 * starts refusing to answer.
 */
private const val SEARCH_DEBOUNCE_MS = 500L

/**
 * Apple's "Books" shelf under Arts, from its own genre list. A shelf, not a search: it is what
 * the page can offer somebody who has not typed anything yet.
 */
private const val BOOKS_GENRE = "1482"

/**
 * What the archive answered for one term, and the retry it answers.
 *
 * Tagged with its term rather than cleared by hand: the page reads an answer only while it belongs
 * to the term in the box, so a new question shows nothing of the last one, and a question already
 * answered shows its answer again without being asked a second time.
 */
internal data class BooksAnswer(
    val term: String,
    val retry: Int,
    val books: List<AudiobookSummary> = emptyList(),
    val hasMore: Boolean = false,
    /** The page to ask for next, or null at the end of the list. */
    val nextPage: Int? = null,
    /** A further page of this term is on its way, so its button says so and takes no taps. */
    val loadingMore: Boolean = false,
    /** The further page did not arrive: the rows above it stay, and the button asks again. */
    val loadMoreFailed: Boolean = false,
    /** The archive could not be asked, or could not be read: not the same as finding nothing. */
    val failed: Boolean = false,
)

/** What the podcast directories answered for one term, tagged the same way. */
internal data class PodcastsAnswer(
    val term: String,
    val retry: Int,
    val shows: List<PodcastShow> = emptyList(),
    val episodes: List<PodcastEpisodeHit> = emptyList(),
    val failed: Boolean = false,
)

/**
 * The catalogue's box, its answers and its scroll, held by the page that owns the catalogue.
 *
 * The catalogue leaves the screen whenever something opens over it - a show's preview, a book's
 * page - and state remembered inside it went with it, which is why Back came back to an empty
 * search box instead of the results he had. Held here, one level up, the search and what it found
 * are still there when he comes back, and coming back asks the directories nothing they have
 * already answered.
 */
internal class CatalogueState {
    var query by mutableStateOf("")

    /** Asking again is a new question: each source counts its own, so one retry does not redo the other. */
    var booksRetry by mutableIntStateOf(0)
    var podcastsRetry by mutableIntStateOf(0)

    var books by mutableStateOf<BooksAnswer?>(null)
    var podcasts by mutableStateOf<PodcastsAnswer?>(null)

    /** The shelves a visit opened on, kept so coming back does not chart the storefront again. */
    var topShows by mutableStateOf(emptyList<PodcastShow>())
    var bookShows by mutableStateOf(emptyList<PodcastShow>())

    /** Where the list was: a search he comes back to is the one he left, at the row he left it on. */
    val listState: LazyListState by lazy { LazyListState() }

    /** The archive's answer for [term], or null while it has not answered that term. */
    fun booksFor(term: String): BooksAnswer? = books?.takeIf { it.term == term }

    /** The directories' answer for [term], on the same rule. */
    fun podcastsFor(term: String): PodcastsAnswer? = podcasts?.takeIf { it.term == term }

    /** Whether [term] is still what the box asks, so an answer that has just arrived is wanted. */
    fun asksFor(term: String): Boolean = query.trim() == term

    /**
     * Whether the archive's answer in hand already answers [term] at [retry].
     *
     * A retry is a new question even for the same words, so the answer to the first ask does not
     * stand in for it: the page has to be able to tell the two apart, or the retry is swallowed.
     */
    fun booksAnswered(term: String, retry: Int): Boolean =
        books?.let { it.term == term && it.retry == retry } == true

    /** Whether the directories' answer in hand already answers [term] at [retry], on the same rule. */
    fun podcastsAnswered(term: String, retry: Int): Boolean =
        podcasts?.let { it.term == term && it.retry == retry } == true

    /**
     * Writes the archive's answer, unless the box has moved on to another question while it was
     * being fetched: a page for a term nobody is looking at any more is dropped, not written over
     * the one on screen. That is what a load-more in flight would otherwise do.
     */
    fun answerBooks(answer: BooksAnswer) {
        if (asksFor(answer.term)) books = answer
    }

    /** Writes the directories' answer, on the same rule. */
    fun answerPodcasts(answer: PodcastsAnswer) {
        if (asksFor(answer.term)) podcasts = answer
    }
}

/**
 * The catalogue's state across the activity being rebuilt: the box, which is what he typed, and
 * nothing else. The answers are network results and are asked for again when they are gone.
 */
internal val catalogueStateSaver: Saver<CatalogueState, String> = Saver(
    save = { it.query },
    restore = { typed -> CatalogueState().apply { query = typed } },
)

/**
 * Audiobooks, read by LibriVox's volunteers and streamed from the Internet Archive.
 *
 * Three levels, as Melo builds them: the hub, which is the card and what belongs
 * to him - the books he is part way through and the record of what he has
 * listened to; the catalogue the card opens, with its search box, its popular
 * shelf and its load-more; and a book's own page with its cover, its resume line
 * and its chapters. The chapters are queued as ordinary tracks pinned to the
 * LibriVox source, so the player, the notification and the watch all treat them
 * as they treat music.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobooksScreen(
    onPlay: (chapters: List<Song>, startIndex: Int, startPositionMs: Long) -> Unit,
    modifier: Modifier = Modifier,
    /** A feed the listener picked elsewhere - the Library's own rows - to open on arrival. */
    initialFeedId: String? = null,
    /** The app's frosted alert state, for the one confirmation this feature asks. */
    hazeState: HazeState,
    /**
     * How far down the page the app's bar reaches, at the hub: the app's bar and the account pill
     * stand over this page's root as they do over Library, and the hub's list starts under them.
     * The pages opened on the hub keep their own control bar and start under the status bar
     * instead, so this is read at the root only.
     */
    appBarInset: Dp = 0.dp,
    /**
     * Whether the page is on its hub. This feature's navigation is its own rather than the
     * navigator's, so the activity cannot read the page's depth off the stack: the page reports
     * the level. At the root the app's chrome is drawn over it; on the catalogue, a book, a feed
     * or the add door the page's own bar takes that strip and the app's chrome stands down.
     */
    onRootChange: ((Boolean) -> Unit)? = null,
    /**
     * The pull-to-refresh every level of this page shares. Hoisted out of the page because the
     * app's bar, which stands over the hub, draws the puck for it: the bar and the page have to
     * follow the same drag or the indicator slides while the list does not.
     */
    pullState: PullToRefreshState = rememberPullToRefreshState(),
    /** Whether a pull on this page is working. Hoisted for the same reason. */
    refreshing: Boolean = false,
    onRefreshing: (Boolean) -> Unit = {},
) {
    var opened by rememberSaveable(stateSaver = AudiobookSummarySaver) { mutableStateOf<AudiobookSummary?>(null) }
    // The two doors of this feature that are not the catalogue: adding a feed by its address, and
    // opening one the listener already has. Both open over the hub, as a book does.
    //
    // Saveable, because the activity does not handle every configuration change itself: uiMode
    // and locale are not in its configChanges, so a dark-mode or language switch rebuilds this
    // page and the add flow or the open feed would otherwise drop back to the hub. What keeps a
    // visit from leaking into the next one is the dispose below, not the absence of saving.
    var adding by rememberSaveable { mutableStateOf(false) }
    var openFeed by rememberSaveable { mutableStateOf<String?>(null) }
    // A show found by searching, held only as its feed address: the preview reads it, and the
    // listener subscribes from there, so a search result and a pasted address end in one place.
    var previewing by rememberSaveable { mutableStateOf<String?>(null) }
    // What the search that opened the preview already knew about the show. The preview reads the
    // feed over the network, and this is what lets it be the show from its first frame rather than
    // a heading and a wait.
    var previewKnown by rememberSaveable(stateSaver = KnownShowSaver) { mutableStateOf<KnownShow?>(null) }
    // The catalogue's own state - the box, what each source answered, where the list was - kept by
    // the page rather than by the catalogue, because the catalogue leaves the screen whenever a
    // show or a book opens over it. This is what makes Back return to the search he left.
    val catalogueState = rememberSaveable(saver = catalogueStateSaver) { CatalogueState() }
    // The hub's list position, kept for the same reason: opening the catalogue must not lose
    // where he was on the page under it.
    val hubListState = remember { LazyListState() }
    // Leaving the page - by its own back arrow, the system's back, or the route changing under it
    // - retires what was open on it, so the next visit starts on the hub.
    DisposableEffect(Unit) {
        onDispose {
            adding = false
            openFeed = null
            previewing = null
            previewKnown = null
        }
    }
    // The Library's request is taken once, so a second visit with the same id does not reopen it.
    LaunchedEffect(initialFeedId) {
        if (initialFeedId != null && openFeed == null) openFeed = initialFeedId
    }
    // The catalogue is a screen of this feature rather than a route of the app's:
    // it belongs to the books, it is only ever reached from the card, and it keeps
    // the app's own navigation untouched.
    var catalogue by rememberSaveable { mutableStateOf(false) }
    val open = opened
    val feed = openFeed
    // Which level of this page is open. Its root is a tab's root, so the app's bar and the
    // account pill stand over it; everything opened on it is a page pushed inside the feature,
    // and there this page's own control bar takes that strip.
    val atRoot = open == null && feed == null && !adding && previewing == null && !catalogue
    LaunchedEffect(atRoot) { onRootChange?.invoke(atRoot) }
    // The pages of this feature draw their own control bar under the status bar, so they start
    // there. The hub does not: the app's bar is over it, and it starts at that bar's foot - the
    // activity measures the bar and hands the height down.
    val frame = if (atRoot) modifier else modifier.statusBarsPadding()
    when {
        // A book opened from either screen closes back onto the screen it was
        // opened from: the catalogue stays behind the book it opened.
        open != null -> AudiobookDetail(
            summary = open,
            onBack = { opened = null },
            onPlay = onPlay,
            modifier = frame,
        )
        // A feed and the add door both close back onto the hub, which is where they open from.
        feed != null -> FeedDetailScreen(
            feedId = feed,
            onBack = { openFeed = null },
            onPlay = onPlay,
            hazeState = hazeState,
            pullState = pullState,
            refreshing = refreshing,
            onRefreshing = onRefreshing,
            modifier = frame,
        )
        adding -> AddFeedScreen(
            onBack = { adding = false },
            onOpenFeed = { id ->
                adding = false
                openFeed = id
            },
            modifier = frame,
        )
        // A show chosen in the search opens the same door as a pasted address, already filled in:
        // the preview comes up on its own, and Subscribe is the one tap that stores anything.
        previewing != null -> AddFeedScreen(
            initialLink = previewing,
            // The row he tapped, drawn under the heading until the feed itself arrives.
            known = previewKnown,
            onBack = {
                previewing = null
                previewKnown = null
            },
            onOpenFeed = { id ->
                previewing = null
                previewKnown = null
                openFeed = id
            },
            modifier = frame,
        )
        catalogue -> AudiobookCatalogue(
            state = catalogueState,
            onOpenBook = { opened = it },
            onOpenFeed = { openFeed = it },
            onPreviewFeed = { link, known ->
                previewKnown = known
                previewing = link
            },
            onBack = { catalogue = false },
            pullState = pullState,
            refreshing = refreshing,
            onRefreshing = onRefreshing,
            modifier = frame,
        )
        else -> AudiobookHub(
            onOpenCatalogue = { catalogue = true },
            onOpenBook = { opened = it },
            onAddFeed = { adding = true },
            onOpenFeed = { openFeed = it },
            appBarInset = appBarInset,
            listState = hubListState,
            pullState = pullState,
            refreshing = refreshing,
            onRefreshing = onRefreshing,
            modifier = frame,
        )
    }
}

/**
 * The hub: Melo's card at the head, and under it what belongs to him rather than
 * to the archive - the books he is part way through, and the record of what he
 * has listened to. The catalogue is behind the card, not under it: this page has
 * no search box and no list of books, because the card is the way to them.
 *
 * The shelf and the history are both the bookmarks, the shelf as the five covers
 * to resume from and the history as the full record with its numbers. The same
 * book can be in both: they answer different questions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudiobookHub(
    onOpenCatalogue: () -> Unit,
    onOpenBook: (AudiobookSummary) -> Unit,
    onAddFeed: () -> Unit,
    onOpenFeed: (String) -> Unit,
    /**
     * How far down the page the app's bar reaches. The hub is the one level of this feature with
     * no bar of its own: it is a tab's root, and the app's bar stands over it.
     */
    appBarInset: Dp,
    /**
     * The page's list, held by the page rather than here: the catalogue and the books open over
     * this one, and coming back to it has to be coming back to the row he was on.
     */
    listState: LazyListState,
    /** The page's pull-to-refresh, as the page frame draws it. */
    pullState: PullToRefreshState,
    refreshing: Boolean,
    onRefreshing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bookmarks by AudiobookProgress.bookmarks(context).collectAsStateWithLifecycle()
    // The listener's own feeds, on the hub beside his own books: this page is about him, and a
    // feed he brought is his in a way the archive's catalogue is not.
    val feeds by FeedStore.feeds().collectAsStateWithLifecycle()
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    // A bookmark written before the page kept chapter lengths gets them the first
    // time its book is in memory, so an old history row gains its numbers without
    // the book having to be played again.
    LaunchedEffect(bookmarks) {
        bookmarks.forEach { mark ->
            val held = AudiobookCache.books[mark.book.id]?.chapters ?: return@forEach
            AudiobookProgress.adopt(context, mark.book.id, held.asMarks())
        }
    }

    // The shelf is the most recent few, as covers to tap. The history is every
    // book he has listened to, with the chapter, the share and the day.
    val recent = remember(bookmarks) { bookmarks.take(RECENT_BOOKS) }
    val history = remember(bookmarks) { audiobookHistory(bookmarks) }
    // Over every bookmark, not only the rows below: the line under the heading is what
    // the record adds up to, and the capped line under the list says how much of it the
    // list is showing.
    val totals = remember(bookmarks) {
        audiobookTotals(bookmarks) { mark ->
            AudiobookCache.books[mark.book.id]?.chapters?.asMarks() ?: mark.chapters
        }
    }

    // A pull on the hub re-reads the shows he subscribes to. They are the only thing on this page
    // that comes from anywhere but his own device: his books, and where he got to in them, are
    // written here, and the bookmarks flow keeps them current without being asked.
    //
    // Read in reverse shelf order on purpose. The shelf is sorted by when a feed was last read, so
    // refreshing it first would put it last and turn the shelf upside down under him; last first
    // leaves every show where it was.
    fun refreshFeeds() {
        scope.launch {
            onRefreshing(true)
            try {
                feeds.asReversed().forEach { known ->
                    val result = runCatching { FeedFetch.resolve(known.feedUrl) }.getOrNull()
                    val fresh = (result as? FeedLookup.Found)?.feed ?: return@forEach
                    if (fresh.episodes.isNotEmpty()) FeedStore.subscribe(fresh)
                }
            } finally {
                onRefreshing(false)
            }
        }
    }

    // The hub is a bottom-bar tab's root: its title is in the page, at the size and place Library
    // and Explore use, and the bar over it is the app's own - with the account pill on it and no
    // back arrow, because there is nothing behind it to go back to. So it draws no bar of its own,
    // and its content starts at the foot of the app's. The puck for its pull comes with that bar,
    // so the frame is told not to draw a second one.
    BooksPageScaffold(
        pull = BooksPagePull(
            state = pullState,
            refreshing = refreshing,
            onRefresh = { refreshFeeds() },
            ownPuck = false,
        ),
        modifier = modifier,
        topInset = appBarInset,
        scrollState = listState,
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(listState, colour = MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = BooksLayout.MiniPlayerInset + BooksLayout.Space6,
            ),
            verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        ) {
            item(key = "audiobooks_page_title") {
                BooksPageTitle(stringResource(R.string.audiobooks_title), large = true)
            }
            item(key = "audiobook_entry", contentType = "entry-card") {
                EntryCard(
                    title = stringResource(R.string.audiobooks_title),
                    subtitle = stringResource(R.string.audiobooks_card_free),
                    icon = Tune13Icons.TabBooks,
                    // A door, not a scroll: the catalogue has a screen of its own.
                    onClick = onOpenCatalogue,
                    modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                )
            }
            // The door that adds a feed of his own, and the shelf of the ones already here. Both
            // sit on the hub with the books he is part way through, not behind the catalogue card.
            item(key = "audiobook_add_feed", contentType = "entry-card") {
                EntryCard(
                    title = stringResource(R.string.feeds_add_card),
                    subtitle = stringResource(R.string.feeds_add_card_subtitle),
                    icon = Icons.Rounded.Add,
                    onClick = onAddFeed,
                    modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                )
            }
            if (feeds.isNotEmpty()) {
                item(key = "audiobook_feeds_shelf", contentType = "feed-shelf") {
                    Column(verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3)) {
                        BooksSectionHeader(stringResource(R.string.feeds_yours))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = BooksLayout.PageGutter),
                            horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
                        ) {
                            // Every feed is in the Library's own section as a row, so the
                            // shelf shows the app's thirteen and nothing is lost.
                            items(
                                feeds.take(SHELF_MAX_CARDS),
                                key = { "feed:${it.id}" },
                                contentType = { _ -> "feed-card" },
                            ) { feed ->
                                FeedShelfCard(feed, FeedStore.unheard(feed), reduceMotion) { onOpenFeed(feed.id) }
                            }
                        }
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item(key = "audiobook_continue", contentType = "continue-shelf") {
                    Column(verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3)) {
                        BooksSectionHeader(stringResource(R.string.audiobooks_continue))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = BooksLayout.PageGutter),
                            horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
                        ) {
                            items(
                                recent,
                                key = { "continue:${it.book.id}" },
                                contentType = { _ -> "continue-card" },
                            ) { mark ->
                                ContinueCard(mark, reduceMotion, if (reduceMotion) Modifier else Modifier.animateItem()) {
                                    onOpenBook(mark.book)
                                }
                            }
                        }
                    }
                }
            }
            if (history.rows.isNotEmpty()) {
                item(key = "audiobook_history_title", contentType = "section-header") {
                    BooksSectionHeader(stringResource(R.string.audiobooks_history))
                }
                // What the record adds up to, above the rows it adds up: the books heard
                // out and the time heard in them, counted from the build that started
                // counting, and said so rather than left to read as all time.
                item(key = "audiobook_history_totals", contentType = "note") {
                    Text(
                        text = historyTotalsLine(totals),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                    )
                }
                items(history.rows, key = { "history:${it.book.id}" }, contentType = { _ -> "history-row" }) { mark ->
                    HistoryRow(mark, reduceMotion, if (reduceMotion) Modifier else Modifier.animateItem()) {
                        onOpenBook(mark.book)
                    }
                }
                // A record long enough to be cut says it was cut, rather than
                // ending at ten as if those were all the books there were.
                if (history.capped) {
                    item(key = "audiobook_history_capped", contentType = "note") {
                        Text(
                            text = stringResource(
                                R.string.audiobooks_history_capped,
                                history.rows.size,
                                history.total,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The catalogue: everything the archive has and everything the podcast directories have, behind
 * the card on the hub. Its own screen, so the hub stays about him and this stays about the books.
 *
 * One box, several indexes. The books are LibriVox's, the shows and the episodes come from the
 * podcast directories, and the feeds he brought are searched beside them. Each kind keeps its own
 * group under its own heading: a row that turns out to be an episode when he wanted a book is
 * worse than a row he never saw, and a heading is what tells them apart.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudiobookCatalogue(
    state: CatalogueState,
    onOpenBook: (AudiobookSummary) -> Unit,
    onOpenFeed: (String) -> Unit,
    onPreviewFeed: (String, KnownShow?) -> Unit,
    onBack: () -> Unit,
    /** The page's pull-to-refresh, as the page frame draws it. */
    pullState: PullToRefreshState,
    refreshing: Boolean,
    onRefreshing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val term = state.query.trim()
    // The listener's own feeds are searched beside the archive's, in one list: what he added is
    // part of what he can find here, and each row says which of the two it came from.
    val feeds by FeedStore.feeds().collectAsStateWithLifecycle()
    val feedHits = remember(term, feeds) { if (term.isEmpty()) emptyList() else FeedStore.matching(term) }
    val catalogueLabel = if (feedHits.isEmpty()) null else stringResource(R.string.feeds_from_catalogue)
    // Everything the page shows is read through the term it answers. A question already answered
    // shows its answer, a question not yet answered shows the wait, and neither shows the last
    // question's rows. The answers themselves live in [state], so opening a show over this page
    // and coming back finds them still here.
    val booksAnswer = state.booksFor(term)
    val books = booksAnswer?.books.orEmpty()
    val hasMore = booksAnswer?.hasMore == true
    val nextPage = booksAnswer?.nextPage
    val loading = booksAnswer == null
    val failed = booksAnswer?.failed == true
    // A further page belongs to the answer that asked for it, so it is scoped to its term like
    // everything else: a page that failed for one term cannot leave the next term's button saying
    // "Try again".
    val loadingMore = booksAnswer?.loadingMore == true
    val loadMoreFailed = booksAnswer?.loadMoreFailed == true
    // The directories' half of the same question. Held apart from the books, because the two
    // answer different questions and the page shows them as different things.
    val podcastsAnswer = state.podcastsFor(term)
    val shows = podcastsAnswer?.shows.orEmpty()
    val episodes = podcastsAnswer?.episodes.orEmpty()
    val podcastsLoading = term.isNotEmpty() && podcastsAnswer == null
    // A source that could not be asked is not a source that found nothing: the page has to be
    // able to say which happened, because "no podcasts or books found" for a name that is there
    // is the complaint this page was built to answer.
    val podcastsFailed = podcastsAnswer?.failed == true
    // What the page offers before anything is typed: the country's most listened shows, and the
    // books shelf of the same charts, since this is the books page.
    val topShows = state.topShows
    val bookShows = state.bookShows
    val scope = rememberCoroutineScope()
    // The search box is the list's first row, so the keyboard has to be taken off the list
    // itself: edge to edge, nothing else shortens it, and the results it just fetched would
    // open underneath the keyboard.
    val listState = state.listState
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    // Cards or rows: the page's own preference, so it opens the way it was left.
    val grid by AudiobookViewMode.grid(context).collectAsStateWithLifecycle()
    // Where he got to in the books he has opened, read once here rather than by
    // every card: a card that went to the store itself would recompose on every
    // tick of a playing book.
    val bookmarks by AudiobookProgress.bookmarks(context).collectAsStateWithLifecycle()
    // Settings has a switch for this; the page keeps still when it is on.
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    // Back out of the catalogue to the hub, rather than off the books entirely.
    BackHandler { onBack() }

    /**
     * Opening a show: straight to its preview when the row already carries the feed, and through
     * its Apple id when it came from a chart, which lists ids and not addresses. The preview is
     * the same door the address box opens - nothing is stored until Subscribe - so a show found
     * here is subscribed to exactly the way a pasted one is.
     *
     * What the row already says about the show goes with it: the preview draws the cover, the name
     * and the publisher from the first frame instead of waiting for the feed to arrive.
     */
    fun openShow(show: PodcastShow) {
        val known = KnownShow.of(show)
        when {
            PodcastSearch.subscribable(show.feedUrl) -> onPreviewFeed(show.feedUrl, known)
            show.id.isNotBlank() -> onPreviewFeed("https://podcasts.apple.com/podcast/id${show.id}", known)
        }
    }

    /**
     * Asks the archive for [term] and writes its answer for [retry], whichever ask it belongs to.
     * Shared by the ask on arrival and the pull, so a refresh cannot end up fetching something the
     * page does not read, or reading an answer nothing asked for.
     */
    suspend fun askBooks(term: String, retry: Int) {
        try {
            val page = LibriVox.search(term)
            AudiobookCache.pages[term] = page
            state.answerBooks(BooksAnswer(term, retry, page.books, page.hasMore, page.nextPage))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.answerBooks(BooksAnswer(term, retry, failed = true))
        }
    }

    /** The directories' answer for [term], on the same rule as [askBooks]. */
    suspend fun askPodcasts(term: String, retry: Int) {
        val found = runCatching { PodcastDirectory.search(term) }.getOrNull()
        state.answerPodcasts(
            PodcastsAnswer(
                term = term,
                retry = retry,
                shows = found?.shows.orEmpty(),
                episodes = found?.episodes.orEmpty(),
                // Nothing back at all, or a source that answered with something unreadable: either
                // way the page says so and offers the search again, rather than claiming nothing.
                failed = found == null || found.incomplete,
            ),
        )
    }

    /** The shelves the page opens on: the country's charts, and its shelf of books. */
    suspend fun chartShelves() {
        val country = PodcastDirectory.country()
        state.topShows = PodcastDirectory.chart(country)
        state.bookShows = PodcastDirectory.chart(country, genre = BOOKS_GENRE)
    }

    LaunchedEffect(term, state.booksRetry) {
        // The retry this ask belongs to, taken before the request: a retry tapped while the page is
        // in flight has to be able to tell its answer from this one, or it is swallowed.
        val asked = state.booksRetry
        if (state.booksAnswered(term, asked)) return@LaunchedEffect
        // A page read earlier in the visit is this question already answered.
        val cached = AudiobookCache.pages[term]
        if (cached != null && state.books?.term != term) {
            state.answerBooks(BooksAnswer(term, asked, cached.books, cached.hasMore, cached.nextPage))
            return@LaunchedEffect
        }
        // Typing is not a request: the archive is a non-profit, so only the last keystroke asks.
        if (term.isNotEmpty()) delay(SEARCH_DEBOUNCE_MS)
        askBooks(term, asked)
    }

    // The podcasts are asked on their own, so a directory that is slow or down cannot hold the
    // books back, and the books cannot hold the podcasts back either.
    LaunchedEffect(term, state.podcastsRetry) {
        if (term.isEmpty()) return@LaunchedEffect
        val asked = state.podcastsRetry
        if (state.podcastsAnswered(term, asked)) return@LaunchedEffect
        delay(SEARCH_DEBOUNCE_MS)
        askPodcasts(term, asked)
    }

    // The shelves before a search. Asked once for the visit, and only while the box is empty:
    // a chart is a browse, and a browse that reloads under every keystroke is a wasted request.
    LaunchedEffect(term) {
        if (term.isNotEmpty()) return@LaunchedEffect
        if (state.topShows.isNotEmpty() && state.bookShows.isNotEmpty()) return@LaunchedEffect
        chartShelves()
    }

    // A pull asks the same sources again for the same words, and re-charts the shelves when nothing
    // is typed: the answers are the page, so refreshing it is asking again. The retries are left
    // alone here - those belong to a failed answer's "try again", which has to tell its answer
    // apart from the one it replaces; a pull already knows what it is asking for.
    val pull = BooksPagePull(
        state = pullState,
        refreshing = refreshing,
        onRefresh = {
            scope.launch {
                onRefreshing(true)
                try {
                    coroutineScope {
                        launch { askBooks(term, state.booksRetry) }
                        if (term.isNotEmpty()) launch { askPodcasts(term, state.podcastsRetry) }
                        if (term.isEmpty()) launch { chartShelves() }
                    }
                } finally {
                    onRefreshing(false)
                }
            }
        },
    )

    BooksPageScaffold(
        pull = pull,
        topBar = {
            BooksControlBar(
                navigationIcon = {
                    BooksIconButton(Icons.Rounded.ArrowBack, stringResource(R.string.audiobooks_back), onBack)
                },
            ) {
                // One button, and the glyph says what the tap will do rather than
                // what the page is showing now. It turns over into the other one
                // instead of being swapped between frames, so the tap reads as the
                // page changing shape under it.
                AnimatedContent(
                    targetState = grid,
                    transitionSpec = {
                        if (reduceMotion) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith
                                (fadeOut() + scaleOut(targetScale = 0.8f))
                        }
                    },
                    label = "audiobooks-view-glyph",
                ) { asGrid ->
                    BooksIconButton(
                        icon = if (asGrid) Tune13Icons.ViewList else Tune13Icons.ViewGrid,
                        contentDescription = stringResource(
                            if (asGrid) R.string.audiobooks_view_list else R.string.audiobooks_view_grid,
                        ),
                    ) { AudiobookViewMode.toggle(context) }
                }
            }
        },
        modifier = modifier,
        scrollState = listState,
    ) { innerPadding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The width this page is actually laid out in, measured rather than
            // asked for: `screenWidthDp` reports the display rather than the window
            // in a freeform one, and lands a beat late while that window is dragged,
            // which is why the app measures its width everywhere else too
            // (MainActivity). The function the app's own grids use turns that width
            // into columns, so a phone gets two cards and a tablet fills out towards
            // five instead of this page being stuck at a pair.
            val gridColumns = libraryGrid(maxWidth - BooksLayout.PageGutter * 2).columns
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEdges(listState, colour = MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding(),
                    bottom = BooksLayout.MiniPlayerInset + BooksLayout.Space6 + imeBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
            ) {
                item(key = "audiobooks_page_title") {
                BooksPageTitle(stringResource(R.string.audiobooks_title))
            }
            item(key = "audiobook_search", contentType = "search-field") {
                    BooksSearchField(
                        value = state.query,
                        onValueChange = { state.query = it },
                        placeholder = stringResource(R.string.podcasts_search_hint),
                        leadingIcon = Icons.Rounded.Search,
                        modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                        trailing = if (state.query.isNotEmpty()) {
                            {
                                BooksIconButton(Icons.Rounded.Close, stringResource(R.string.clear_search)) { state.query = "" }
                            }
                        } else null,
                    )
                }
                // Before anything is typed: what the country is listening to, and its books shelf.
                if (term.isEmpty() && topShows.isNotEmpty()) {
                    item(key = "podcast_top_shelf", contentType = "podcast-shelf") {
                        PodcastShelf(stringResource(R.string.podcasts_top), topShows, reduceMotion) { openShow(it) }
                    }
                }
                if (term.isEmpty() && bookShows.isNotEmpty()) {
                    item(key = "podcast_books_shelf", contentType = "podcast-shelf") {
                        PodcastShelf(stringResource(R.string.podcasts_books_shelf), bookShows, reduceMotion) { openShow(it) }
                    }
                }
                if (feedHits.isNotEmpty()) {
                    items(feedHits, key = { "feedhit:${it.id}" }, contentType = { _ -> "feed-row" }) { feed ->
                        FeedRow(
                            feed = feed,
                            unheard = FeedStore.unheard(feed),
                            source = stringResource(R.string.feeds_your_library),
                            reduceMotion = reduceMotion,
                            modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                        ) { onOpenFeed(feed.id) }
                    }
                }
                // The shows, then the episodes, then the books: a show is the thing to subscribe to,
                // an episode is the way into a show the show search never named, and the books keep
                // their own group at the end of the podcasts rather than being buried under them.
                if (term.isNotEmpty() && shows.isNotEmpty()) {
                    item(key = "podcast_shows_title", contentType = "section-header") {
                        BooksSectionHeader(stringResource(R.string.podcasts_shows))
                    }
                    // The view button in the top bar shapes the shows as well as the books.
                    // It used to shape the books only, and a search that found shows and no
                    // books left the button flipping its own glyph and nothing on the page:
                    // a control that looked broken. A show is the same kind of thing as a
                    // book here - a cover with a name under it - so it takes the same answer.
                    if (grid) {
                        items(
                            shows.chunked(gridColumns),
                            key = { row -> "showgrid:${PodcastSearch.key(row.first())}" },
                            contentType = { _ -> "show-grid-row" },
                        ) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (reduceMotion) Modifier else Modifier.animateItem())
                                    .padding(horizontal = BooksLayout.PageGutter),
                                horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
                            ) {
                                row.forEach { show ->
                                    PodcastShelfCard(show, reduceMotion, Modifier.weight(1f)) { openShow(show) }
                                }
                                repeat(gridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        items(shows, key = { "show:${PodcastSearch.key(it)}" }, contentType = { _ -> "show-row" }) { show ->
                            PodcastShowRow(show, reduceMotion, if (reduceMotion) Modifier else Modifier.animateItem()) { openShow(show) }
                        }
                    }
                }
                if (term.isNotEmpty() && episodes.isNotEmpty()) {
                    item(key = "podcast_episodes_title", contentType = "section-header") {
                        BooksSectionHeader(stringResource(R.string.feeds_episodes))
                    }
                    items(episodes, key = { "episode:${it.id}" }, contentType = { _ -> "episode-row" }) { hit ->
                        PodcastEpisodeRow(hit, reduceMotion, if (reduceMotion) Modifier else Modifier.animateItem()) {
                            // An episode belongs to a show, so the tap goes to that show: its own page
                            // when it is already his, and its preview when it is not. What it must not
                            // do is drop him in front of an empty address box - he picked an episode,
                            // not a link.
                            // Same show, same feed: the addresses are compared the way the search
                            // compares them, since one directory writes a feed as http and another as
                            // https, with or without a `www.` or a trailing slash.
                            val wanted = PodcastSearch.normalize(hit.feedUrl)
                            val owned = if (wanted.isEmpty()) null else feeds.firstOrNull {
                                PodcastSearch.normalize(it.feedUrl) == wanted
                            }
                            if (owned != null) onOpenFeed(owned.id) else onPreviewFeed(hit.feedUrl, KnownShow.of(hit))
                        }
                    }
                }
                if (term.isNotEmpty() && podcastsFailed) item(key = "podcasts_failed", contentType = "status-card") {
                    BooksStatusCard(
                        title = stringResource(R.string.podcasts_partial_title),
                        message = stringResource(R.string.podcasts_partial_message),
                        action = stringResource(R.string.audiobooks_retry),
                        onAction = { state.podcastsRetry += 1 },
                        modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                    )
                }
                // The books keep their heading only when there is a books group to head: a query that
                // found shows and no books should not leave an empty "Results" hanging over nothing.
                if (term.isEmpty() || books.isNotEmpty() || loading || failed) item(key = "audiobook_list_title", contentType = "section-header") {
                    BooksSectionHeader(
                        stringResource(if (term.isEmpty()) R.string.audiobooks_popular else R.string.audiobooks_results),
                    )
                }
                when {
                    loading && books.isEmpty() -> item(key = "audiobooks_loading", contentType = "skeleton") {
                        BooksShelfPlaceholder(label = stringResource(R.string.audiobooks_search_hint))
                    }
                    failed && books.isEmpty() -> item(key = "audiobooks_error", contentType = "status-card") {
                        BooksStatusCard(
                            title = stringResource(R.string.audiobooks_error),
                            message = stringResource(R.string.audiobooks_empty),
                            action = stringResource(R.string.audiobooks_retry),
                            onAction = { state.booksRetry += 1 },
                            modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                        )
                    }
                    books.isEmpty() && feedHits.isEmpty() && shows.isEmpty() && episodes.isEmpty() &&
                        !podcastsLoading && !podcastsFailed -> item(key = "audiobooks_empty", contentType = "status-card") {
                        BooksStatusCard(
                            title = stringResource(R.string.podcasts_empty),
                            message = stringResource(R.string.podcasts_search_hint),
                            // The action clears the box, so it says so: "Back" here was a button
                            // labelled with the way off the page that did not leave it.
                            action = stringResource(R.string.clear_search),
                            onAction = { state.query = "" },
                            modifier = Modifier.padding(horizontal = BooksLayout.PageGutter),
                        )
                    }
                }
                if (grid) {
                    // Cards, as many to a row as the width gives - two on a phone, up to
                    // five on a tablet. Chunked here rather than in a second lazy grid:
                    // the page is one column of sections, and a grid of its own inside it
                    // would need a height nobody can give it.
                    items(books.chunked(gridColumns), key = { row -> "grid:${row.first().id}" }) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                // Cards arrive and move as the page changes around them,
                                // rather than being redrawn where they now belong - unless
                                // the setting says the page should keep still.
                                .then(if (reduceMotion) Modifier else Modifier.animateItem())
                                .padding(horizontal = BooksLayout.PageGutter),
                            horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
                        ) {
                            row.forEach { book ->
                                // Where he got to in this book, or null for one he has
                                // never opened: the chapters the page is holding, or the
                                // ones the bookmark kept, exactly as the history reads them.
                                val mark = bookmarks.firstOrNull { it.book.id == book.id }
                                val chapters = AudiobookCache.books[book.id]?.chapters?.asMarks() ?: mark?.chapters.orEmpty()
                                val place = mark?.let { audiobookCardPlace(it.fileName, it.positionMs, chapters) }
                                BookCard(book, place, reduceMotion, Modifier.weight(1f), label = catalogueLabel) { onOpenBook(book) }
                            }
                            // The last row of an odd count keeps its card's width.
                            repeat(gridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(books, key = { "book:${it.id}" }, contentType = { _ -> "book-row" }) { book ->
                        BookRow(book, reduceMotion, if (reduceMotion) Modifier else Modifier.animateItem(), label = catalogueLabel) { onOpenBook(book) }
                    }
                }
                if (hasMore && books.isNotEmpty()) item(key = "audiobooks_more", contentType = "more") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        // Melo's: one button, its label saying it is loading, disabled until the page
                        // arrives - not a second dead button while the request is in flight.
                        BooksTextButton(
                            text = stringResource(
                                when {
                                    loadingMore -> R.string.audiobooks_loading_more
                                    // A page that failed says so on the button itself: the list
                                    // above it stays, and this is the tap that asks again.
                                    loadMoreFailed -> R.string.audiobooks_retry
                                    else -> R.string.audiobooks_load_more
                                },
                            ),
                            enabled = !loadingMore,
                            onClick = {
                                val page = nextPage ?: return@BooksTextButton
                                val extended = booksAnswer ?: return@BooksTextButton
                                state.books = extended.copy(loadingMore = true, loadMoreFailed = false)
                                scope.launch {
                                    try {
                                        val next = LibriVox.search(term, page = page)
                                        val grown = (extended.books + next.books).distinctBy(AudiobookSummary::id)
                                        val more = next.hasMore && next.books.isNotEmpty()
                                        val following = next.nextPage.takeIf { more }
                                        AudiobookCache.pages[term] = AudiobookPage(grown, more, following)
                                        // The keystroke may have moved on while this page was on its
                                        // way: it is the old term's page, and it is only written to
                                        // the answer that asked for it.
                                        val held = state.books
                                        if (held != null && held.term == term) {
                                            state.books = if (state.asksFor(term)) {
                                                held.copy(
                                                    books = grown,
                                                    hasMore = more,
                                                    nextPage = following,
                                                    loadingMore = false,
                                                    loadMoreFailed = false,
                                                )
                                            } else {
                                                // Nobody is looking at it now; it is still put down,
                                                // so returning to that term does not find it loading.
                                                held.copy(loadingMore = false)
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        // The list already here stays; the button says the page
                                        // did not arrive and asks again on the next tap.
                                        val held = state.books
                                        if (held != null && held.term == term) {
                                            state.books = held.copy(loadingMore = false, loadMoreFailed = true)
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                item(key = "audiobook_credit", contentType = "note") {
                    Text(
                        stringResource(R.string.audiobooks_credit),
                        modifier = Modifier.padding(horizontal = BooksLayout.PageGutter, vertical = BooksLayout.Space2),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AudiobookDetail(
    summary: AudiobookSummary,
    onBack: () -> Unit,
    onPlay: (chapters: List<Song>, startIndex: Int, startPositionMs: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var book by remember(summary.id) { mutableStateOf(AudiobookCache.books[summary.id]) }
    var loading by remember(summary.id) { mutableStateOf(book == null) }
    var failed by remember(summary.id) { mutableStateOf(false) }
    var retry by rememberSaveable(summary.id) { mutableIntStateOf(0) }
    val bookmarks by AudiobookProgress.bookmarks(context).collectAsStateWithLifecycle()
    val bookmark = bookmarks.firstOrNull { it.book.id == summary.id }
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // Back inside a book returns to the list rather than leaving the page.
    BackHandler { onBack() }

    LaunchedEffect(summary.id, retry) {
        if (book != null) return@LaunchedEffect
        loading = true
        failed = false
        try {
            book = LibriVox.book(summary.id)?.also { AudiobookCache.books[summary.id] = it }
            failed = book == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    BooksPageScaffold(
        topBar = {
            // A book's own page keeps its way back, and its title is the one its own header draws: the
            // bar has nothing to add.
            BooksControlBar(
                navigationIcon = {
                    BooksIconButton(Icons.Rounded.ArrowBack, stringResource(R.string.audiobooks_back), onBack)
                },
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
                bottom = BooksLayout.MiniPlayerInset + BooksLayout.Space6,
            ),
            verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        ) {
            val shown = book
            if (shown == null) {
                if (loading) item(key = "book_loading", contentType = "skeleton") {
                    BooksShelfPlaceholder(label = stringResource(R.string.audiobooks_title))
                } else if (failed) item(key = "book_error", contentType = "status-card") {
                    BooksStatusCard(
                        title = stringResource(R.string.audiobooks_book_error),
                        message = stringResource(R.string.audiobooks_error),
                        action = stringResource(R.string.audiobooks_retry),
                        onAction = { retry += 1 },
                    )
                }
                return@LazyColumn
            }
            item(key = "book_header", contentType = "book-header") {
                // The book opens rather than snapping: the header fades up a
                // little from below, once, when the page arrives.
                var settled by remember(shown.id) { mutableStateOf(false) }
                LaunchedEffect(shown.id) { settled = true }
                val arrival by animateFloatAsState(
                    targetValue = if (settled) 1f else 0f,
                    animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.8f, stiffness = 380f),
                    label = "book-header-arrival",
                )
                Row(
                    modifier = Modifier.graphicsLayer {
                        alpha = arrival
                        translationY = (1f - arrival) * 24f
                    },
                    horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BooksArtwork(
                        url = LibriVox.coverOf(shown.id),
                        contentDescription = null,
                        shape = BooksLayout.ArtworkShape,
                        reduceMotion = reduceMotion,
                        modifier = Modifier.size(BooksLayout.HeaderArtwork),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BooksLayout.Space1)) {
                        Text(
                            shown.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (shown.author.isNotBlank()) {
                            Text(shown.author, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        val facts = listOf(
                            "${shown.chapters.size} ${stringResource(R.string.audiobooks_chapters)}",
                            shown.runtime,
                            shown.language,
                        ).filter(String::isNotBlank).joinToString(" · ")
                        Text(facts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item(key = "book_play", contentType = "book-play") {
                val resumeAt = bookmark?.let { mark -> shown.chapters.indexOfFirst { it.fileName == mark.fileName }.takeIf { it >= 0 } }
                val chapters = remember(shown) { shown.tracksOf(summary) }
                Column(verticalArrangement = Arrangement.spacedBy(BooksLayout.Space2)) {
                    BooksPrimaryButton(
                        text = if (resumeAt != null && bookmark != null) {
                            "${stringResource(R.string.audiobooks_continue_book)} · ${shown.chapters[resumeAt].title}"
                        } else {
                            stringResource(R.string.audiobooks_play)
                        },
                        icon = Icons.Rounded.PlayArrow,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (resumeAt != null && bookmark != null) {
                                onPlay(chapters, resumeAt, bookmark.positionMs)
                                AudiobookProgress.start(
                                    context,
                                    summary,
                                    shown.chapters.asMarks(),
                                    shown.chapters[resumeAt].fileName,
                                    bookmark.positionMs,
                                )
                            } else {
                                onPlay(chapters, 0, 0L)
                                AudiobookProgress.start(context, summary, shown.chapters.asMarks(), shown.chapters.first().fileName)
                            }
                        },
                    )
                    if (resumeAt != null && bookmark != null) {
                        val listened = shown.chapters.take(resumeAt).sumOf { it.durationSec ?: 0 } * 1000L + bookmark.positionMs
                        val total = shown.chapters.sumOf { it.durationSec ?: 0 } * 1000L
                        // Same rule as the history: a book with a chapter of unknown
                        // length has no honest total, so it gets no bar rather than a
                        // bar that claims he is further in than he is.
                        if (total > 0 && shown.chapters.all { (it.durationSec ?: 0) > 0 }) {
                            BooksProgressBar(
                                progress = { listened.toFloat() / total },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        BooksTextButton(stringResource(R.string.audiobooks_start_over)) {
                            onPlay(chapters, 0, 0L)
                            AudiobookProgress.start(context, summary, shown.chapters.asMarks(), shown.chapters.first().fileName)
                        }
                    }
                }
            }
            if (shown.description.isNotBlank()) item(key = "book_description", contentType = "about") {
                Text(
                    shown.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item(
                key = "book_chapters_title",
                contentType = "section-header",
            ) {
                BooksSectionHeader(stringResource(R.string.audiobooks_chapters))
            }
            items(
                shown.chapters.size,
                key = { shown.chapters[it].fileName },
                contentType = { _ -> "chapter-row" },
            ) { index ->
                val chapter = shown.chapters[index]
                val chapters = remember(shown) { shown.tracksOf(summary) }
                ChapterRow(
                    number = index + 1,
                    reduceMotion = reduceMotion,
                    title = chapter.title,
                    durationSec = chapter.durationSec,
                    playing = bookmark?.fileName == chapter.fileName,
                    coverUrl = LibriVox.coverOf(shown.id),
                ) {
                    onPlay(chapters, index, 0L)
                    AudiobookProgress.start(context, summary, shown.chapters.asMarks(), chapter.fileName)
                }
            }
        }
    }
}

/**
 * A shelf of shows the directories are charting: what the page offers somebody who has not typed
 * anything yet, and the only way to find a show whose name he does not already know.
 */
@Composable
private fun PodcastShelf(
    title: String,
    shows: List<PodcastShow>,
    reduceMotion: Boolean,
    onOpen: (PodcastShow) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(BooksLayout.Space3)) {
        BooksSectionHeader(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = BooksLayout.PageGutter),
            horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        ) {
            // A chart row has no feed to be keyed by, and two rows with the same key would stop
            // the list rather than show it: a shelf is a fixed order, so its place is its key.
            // A chart row is a row of cards, so it stops at the app's ceiling; the
            // shows below it in the same chart rotate in as the chart moves.
            items(
                minOf(shows.size, SHELF_MAX_CARDS),
                key = { index -> "shelf:$index" },
                contentType = { _ -> "show-card" },
            ) { index ->
                val show = shows[index]
                PodcastShelfCard(show, reduceMotion, Modifier.width(BooksLayout.ContinueCardWidth)) { onOpen(show) }
            }
        }
    }
}

/** One show on a shelf: its cover, its name and who makes it. */
@Composable
private fun PodcastShelfCard(
    show: PodcastShow,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(BooksLayout.ContinueCardGap),
    ) {
        BooksArtwork(
            url = show.coverUrl,
            contentDescription = null,
            shape = BooksLayout.CardShape,
            reduceMotion = reduceMotion,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Text(show.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (show.author.isNotBlank()) {
            Text(
                show.author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A show a search found: its cover, its name, who makes it and how much of it there is. */
@Composable
private fun PodcastShowRow(show: PodcastShow, reduceMotion: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = BooksLayout.PageGutter, vertical = BooksLayout.Space1)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BooksArtwork(
            url = show.coverUrl,
            contentDescription = null,
            shape = BooksLayout.ArtworkShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.size(BooksLayout.RowArtwork),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                show.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = listOf(
                show.author,
                if (show.episodeCount > 0) {
                    pluralStringResource(R.plurals.feeds_episode_count, show.episodeCount, show.episodeCount)
                } else {
                    ""
                },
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

/**
 * An episode a search found: its name, and the show it belongs to.
 *
 * The show is on the row because an episode on its own is a recording with no home: the row says
 * which show it came from, and tapping it opens that show's preview, which is where subscribing
 * happens. It is not a player and not a subscription of its own - an episode is a way in.
 *
 * Drawn in two places: the results it was found in, and the top of the show's preview while that
 * show's feed is still being read, where the row is the one thing about it already in hand. There
 * it is a fact rather than a door, which is why [onClick] can be null.
 */
@Composable
internal fun PodcastEpisodeRow(
    hit: PodcastEpisodeHit,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = BooksLayout.PageGutter, vertical = BooksLayout.Space1)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BooksArtwork(
            url = hit.coverUrl,
            contentDescription = null,
            shape = BooksLayout.ArtworkShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.size(BooksLayout.RowArtwork),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                hit.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val date = if (hit.publishedAt > 0) {
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(hit.publishedAt))
            } else {
                ""
            }
            val details = listOf(
                hit.show,
                hit.durationSec?.let { seconds -> String.format("%d:%02d", seconds / 60, seconds % 60) }.orEmpty(),
                date,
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

/** A book in the list: its cover, its title and one line of who wrote it and how long it runs. */
@Composable
private fun BookRow(
    book: AudiobookSummary,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    label: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = BooksLayout.PageGutter, vertical = BooksLayout.Space1)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BooksArtwork(
            url = LibriVox.coverOf(book.id),
            contentDescription = null,
            shape = BooksLayout.ArtworkShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.size(BooksLayout.RowArtwork),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                book.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = listOf(book.author, book.runtime, label.orEmpty()).filter(String::isNotBlank).joinToString(" · ")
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

/** A book he is partway through, as Melo draws it in the shelf above the list. */
@Composable
private fun ContinueCard(
    mark: AudiobookBookmark,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    // The chapters the page is holding for the book, or the ones the bookmark
    // kept: a cold start has nothing fetched yet and the card still says where
    // he is, the same two sources the history row reads.
    val chapters = AudiobookCache.books[mark.book.id]?.chapters?.asMarks() ?: mark.chapters
    val place = audiobookCardPlace(mark.fileName, mark.positionMs, chapters)
    val placeLine = place?.let { cardPlaceLine(it) }
    Column(
        modifier
            .width(BooksLayout.ContinueCardWidth)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(BooksLayout.ContinueCardGap),
    ) {
        BooksArtwork(
            url = LibriVox.coverOf(mark.book.id),
            contentDescription = null,
            shape = BooksLayout.CardShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            progress = place?.bar,
        )
        Text(
            mark.book.title,
            style = MaterialTheme.typography.titleSmall,
            // Two lines whether the title needs them or not, so a shelf of cards
            // shares one baseline and the covers stay level.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            mark.book.author,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (placeLine != null) {
            Text(
                placeLine,
                style = MaterialTheme.typography.bodySmall,
                // The line is the news on the card, so it is set in the app's text
                // colour rather than the grey the author above it wears.
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The card's place line: the chapter and the share, short enough for a card. */
@Composable
private fun cardPlaceLine(place: AudiobookCardPlace): String? {
    // A card is 150 dp wide, so the line carries only what it exists for: the
    // chapter he is in, and how far through the book he is. "of 37" is the first
    // thing an ellipsis eats, and the share is the number worth keeping. No
    // share, no line at all: a chapter number on its own says less than the cover.
    val percent = place.percent ?: return null
    return stringResource(R.string.audiobooks_card_chapter, place.chapterIndex + 1, percent)
}

/** One chapter: the book's cover, its number, its name, and how long it runs. */
@Composable
private fun ChapterRow(
    number: Int,
    /** The page's own reading of the reduce-animation setting, so a list of chapters asks once. */
    reduceMotion: Boolean,
    title: String,
    durationSec: Int?,
    playing: Boolean,
    /** The book's own cover: a chapter belongs to a book, and a row of numbers and names alone
     *  was the one list in the app with no picture in it. */
    coverUrl: String?,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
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
        Text(
            number.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(20.dp),
        )
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (playing) FontWeight.Bold else FontWeight.SemiBold,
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


/**
 * How many covers the shelf shows: the most recent few, which is what a quick
 * resume needs.
 */
// The shelf is the app's ceiling for a row of cards: thirteen, and the history
// list under it still holds every book he has opened.
private const val RECENT_BOOKS = SHELF_MAX_CARDS

/**
 * How far the history runs before it stops and says it has stopped. Thirty books
 * is a page of its own, and a record that pushes the page down that far stops
 * being a record and becomes the page.
 */
private const val HISTORY_BOOKS = 10

/**
 * The listening history: every book he has listened to, most recently first.
 *
 * The bookmarks themselves, not what is left over after the shelf. The leftover
 * version left the record empty for anyone with fewer than six books, which is
 * exactly the listener who has only just started and most wants to see where he
 * got to. A cover in a carousel and a row that says the chapter, the share and
 * the day are not the same list twice. [capped] says whether a long record was
 * cut, so the page can say so rather than quietly dropping the tail.
 */
internal data class AudiobookHistory(val rows: List<AudiobookBookmark>, val total: Int) {
    val capped: Boolean get() = total > rows.size
}

/** The history of [bookmarks], most recently listened first, at most [limit] rows. */
internal fun audiobookHistory(
    bookmarks: List<AudiobookBookmark>,
    limit: Int = HISTORY_BOOKS,
): AudiobookHistory = AudiobookHistory(bookmarks.take(limit), bookmarks.size)

/**
 * What the whole record adds up to: the books heard out, and the time heard in them.
 *
 * Over every bookmark kept, not only the ten rows the page lists: a total that stopped
 * at the end of the list would be the list's total, and this line is the record's.
 * [chaptersOf] is how the page reaches a row's chapter lengths - the ones in memory
 * first, the ones the bookmark kept second - so a row that has just been opened is
 * counted the same way the row itself reads.
 */
internal data class AudiobookTotals(val finished: Int, val listenedMs: Long)

internal fun audiobookTotals(
    bookmarks: List<AudiobookBookmark>,
    chaptersOf: (AudiobookBookmark) -> List<AudiobookChapterMark> = { it.chapters },
): AudiobookTotals = AudiobookTotals(
    finished = bookmarks.count { mark ->
        audiobookPlace(mark.fileName, mark.positionMs, chaptersOf(mark))?.finished == true
    },
    listenedMs = bookmarks.sumOf { it.listened },
)

/**
 * How much of the book the history row may say is left, in milliseconds: the place's
 * own figure, and only when it can be stood behind.
 *
 * A book with a chapter of unknown length has no total to subtract from, so it has no
 * time left to give - the same condition the share is refused on. A book heard out has
 * none either: there is nothing left to fill, and the row carries a tick instead.
 */
internal fun audiobookTimeLeft(place: AudiobookPlace?, finished: Boolean): Long? =
    if (place == null || !place.measured || finished) null else place.leftMs

/**
 * One book as a card: the cover with its hairline, its title, its author, and
 * - for a book he has opened - where he got to. Flat, on the cover's own rim,
 * and dipping under a finger.
 *
 * A card rather than a wider row, because that is the whole point of the grid:
 * the cover is the thing being browsed, and a row shrinks it to a thumbnail.
 * The press is the same shape the app uses elsewhere — a small scale, no
 * ripple — so the card answers the finger without a Material splash appearing
 * under it.
 */
@Composable
private fun BookCard(
    book: AudiobookSummary,
    /** Where he got to in this book, or null for one he has never opened. */
    place: AudiobookCardPlace?,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    label: String? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val placeLine = place?.let { cardPlaceLine(it) }
    val scale by animateFloatAsState(
        // The dip is a movement like any other: with the setting on, the card
        // answers the finger with nothing at all.
        targetValue = if (pressed && !reduceMotion) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "book-card-press",
    )
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(BooksLayout.Space1),
    ) {
        BooksArtwork(
            url = LibriVox.coverOf(book.id),
            contentDescription = null,
            shape = BooksLayout.CardShape,
            // Flat, as Melo's cards are: the cover's own rim is what separates it
            // from the page, and a card lifting on a shadow is a second kind of
            // surface beside every other card in the app.
            reduceMotion = reduceMotion,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            progress = place?.bar,
        )
        Text(
            book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // Two lines whether the title needs them or not, so a row of cards
            // shares one baseline and the covers stay level.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val details = listOf(book.author, book.runtime, label.orEmpty()).filter(String::isNotBlank).joinToString(" · ")
        if (details.isNotEmpty()) {
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // The chapter and the share, under the author - only for a book he has
        // opened, and only where the page can measure it. A book nobody has
        // started keeps its two lines, which is what keeps the shelf even.
        if (placeLine != null) {
            Text(
                placeLine,
                style = MaterialTheme.typography.bodySmall,
                // The line is the news on the card, so it is set in the app's text
                // colour rather than the grey the author above it wears.
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * One book in the listening history: where he got to, how much is left, and when.
 *
 * The place is worked out from the book's own chapters when they are still in
 * hand — the page keeps the last few books it opened — and falls back to the
 * time inside the chapter when they are not, rather than inventing a share of
 * a book it cannot measure.
 *
 * A book heard out is not a place with a share and a line under it: it carries a
 * tick instead of the line, because there is nothing left to fill and the number
 * beside it would only say 100%.
 */
@Composable
private fun HistoryRow(
    mark: AudiobookBookmark,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    // The chapters the page is holding, or the ones the bookmark kept. On a cold
    // start nothing has been fetched yet, and the row still has to say which
    // chapter he is in and how far in.
    val chapters = AudiobookCache.books[mark.book.id]?.chapters?.asMarks() ?: mark.chapters
    val place = audiobookPlace(mark.fileName, mark.positionMs, chapters)
    // Finished is the place's own answer rather than a flag kept beside it: the
    // bookmark says where he stopped, and stopping at the end of the last chapter
    // is what finished means.
    val finished = place?.finished == true
    val date = historyDay(remember(mark.updatedAt) { audiobookWhen(mark.updatedAt) })
    // How much of the book is still to hear. Only when every chapter's length is
    // known: the same condition the share is refused on, because a total short by an
    // unknown chapter cannot say what is left of it either.
    val left = audiobookTimeLeft(place, finished)?.let { historyLeft(it) }
    val where = when {
        place != null -> listOfNotNull(
            stringResource(R.string.audiobooks_history_chapter, place.chapterIndex + 1, place.chapterCount),
            // A finished book has no share worth writing beside a tick, and a book with a
            // chapter of unknown length has no share that can be stood behind: the
            // missing chapter could put the true figure either side of it.
            if (place.measured && !finished) stringResource(R.string.audiobooks_history_percent, place.percent) else null,
        ).joinToString(" · ")
        mark.positionMs > 0 -> String.format("%d:%02d", mark.positionMs / 60000, (mark.positionMs / 1000) % 60)
        else -> ""
    }
    // How far in he is, drawn as a line that fills to its place as the row
    // arrives: the number beside it says the same thing, but the line is what
    // the eye reads first. Keyed on the book and not on the share, because the
    // bookmark is written every few seconds while he listens: a line that
    // restarted from nothing on every tick would flicker under him. It fills
    // from wherever it already is to wherever he is now.
    val reached = remember(mark.book.id) { Animatable(0f) }
    LaunchedEffect(mark.book.id, place?.percent) {
        reached.animateTo(
            targetValue = (place?.percent ?: 0) / 100f,
            animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.8f, stiffness = 300f),
        )
    }
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = BooksLayout.PageGutter, vertical = BooksLayout.Space1)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BooksArtwork(
            url = LibriVox.coverOf(mark.book.id),
            contentDescription = null,
            shape = BooksLayout.ArtworkShape,
            reduceMotion = reduceMotion,
            modifier = Modifier.size(BooksLayout.RowArtwork),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                mark.book.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val line = listOf(where, date).filter(String::isNotBlank).joinToString(" · ")
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (place != null && place.measured && !finished) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = BooksLayout.Space1),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(BooksLayout.Space2),
                ) {
                    BooksProgressBar(progress = { reached.value }, modifier = Modifier.weight(1f))
                    if (left != null) {
                        Text(
                            left,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        // A tick where the line would have been, at the row's own trailing edge: a
        // book heard out is said in one mark, not in a bar that is full.
        if (finished) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = stringResource(R.string.audiobooks_history_finished_mark),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * How much of the book is still to hear, in the same long form the page writes a book's
 * runtime in: "11 h 32 min left", "45 min left", and under a minute "Less than a minute
 * left". A short form here beside a long one on the book page would be two styles on one
 * screen.
 */
@Composable
private fun historyLeft(leftMs: Long): String {
    val seconds = (leftMs / 1000L).coerceAtLeast(0L)
    return if (seconds < 60) {
        stringResource(R.string.audiobooks_history_left_less)
    } else {
        stringResource(R.string.audiobooks_history_left, longDuration(seconds))
    }
}

/** "11 h 32 min" from an hour up, "45 min" below: the page's own way of writing a length. */
@Composable
private fun longDuration(seconds: Long): String {
    val minutes = (seconds / 60L).coerceAtLeast(0L)
    return if (minutes >= 60L) {
        stringResource(R.string.hours_minutes_long, (minutes / 60L).toInt(), (minutes % 60L).toInt())
    } else {
        stringResource(R.string.minutes_short, minutes.toInt())
    }
}

/** The day a row was last listened to: "Today", "Yesterday", "3 days ago", or the date. */
@Composable
private fun historyDay(day: AudiobookWhen): String = when {
    day.days <= 0L -> stringResource(R.string.audiobooks_history_today)
    day.days == 1L -> stringResource(R.string.audiobooks_history_yesterday)
    // Up to a week a count of days is easier to place than a date; past that the day
    // itself is what a listener is looking for.
    day.days < 7L -> pluralStringResource(
        R.plurals.audiobooks_history_days_ago,
        day.days.toInt(),
        day.days.toInt(),
    )
    else -> historyDate(day.date)
}

/** "Dec 21", or "Dec 21, 2025" for a day in another year. */
@Composable
private fun historyDate(date: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    // Read, not remembered: it is a cheap call, and a page left open across New Year
    // would otherwise keep last year's answer.
    val thisYear = LocalDate.now().year
    // The platform's own order for the locale - "Dec 21" in English, "21 ديسمبر" in
    // Arabic - rather than a pattern written here for one language.
    val pattern = remember(locale, date.year, thisYear) {
        android.text.format.DateFormat.getBestDateTimePattern(
            locale,
            if (date.year == thisYear) "MMMd" else "yMMMd",
        )
    }
    return remember(date, locale, pattern) {
        DateTimeFormatter.ofPattern(pattern, locale).format(date)
    }
}

/**
 * The line above the history: what the record adds up to, and that the count starts
 * here rather than covering every book he has ever heard.
 */
@Composable
private fun historyTotalsLine(totals: AudiobookTotals): String {
    val finished = if (totals.finished == 0) {
        stringResource(R.string.audiobooks_history_none_finished)
    } else {
        pluralStringResource(R.plurals.audiobooks_history_finished, totals.finished, totals.finished)
    }
    val listened = stringResource(
        R.string.audiobooks_history_listened,
        longDuration(totals.listenedMs / 1000L),
    )
    return finished + " · " + listened
}

/** Keeps the open book across rotation: an id, a title, an author and a runtime. */
private val AudiobookSummarySaver = androidx.compose.runtime.saveable.listSaver<AudiobookSummary?, String>(
    save = { book -> book?.let { listOf(it.id, it.title, it.author, it.runtime) } ?: emptyList() },
    restore = { saved -> saved.takeIf { it.size == 4 }?.let { AudiobookSummary(it[0], it[1], it[2], it[3]) } },
)

/**
 * Keeps the heading of a show's preview across rotation.
 *
 * The heading is what the page draws before its feed has been read, and a rebuild in the middle of
 * that read would otherwise put the page back to a bare wait - the very thing the heading is
 * there to stop. The row's facts are saved as they are, and the episode he tapped with them.
 */
private val KnownShowSaver = androidx.compose.runtime.saveable.listSaver<KnownShow?, String>(
    save = { known ->
        if (known == null) {
            emptyList()
        } else {
            listOf(known.title, known.author, known.coverUrl.orEmpty(), known.episodeCount.toString()) +
                (known.episode?.let { episode ->
                    listOf(
                        "episode",
                        episode.id,
                        episode.title,
                        episode.show,
                        episode.feedUrl,
                        episode.coverUrl.orEmpty(),
                        episode.publishedAt.toString(),
                        episode.durationSec?.toString().orEmpty(),
                    )
                } ?: emptyList())
        }
    },
    restore = { saved ->
        if (saved.size < 4) {
            null
        } else {
            KnownShow(
                title = saved[0],
                author = saved[1],
                coverUrl = saved[2].takeIf { it.isNotEmpty() },
                episodeCount = saved[3].toIntOrNull() ?: 0,
                episode = if (saved.size == 12 && saved[4] == "episode") {
                    PodcastEpisodeHit(
                        id = saved[5],
                        title = saved[6],
                        show = saved[7],
                        feedUrl = saved[8],
                        coverUrl = saved[9].takeIf { it.isNotEmpty() },
                        publishedAt = saved[10].toLongOrNull() ?: 0L,
                        durationSec = saved[11].toIntOrNull(),
                    )
                } else {
                    null
                },
            )
        }
    },
)
