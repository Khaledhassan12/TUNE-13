package khaled.hassan.tune13.ui.screens

import khaled.hassan.tune13.ui.components.trackArtSize
import khaled.hassan.tune13.ui.components.contextClick
import khaled.hassan.tune13.ui.AppUi
import khaled.hassan.tune13.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import khaled.hassan.tune13.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import khaled.hassan.tune13.ui.components.ShelfRow
import khaled.hassan.tune13.ui.components.headerBreath
import khaled.hassan.tune13.ui.components.rememberShelfEntrance
import khaled.hassan.tune13.ui.components.shelfEntrance
import khaled.hassan.tune13.ui.components.scrollEdges
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import khaled.hassan.tune13.ui.haptics.HapticsSettings
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.random.Random
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Storage
import khaled.hassan.tune13.ui.icons.Tune13Icons
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import khaled.hassan.tune13.data.model.CARD_ART_PX
import khaled.hassan.tune13.data.model.HomeShelf
import khaled.hassan.tune13.data.model.ROW_ART_PX
import khaled.hassan.tune13.data.model.ShelfItem
import khaled.hassan.tune13.data.model.ShelfLayout
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.model.TopPick
import khaled.hassan.tune13.data.model.TopPickMood
import khaled.hassan.tune13.data.model.UiState
import khaled.hassan.tune13.data.model.HomeChip
import khaled.hassan.tune13.data.model.HomeLayout
import khaled.hassan.tune13.data.model.HomeSectionPref
import khaled.hassan.tune13.data.model.arrange
import java.util.Locale
import khaled.hassan.tune13.data.model.artworkAt
import khaled.hassan.tune13.ui.components.MessageState
import khaled.hassan.tune13.ui.components.FeedRetryRow
import khaled.hassan.tune13.ui.components.PAGE_GUTTER
import khaled.hassan.tune13.ui.components.RowMoreButton
import khaled.hassan.tune13.ui.components.PullToRefresh
import khaled.hassan.tune13.ui.components.SHELF_CARD_WIDTH
import khaled.hassan.tune13.ui.components.SHELF_MAX_CARDS
import khaled.hassan.tune13.data.ImageCacheWipe
import khaled.hassan.tune13.ui.components.prefetchCovers
import khaled.hassan.tune13.ui.components.shelfCoverRequests
import khaled.hassan.tune13.ui.components.shelvesToWarm
import khaled.hassan.tune13.ui.components.VideoThumbnails
import khaled.hassan.tune13.ui.components.SearchPlayingBars
import khaled.hassan.tune13.ui.components.SignInBanner
import khaled.hassan.tune13.ui.components.feedMoreSkeleton
import khaled.hassan.tune13.ui.components.feedSkeleton
import khaled.hassan.tune13.ui.components.recentlyPlayedSkeleton
import khaled.hassan.tune13.ui.components.thumbnailBorder
import khaled.hassan.tune13.ui.components.trackColumnWidth
import khaled.hassan.tune13.ui.components.CAP_BRIM_X
import khaled.hassan.tune13.ui.components.CAP_BRIM_Y
import khaled.hassan.tune13.ui.components.CAP_BRIM_WIDTH
import khaled.hassan.tune13.ui.components.CAP_UNITS_H
import khaled.hassan.tune13.ui.components.CAP_UNITS_W
import khaled.hassan.tune13.ui.components.SantaCap
import khaled.hassan.tune13.ui.components.Snowfall
import khaled.hassan.tune13.ui.rememberLiveBackground
import khaled.hassan.tune13.ui.rememberReduceMotion
import khaled.hassan.tune13.ui.player.MeshGradientBackground
import khaled.hassan.tune13.ui.player.MeshPalette

/** How far the Listen now heading and feed sit above the shared top inset. */
private val HOME_TITLE_LIFT = 28.dp

private const val RECENTS_TITLE = "Recents"
private const val RECENT_TRACKS_PER_COLUMN = 4

internal fun List<ShelfItem>.playingItemMatcher(song: Song?): (ShelfItem) -> Boolean {
    song ?: return { false }
    // The card that was played, when the shelf holds it, and only that one —
    // see [khaled.hassan.tune13.data.model.playingRowMatcher], which rows use.
    if (any { it.videoId == song.videoId }) return { it.videoId == song.videoId }
    val byName = firstOrNull { it.videoId != null && it.title == song.title && it.subtitle == song.artist }
        ?: return { false }
    return { it == byName }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    /** The tapped item and the recommendation shelf it came from. */
    onItemClick: (ShelfItem, String) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /** The page's heading, or null for none — the desktop's pages carry no heading. */
    title: String?,
    signedIn: Boolean = true,
    onSignIn: (() -> Unit)? = null,
    /**
     * Holding a card rather than tapping it. Every card on the feed answers,
     * whichever kind it is: the caller reads the item the same way it does for
     * a tap, so a track card opens the track menu and a card that points at a
     * collection opens the album / playlist one.
     */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    // Explore doesn't page — only Home has a continuation worth following.
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    /** The page that failed at the tail of the feed, or null when there is nothing to say. */
    loadMoreError: String? = null,
    /** Asks for that page again; drawn as the retry under [loadMoreError]. */
    onRetryLoadMore: (() -> Unit)? = null,
    recentlyPlayedLoading: Boolean = false,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /**
     * The "Top Picks for You" row above Recents. Null while it has not been
     * built yet, empty when there is nothing to pick from. The row is only
     * drawn by a caller that can act on it, i.e. passes [onTopPickClick].
     */
    topPicks: List<TopPick>? = null,
    topPicksLoading: Boolean = false,
    /** The signed-in account's name, for the personal station's "Name's Station". */
    listenerName: String? = null,
    onTopPickClick: ((TopPick, String) -> Unit)? = null,
    onTopPickLongPress: ((TopPick) -> Unit)? = null,
    /** A Find Your Mood tile, and its name. The shelf is only drawn when this is set. */
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    /** Find Your Mood's Show all: every mood and activity. */
    onMoodsShowAll: () -> Unit = {},
    /** Whether the Top Picks and mood artwork may animate — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
    /** The Replay year story's entry beside the mark, or null for none. See [replayRing]. */
    replayYear: ReplayRing? = null,
    /**
     * The recognition entry in the header, right after the mark and its ring.
     * Null leaves it out, which is what a screen with no microphone to offer
     * does by having none.
     */
    onOpenRecognition: (() -> Unit)? = null,
    /**
     * YouTube Music's chips across the top of Home (Energize, Workout,
     * Relax…). The row is only drawn when [onChipSelect] is set. While one is
     * [selectedChip], [state] is that chip's feed and the page's own shelves
     * (Top Picks, Find Your Mood, Recents) step aside, as on the official app.
     */
    chips: List<HomeChip> = emptyList(),
    selectedChip: HomeChip? = null,
    /** A chip, or null for "All": the whole feed. */
    onChipSelect: ((HomeChip?) -> Unit)? = null,
    /**
     * The listener's own order and visibility for the rows. An empty layout is
     * the default: the feed's order, every row shown. Not applied to a chip's
     * feed, which is YouTube's category page rather than the listener's Home.
     */
    homeLayout: HomeLayout = HomeLayout.Default,
    /**
     * "Your luck today": the card's way in, and the state it shows beside it.
     * A null [luckActions] is a caller with no card to offer, which draws
     * nothing.
     */
    luckActions: LuckCardActions? = null,
    /**
     * The holidays: the mark wears a Santa cap, and one flurry of snow falls
     * over the page when it opens. The caller decides, because the season and
     * the switch that can keep it on all year are settings, and the settings
     * live in the app rather than in this module.
     */
    santaCap: Boolean = false,
) {
    // The cap is a still drawing, so it is the season's to give. The snow is
    // motion, so it answers to the same two switches as everything else that
    // moves on this page: the live background, and reduce motion — which is
    // the app's own switch with the phone's setting underneath it.
    val liveBackground = rememberLiveBackground()
    val reduceMotion = rememberReduceMotion()
    val snow = santaCap && liveBackground && !reduceMotion
    // Each time the snow is allowed it starts a fresh flurry, and taking the
    // permission away stops the one in the air — see [Snowfall].
    var snowBurst by remember { mutableIntStateOf(0) }
    LaunchedEffect(snow) { if (snow) snowBurst++ }
    // YouTube's Listen again drawn as Speed dial, a grid at the head of Home
    // (see [SpeedDialShelf]); off leaves the shelf as the feed's other rows are.
    val speedDialOn by SpeedDialSetting.enabled.collectAsState()
    // The card's fallback pool: the Top Picks this page has already loaded,
    // handed over so a listener with no history of their own still has
    // something to draw from. Pushed rather than pulled — the card's controller
    // has no way to notice a list it was never told about.
    if (luckActions != null) SideEffect { luckActions.onFeed(topPicks.orEmpty()) }
    val chipFeed = selectedChip != null
    // Find Your Mood's order: shuffled anew on each launch and each pull to
    // refresh, held still while the page is scrolled or left and come back to.
    var moodSeed by rememberSaveable { mutableIntStateOf(Random.nextInt()) }
    LaunchedEffect(refreshing) { if (refreshing) moodSeed = Random.nextInt() }
    // Top Picks' pictures and motion wait for the feed — see LocalArtworkImages.
    val feedReady = state !is UiState.Loading
    CompositionLocalProvider(
        LocalArtworkMotion provides (artworkMotion && feedReady),
        LocalArtworkImages provides feedReady,
    ) {
    // The loops also hold still while the feed is being scrolled — see
    // LocalArtworkScrolling for why that is asked rather than provided.
    PausedWhileScrolling(listState) {

    // The snow passes behind the page rather than over it, which is the rule
    // the luck card's celebration keeps: nothing anybody has to read or press
    // is ever covered by it. It draws only, so a tap or a scroll goes where it
    // was going, and it costs a frame only while a flurry is running.
    Box(Modifier.fillMaxSize()) {
    Snowfall(burst = if (snow) snowBurst else 0)

    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            // The app's own edge shade, at both ends of the feed: the page's
            // colour fading in wherever there is more of it that way.
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(listState, colour = MaterialTheme.colorScheme.background),
            // The heading sits higher than the other tabs' first row: pull the
            // whole feed up by [HOME_TITLE_LIFT] with it.
            contentPadding = if (title != null) {
                PaddingValues(
                    top = (contentPadding.calculateTopPadding() - HOME_TITLE_LIFT).coerceAtLeast(0.dp),
                    bottom = contentPadding.calculateBottomPadding(),
                )
            } else {
                contentPadding
            },
        ) {
            if (title != null) {
                item {
                    HomeTitle(
                        title,
                        replayYear,
                        onOpenRecognition,
                        playing = isPlaying,
                        santaCap = santaCap,
                    )
                }
            }
            // Signed out, the way in leads the feed: it comes before the luck
            // card and the chips, so a window short enough to show only the
            // first row or two still shows it. A listener with no account has
            // nothing else on this page to act on, and the card is the whole of
            // what Home asks of them.
            if (!signedIn && onSignIn != null) {
                item {
                    // Read in this item, so a scroll starting or ending
                    // recomposes the banner alone.
                    SignInBanner(
                        onSignIn = onSignIn,
                        modifier = Modifier.padding(bottom = 8.dp),
                        motion = LocalArtworkMotion.current && !listState.isScrollInProgress,
                    )
                }
            }
            // "Your luck today" sits at the head of the page, above the chips
            // (and below the sign-in card while signed out): it is the one row
            // that answers with a single thing to play, so it keeps that place
            // rather than taking one in the listener's order (see [homeRows]).
            // A chip's feed is YouTube's own page, so it steps aside there as
            // the other built-in rows do.
            if (!chipFeed && luckActions != null) {
                item(key = "luck") {
                    LuckCard(
                        onOpen = luckActions.onOpen,
                        seed = luckActions.seed,
                        empty = luckActions.empty,
                        haze = luckActions.haze,
                    )
                }
            }
            if (onChipSelect != null && chips.isNotEmpty()) {
                item(key = "home-chips", contentType = "chips") {
                    HomeChipRow(chips, selectedChip, onChipSelect)
                }
            }
            // Speed dial leads Home once the feed lands (see
            // [withSpeedDialLeading]), so its grid holds that place meanwhile.
            if (state is UiState.Loading && speedDialOn && !chipFeed) {
                speedDialSkeleton()
            }
            // Top Picks can paint before the feed lands. Once it has, every
            // row — Top Picks, moods and shelves alike — is drawn in the
            // listener's own order by [homeRows].
            if (state !is UiState.Success && onTopPickClick != null && !chipFeed &&
                homeLayout.isVisible(HomeLayout.TOP_PICKS)
            ) {
                when {
                    !topPicks.isNullOrEmpty() -> item(key = "top-picks", contentType = "top-picks") {
                        TopPicksShelf(
                            picks = topPicks,
                            listenerName = listenerName,
                            onClick = onTopPickClick,
                            onLongPress = onTopPickLongPress,
                        )
                    }
                    topPicks == null && topPicksLoading -> topPicksSkeleton()
                }
            }
            when (state) {
                is UiState.Loading -> {
                    if (recentlyPlayedLoading && !chipFeed) {
                        recentlyPlayedSkeleton()
                    }
                    feedSkeleton()
                }
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    if (recentlyPlayedLoading && !chipFeed) {
                        recentlyPlayedSkeleton()
                    }
                    if (chipFeed && state.data.isEmpty()) {
                        item { MessageState(stringResource(Res.string.home_chip_empty)) }
                    }
                    // A chip's feed is YouTube's category page: the page's own
                    // rows step aside, and the listener's Home order is not
                    // imposed on shelves it was never arranged for.
                    homeRows(
                        shelves = state.data,
                        layout = if (chipFeed) HomeLayout.Default else homeLayout,
                        topPicks = topPicks,
                        topPicksLoading = topPicksLoading,
                        listenerName = listenerName,
                        onTopPickClick = onTopPickClick.takeUnless { chipFeed },
                        onTopPickLongPress = onTopPickLongPress,
                        onMoodClick = onMoodClick.takeUnless { chipFeed },
                        onMoodsShowAll = onMoodsShowAll,
                        moodSeed = moodSeed,
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        // A chip's feed is YouTube's page, not the listener's Home.
                        speedDialGrid = speedDialOn && !chipFeed,
                    )
                    if (loadingMore) feedMoreSkeleton()
                    val tailError = loadMoreError
                    val retry = onRetryLoadMore
                    if (tailError != null && retry != null) {
                        item(key = "home-more-error", contentType = "retry-row") { FeedRetryRow(tailError, retry) }
                    }
                }
            }
        }
    }
    }

    }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        // Re-checked on every layout change, rather than on the rising edge of
        // "the tail is in view". A page that appends only a shelf or two leaves
        // the list still near its end, so an edge-triggered effect would never
        // fire a second time: the feed dead-ended at the bottom with no
        // skeleton and no request in flight to explain it. Restarting on
        // [loadingMore] re-checks the moment a page settles, so the next one is
        // asked for while the tail is still on screen to show it loading.
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }

    // The head of the feed is what the first scroll goes through, and a card
    // that has to start its own fetch the moment it is composed is a frame the
    // scroll waits on. The covers are asked for as soon as the feed lands, off
    // the main thread, so the cards find them already in the cache.
    if (state is UiState.Success) {
        val context = LocalPlatformContext.current
        LaunchedEffect(state) {
            val covers = shelfCoverRequests(shelvesToWarm(state.data))
            withContext(Dispatchers.IO) {
                // On the first launch of a new version the image cache is being
                // emptied while this runs, and a cover warmed into it then is a
                // cover deleted again. See ImageCacheWipe: caches sized, wipe
                // finished, prefetch, feed composes.
                ImageCacheWipe.awaitFinished()
                prefetchCovers(context, SingletonImageLoader.get(context), covers)
            }
        }
    }
}

/**
 * Home's chips: separate pills, matching Library's filter chips, in a
 * faint fill that scroll sideways, the selected one solid. There is no "All":
 * tapping the selected chip again clears it, back to the whole feed.
 */
@Composable
private fun HomeChipRow(
    chips: List<HomeChip>,
    selected: HomeChip?,
    onSelect: (HomeChip?) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(CHIP_SPACING),
    ) {
        items(chips, contentType = { _ -> "chip" }) { chip ->
            HomeChipItem(
                title = chip.title,
                selected = chip == selected,
                onClick = {
                    if (HapticsSettings.enabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSelect(if (chip == selected) null else chip)
                },
            )
        }
    }
}

@Composable
private fun HomeChipItem(title: String, selected: Boolean, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val fill by animateColorAsState(if (selected) ink else ink.copy(alpha = CHIP_FILL_ALPHA), label = "chipFill")
    val label by animateColorAsState(if (selected) MaterialTheme.colorScheme.surface else ink, label = "chipLabel")
    Box(
        modifier = Modifier
            .height(CHIP_HEIGHT)
            .clip(CircleShape)
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = label,
            maxLines = 1,
        )
    }
}

/** Same pill as Library's Playlists / Albums / Artists chips. */
private val CHIP_HEIGHT = 34.dp
private val CHIP_SPACING = 8.dp
/** The unselected chip's fill: the page's ink, faint enough to sit on the backdrop. */
private const val CHIP_FILL_ALPHA = 0.1f

/**
 * Home's rows in the listener's order.
 *
 * [shelves] is the feed as it arrived; the layout is an arrangement of keys,
 * so this builds the feed's own order first (Top Picks, the lead shelf, Find
 * Your Mood, the rest) and lets [HomeLayout.arrange] reorder and hide it. A
 * row the layout has never seen stays at the end, in feed order, which is how
 * a shelf YouTube has just added, or a built-in added in a later version,
 * appears without the listener having to opt in.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.homeRows(
    shelves: List<HomeShelf>,
    layout: HomeLayout,
    topPicks: List<TopPick>?,
    topPicksLoading: Boolean,
    listenerName: String?,
    onTopPickClick: ((TopPick, String) -> Unit)?,
    onTopPickLongPress: ((TopPick) -> Unit)?,
    onMoodClick: ((TopPickMood, String) -> Unit)?,
    onMoodsShowAll: () -> Unit,
    moodSeed: Int,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    speedDialGrid: Boolean,
) {
    val speedDialKey = if (speedDialGrid) {
        shelves.firstOrNull { isSpeedDialSource(it.title) && it.items.isNotEmpty() }
            ?.let { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    } else {
        null
    }
    val natural = buildList {
        if (onTopPickClick != null) {
            add(HomeSectionPref(HomeLayout.TOP_PICKS, "Top Picks"))
        }
        shelves.forEachIndexed { index, shelf ->
            add(HomeSectionPref(HomeLayout.keyForShelf(shelf.title, RECENTS_TITLE), shelf.title))
            // Find Your Mood follows the lead shelf, as on Apple Music's Home.
            if (index == 0 && onMoodClick != null) {
                add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
            }
        }
        if (shelves.isEmpty() && onMoodClick != null) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
        }
    }.distinctBy { it.key }
    // The feed already avoids repeat titles, but a duplicate key must never
    // reach the lazy list: two items with one key would crash on scroll.
    val shelfByKey = shelves.distinctBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
        .associateBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    layout.arrange(natural).withSpeedDialLeading(speedDialKey, layout).forEach { section ->
        when (section.key) {
            HomeLayout.TOP_PICKS -> when {
                !topPicks.isNullOrEmpty() -> item(key = "top-picks", contentType = "top-picks") {
                    TopPicksShelf(
                        picks = topPicks,
                        listenerName = listenerName,
                        onClick = onTopPickClick!!,
                        onLongPress = onTopPickLongPress,
                    )
                }
                topPicks == null && topPicksLoading -> topPicksSkeleton()
            }
            HomeLayout.FIND_YOUR_MOOD -> item(key = "find-your-mood", contentType = "find-your-mood") {
                FindYourMoodShelf(onMoodClick!!, onMoodsShowAll, moodSeed)
            }
            else -> shelfByKey[section.key]?.let { shelf ->
                item(key = section.key, contentType = "shelf") {
                    val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
                    if (section.key == speedDialKey) {
                        val title = stringResource(Res.string.speed_dial)
                        SpeedDialShelf(
                            shelf = shelf,
                            title = title,
                            onItemClick = { item -> onItemClick(item, title) },
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    // Listen again and Quick picks are lists on the web player,
                    // as Recents is here: one pager for all three.
                    } else if (shelf.layout == ShelfLayout.LIST ||
                        shelf.title.equals(RECENTS_TITLE, ignoreCase = true)
                    ) {
                        RecentShelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    } else {
                        Shelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            largeHeader = true,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Speed dial at the head of Home, unless the listener has placed its shelf.
 *
 * Switched on, it is the row meant to be at hand, so it leads. A listener who
 * has moved that shelf in the Home editor has said where they want it, and
 * that place stands.
 */
private fun List<HomeSectionPref>.withSpeedDialLeading(key: String?, layout: HomeLayout): List<HomeSectionPref> {
    if (key == null || layout.sections.any { it.key == key }) return this
    val at = indexOfFirst { it.key == key }
    if (at <= 0) return this
    return toMutableList().also { it.add(0, it.removeAt(at)) }
}

/** The same four-rows-per-page treatment used by an artist's Top songs. */
@Composable
private fun RecentShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        RecentSectionHeader(title = localizeShelfTitle(shelf.title), subtitle = localizeShelfSubtitle(shelf.subtitle))
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.items.chunked(RECENT_TRACKS_PER_COLUMN), contentType = { _ -> "track-column" }) { column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEach { item ->
                            RecentTrackRow(
                                item = item,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                isCurrent = isCurrentItem(item),
                                isPlaying = isCurrentItem(item) && isPlaying,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSectionHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = largeSectionTitleStyle(),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (SHOW_HOME_SECTION_SUBTITLES && subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentTrackRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
) {
    CompactTrackRow(
        title = item.title,
        subtitle = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        onClick = onClick,
        onLongPress = onLongPress,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isVideo = item.isVideo,
    )
}

/**
 * One row of Recents' four-to-a-column pager. Public so the desktop artist page
 * can list its top songs the same way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactTrackRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    /** A music video: its thumbnail at 16:9 rather than squared off. */
    isVideo: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.trackArtSize(48.dp, isVideo)) {
            AsyncImage(
                model = thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(7.dp))
                    .thumbnailBorder(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onLongPress != null) {
            RowMoreButton(onClick = onLongPress)
        }
    }
}

/**
 * Listen now's large heading, with the wordmark stacked above it.
 *
 * Only the home tab carries it — the top bar no longer shows the logo, so this
 * is where the app's mark lives. Its height is taken from the heading's own
 * font size rather than a fixed dp, so the two keep their proportion under the
 * system font scale.
 */
@Composable
private fun HomeTitle(
    title: String,
    replayYear: ReplayRing? = null,
    onOpenRecognition: (() -> Unit)? = null,
    playing: Boolean = false,
    /** Over the holidays the mark wears a Santa cap, which rises above it. */
    santaCap: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.displayLarge
    val logoHeight = with(LocalDensity.current) { (style.fontSize * LOGO_TO_FONT).toDp() }
    // The cap's brim rests along the wordmark's whole top stroke and the rest
    // of it rises above the mark, so the heading makes room for it.
    val capWidth = logoHeight * LOGO_ASPECT * (CAP_BRIM_TO_LOGO / CAP_BRIM_WIDTH)
    val capHeight = capWidth * (CAP_UNITS_H / CAP_UNITS_W)
    val capX = logoHeight * LOGO_ASPECT * CAP_ANCHOR_X - capWidth * CAP_BRIM_X
    val capY = logoHeight * CAP_ANCHOR_Y - capHeight * CAP_BRIM_Y
    val topPadding = if (santaCap) maxOf(8.dp, -capY + 4.dp) else 8.dp
    Column(modifier = modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = topPadding, bottom = 8.dp)) {
        // The mark itself, exactly as it has always been: the same asset, the
        // same height, the same place in the row. When there is a year to tell
        // the ring is drawn around it and the mark becomes the entry; the mark
        // is not redrawn, resized or moved.
        Row(
            modifier = Modifier.padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ring = if (replayYear != null) Modifier.replayRing(replayYear, logoHeight) else Modifier
            // The mark's own box, sized by the mark alone: the cap is taller
            // than the mark and overflows it without moving anything in the row.
            Box(
                modifier = Modifier
                    .height(logoHeight)
                    .aspectRatio(LOGO_ASPECT),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .fillMaxSize()
                        .headerBreath(playing)
                        .then(ring),
                )
                if (santaCap) {
                    SantaCap(
                        Modifier
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .offset(capX, capY)
                            .size(capWidth, capHeight)
                            .graphicsLayer {
                                rotationZ = CAP_TILT
                                transformOrigin = TransformOrigin(CAP_BRIM_X, CAP_BRIM_Y)
                            },
                    )
                }
            }
            // The ear beside the mark: the story is a year of listening, and
            // this is the one-off question — what is playing right now. It
            // comes before the hint's words so it never moves when they are
            // gone, and it keeps clear of the ring's own overhang.
            if (onOpenRecognition != null) {
                Spacer(Modifier.width(RECOGNITION_GAP))
                RecognitionButton(onClick = onOpenRecognition)
            }
            replayYear?.hint?.let { text ->
                Spacer(Modifier.width(9.dp))
                ReplayRingHint(text)
            }
        }
        // "Listen now" is hidden for now; the wordmark above stays.
        // Text(
        //     text = title,
        //     style = style,
        //     color = MaterialTheme.colorScheme.onBackground,
        // )
    }
}

/**
 * The recognition entry in Home's header: a filled circle holding the
 * listening mark, sized to the row rather than to a tap target of its own.
 *
 * A circle rather than a bare glyph because it is the one thing in this row
 * that is not the app's mark, and the fill is what says "this one is a
 * button". Its colour is the same quiet surface the field's icons sit on, so
 * it does not compete with the ring, which is the only coloured thing here.
 */
@Composable
private fun RecognitionButton(onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(RECOGNITION_BUTTON_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button) {
                if (HapticsSettings.enabled) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Tune13Icons.Recognize,
            contentDescription = stringResource(Res.string.mic_search),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(RECOGNITION_GLYPH_SIZE),
        )
    }
}

/**
 * How far the button stands off the mark's box. The ring is drawn outside that
 * box, so this is measured from where the ring's own edge lands: the two never
 * touch, and the button keeps a thumb's width of its own.
 */
private val RECOGNITION_GAP = 10.dp

/** As tall as the wordmark it sits beside, and never under a fingertip. */
private val RECOGNITION_BUTTON_SIZE = 40.dp
private val RECOGNITION_GLYPH_SIZE = 22.dp

/** The wordmark's height against the heading's font size. */
private const val LOGO_TO_FONT = 0.9f

/** ic_logo's viewport, 730 x 484. */
private const val LOGO_ASPECT = 730f / 484f

/** The Santa cap's brim against the mark's width: about as long as its top stroke. */
private const val CAP_BRIM_TO_LOGO = 0.48f
/**
 * Where the brim's middle sits, as fractions of the mark: tipped as it is, its
 * low left corner overhangs the top stroke's left end, clear of the stroke
 * below, and its raised right end comes down onto the top stroke rather than
 * leaving a hollow under it.
 *
 * Measured against this app's own mark rather than the wordmark the cap was
 * drawn for: ic_logo's emblem fills the middle half of its 730 x 484 box, so
 * the brim is sized to the emblem (0.48 of the box) and not to the box.
 */
private const val CAP_ANCHOR_X = 0.50f
private const val CAP_ANCHOR_Y = 0.12f
/** Worn at a jaunty angle, tipped to the left. */
private const val CAP_TILT = -18f

/** Home's section headings, big and bold as on Apple Music's Home. */
@Composable
private fun largeSectionTitleStyle(): TextStyle =
    MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp)

/**
 * Whether Home's section headings show the feed's subtitle line under them.
 * Off for now; flip it back to bring the subtitles back.
 */
private const val SHOW_HOME_SECTION_SUBTITLES = false

/**
 * Shared by the home feed, Explore and Library so headings line up across tabs.
 *
 * [onShowAll] is only ever set on Library, whose rows stop at five cards
 * rather than running the shelf's whole length — see [LibraryGridShelf].
 * Home and Explore never pass it, so their heading is unchanged.
 *
 * [large] is Home's bigger heading. There, [onShowAll] is a chevron right
 * after the title rather than a "Show all" link, and the whole title opens it,
 * as on Apple Music.
 */
/**
 * The heading's chevron: its stroke about the title's cap height. The glyph
 * sits ~11dp into its box, so it is pulled back to leave ~9dp of air after the
 * title, a touch more than Apple Music's.
 */
private val HEADER_CHEVRON_SIZE = 28.dp
private val HEADER_CHEVRON_PULL = (-2).dp

@Composable
internal fun SectionHeader(
    title: String,
    subtitle: String = "",
    onShowAll: (() -> Unit)? = null,
    large: Boolean = false,
) {
    val displayTitle = localizeShelfTitle(title)
    val displaySubtitle = localizeShelfSubtitle(subtitle)
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val chevron = large && onShowAll != null
            Row(
                modifier = if (chevron) Modifier.clickable(onClick = onShowAll!!) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = if (large) largeSectionTitleStyle() else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (chevron) {
                    Icon(
                        imageVector = Tune13Icons.ChevronRight,
                        contentDescription = stringResource(Res.string.show_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .offset(x = HEADER_CHEVRON_PULL)
                            .size(HEADER_CHEVRON_SIZE),
                    )
                }
            }
            if (displaySubtitle.isNotBlank() && (SHOW_HOME_SECTION_SUBTITLES || !large)) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onShowAll != null && !large) {
            Text(
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}
@Composable
internal fun localizeShelfTitle(title: String): String {
    val trimmed = title.trim()
    return when {
        trimmed.equals("Recents", ignoreCase = true) ||
            trimmed.equals("Recently played", ignoreCase = true) ||
            trimmed.equals("Gần đây", ignoreCase = true) ||
            trimmed.equals("最近", ignoreCase = true) ->
            stringResource(Res.string.shelf_recents)
        trimmed.equals("Playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát", ignoreCase = true) ||
            trimmed.equals("再生リスト", ignoreCase = true) ->
            stringResource(Res.string.playlists)
        trimmed.equals("Albums", ignoreCase = true) ||
            trimmed.equals("Album", ignoreCase = true) ||
            trimmed.equals("アルバム", ignoreCase = true) ->
            stringResource(Res.string.albums)
        trimmed.equals("Artists", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ", ignoreCase = true) ||
            trimmed.equals("アーティスト", ignoreCase = true) ->
            stringResource(Res.string.artists)
        trimmed.equals("Subscriptions", ignoreCase = true) ||
            trimmed.equals("Đã đăng ký", ignoreCase = true) ||
            trimmed.equals("登録チャンネル", ignoreCase = true) ->
            stringResource(Res.string.subscriptions)
        trimmed.equals("Trending community playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát cộng đồng thịnh hành", ignoreCase = true) ||
            trimmed.equals("Danh sách phát thịnh hành trong cộng đồng người dùng", ignoreCase = true) ||
            trimmed.equals("急上昇のコミュニティ再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending_community_playlists)
        trimmed.equals("Featured playlists for you", ignoreCase = true) ||
            trimmed.equals("Danh sách phát đề xuất cho bạn", ignoreCase = true) ||
            trimmed.equals("Danh sách phát nổi bật dành cho bạn", ignoreCase = true) ||
            trimmed.equals("おすすめの再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_featured_playlists_for_you)
        trimmed.equals("Quick picks", ignoreCase = true) ||
            trimmed.equals("Lựa chọn nhanh", ignoreCase = true) ||
            trimmed.equals("Chọn nhanh đài phát", ignoreCase = true) ||
            trimmed.equals("クイック ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_quick_picks)
        trimmed.equals("Listen again", ignoreCase = true) ||
            trimmed.equals("Nghe lại", ignoreCase = true) ||
            trimmed.equals("もう一度聴く", ignoreCase = true) ->
            stringResource(Res.string.shelf_listen_again)
        trimmed.equals("Mixed for you", ignoreCase = true) ||
            trimmed.equals("Dành riêng cho bạn", ignoreCase = true) ||
            trimmed.equals("ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_mixed_for_you)
        trimmed.startsWith("Similar to", ignoreCase = true) -> {
            val rest = trimmed.substring(10).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.startsWith("Tương tự như", ignoreCase = true) -> {
            val rest = trimmed.substring(12).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.equals("Forgotten favorites", ignoreCase = true) ||
            trimmed.equals("Giai điệu quen thuộc", ignoreCase = true) ||
            trimmed.equals("よく聴いたお気に入りの曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_forgotten_favorites)
        trimmed.equals("Recommended music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc đề xuất", ignoreCase = true) ||
            trimmed.equals("おすすめのミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_recommended_music_videos)
        trimmed.equals("From your library", ignoreCase = true) ||
            trimmed.equals("Từ thư viện của bạn", ignoreCase = true) ||
            trimmed.equals("ライブラリから", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_your_library)
        trimmed.equals("Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
            trimmed.equals("チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_charts)
        trimmed.equals("New releases", ignoreCase = true) ||
            trimmed.equals("Bản phát hành mới", ignoreCase = true) ||
            trimmed.equals("最新リリース", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_releases)
        trimmed.equals("Top music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc hàng đầu", ignoreCase = true) ||
            trimmed.equals("人気のミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_music_videos)
        trimmed.equals("For you", ignoreCase = true) ||
            trimmed.equals("Dành cho bạn", ignoreCase = true) ||
            trimmed.equals("あなたへのおすすめ", ignoreCase = true) ->
            stringResource(Res.string.shelf_for_you)
        trimmed.equals("Hits today", ignoreCase = true) ||
            trimmed.equals("Today's Hits", ignoreCase = true) ||
            trimmed.equals("Bản hit hôm nay", ignoreCase = true) ||
            trimmed.equals("今日のヒット曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_hits_today)
        trimmed.equals("Artists on the rise", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ đang lên", ignoreCase = true) ->
            stringResource(Res.string.shelf_artists_on_the_rise)
        trimmed.equals("Concerts", ignoreCase = true) ||
            trimmed.equals("Buổi hòa nhạc", ignoreCase = true) ||
            trimmed.equals("コンサート", ignoreCase = true) ->
            stringResource(Res.string.shelf_concerts)
        trimmed.startsWith("Shorts", ignoreCase = true) ||
            trimmed.equals("Shorts nổi bật", ignoreCase = true) ||
            trimmed.equals("ショート", ignoreCase = true) ->
            stringResource(Res.string.shelf_shorts)
        trimmed.equals("Trending", ignoreCase = true) ||
            trimmed.equals("Thịnh hành", ignoreCase = true) ||
            trimmed.equals("急上昇", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending)
        else -> title
    }
}
@Composable
internal fun localizeShelfSubtitle(subtitle: String): String {
    val trimmed = subtitle.trim()
    return when {
        trimmed.equals("TOP TUNES RIGHT NOW", ignoreCase = true) ||
            trimmed.equals("Top tunes right now", ignoreCase = true) ||
            trimmed.equals("Giai điệu hàng đầu hiện nay", ignoreCase = true) ||
            trimmed.equals("注目の曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_tunes_right_now)
        trimmed.equals("From the community", ignoreCase = true) ||
            trimmed.equals("Từ cộng đồng", ignoreCase = true) ||
            trimmed.equals("コミュニティより", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_the_community)
        trimmed.equals("YouTube Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng YouTube", ignoreCase = true) ||
            trimmed.equals("YouTube チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_youtube_charts)
        else -> subtitle
    }
}

@Composable
internal fun localizeCardSubtitle(subtitle: String): String {
    if (subtitle.isBlank()) return subtitle
    val delimiter = " • "
    val parts = subtitle.split(delimiter)
    val songLabel = stringResource(Res.string.shelf_song_item)
    val singleLabel = stringResource(Res.string.shelf_single)
    val chartLabel = stringResource(Res.string.shelf_chart)
    val playlistLabel = stringResource(Res.string.playlist)
    val localizedParts = parts.map { part ->
        val trimmed = part.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        when {
            trimmed.equals("Song", ignoreCase = true) || trimmed.equals("Titre", ignoreCase = true) ||
                trimmed.equals("Bài hát", ignoreCase = true) || trimmed.equals("曲", ignoreCase = true) -> songLabel
            trimmed.equals("Single", ignoreCase = true) || trimmed.equals("Đĩa đơn", ignoreCase = true) ||
                trimmed.equals("シングル", ignoreCase = true) -> singleLabel
            trimmed.equals("Chart", ignoreCase = true) || trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
                trimmed.equals("チャート", ignoreCase = true) -> chartLabel
            trimmed.equals("Playlist", ignoreCase = true) || trimmed.equals("Danh sách phát", ignoreCase = true) ||
                trimmed.equals("再生リスト", ignoreCase = true) -> playlistLabel
            lower.endsWith(" views") || lower.endsWith(" view") || lower.endsWith(" lượt xem") ||
                lower.endsWith(" 回視聴") || lower.endsWith("回視聴") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_views_format, count) else part
            }
            lower.endsWith(" plays") || lower.endsWith(" play") || lower.endsWith(" lượt phát") ||
                lower.endsWith(" 回再生") || lower.endsWith("回再生") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_plays_format, count) else part
            }
            lower.endsWith(" songs") || lower.endsWith(" song") || lower.endsWith(" bài hát") ||
                lower.endsWith(" 曲") || lower.endsWith("曲") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_songs_format, count) else part
            }
            else -> part
        }
    }
    return localizedParts.joinToString(delimiter)
}

/**
 * [leadingCard] rides at the head of the row, ahead of the content — the
 * Library tab's "New playlist" tile, which belongs among the playlists rather
 * than in a bar somewhere above them. [onItemLongPress] opens the album /
 * playlist menu, and is null only where a card points at something with no
 * track list behind it to act on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Shelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    leadingCard: (@Composable () -> Unit)? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /** Home's bigger heading; Explore and Mixes keep the smaller one. */
    largeHeader: Boolean = false,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(shelf.title, shelf.subtitle, large = largeHeader)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        // Once per shelf per session: the cards rise in the first time the row is
        // reached, and never again. Off with "reduce animation", and it moves
        // nothing in layout - see [shelfEntrance].
        val entrance = rememberShelfEntrance(shelf.title)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            leadingCard?.let { card -> item(key = "leading", contentType = "leading-card") { card() } }
            // A row of cards stops at the app's ceiling of thirteen. What the feed put past
            // that comes round again as the feed refreshes, and every card's own page is
            // still one tap away.
            itemsIndexed(
                shelf.items.take(SHELF_MAX_CARDS),
                contentType = { _, _ -> if (shelf.layout == ShelfLayout.VIDEO) "video-card" else "shelf-card" },
            ) { index, item ->
                if (shelf.layout == ShelfLayout.VIDEO) {
                    VideoShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        modifier = Modifier
                            .width(VIDEO_CARD_WIDTH)
                            .shelfEntrance(entrance, index),
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                } else {
                    ShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        modifier = Modifier
                            .width(SHELF_CARD_WIDTH)
                            .shelfEntrance(entrance, index),
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                }
            }
        }
    }
}

/**
 * A music video, as the web player lays one out: the thumbnail at its own
 * 16:9 rather than cropped into a square, the title and credit under it. About
 * as tall as the square cards, so a video shelf sits in the feed's rhythm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(VIDEO_CARD_WIDTH),
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(VIDEO_ASPECT)
                .clip(RoundedCornerShape(12.dp))
                .thumbnailBorder(RoundedCornerShape(12.dp))
                .background(placeholderColor),
        ) {
            AsyncImage(
                // Video stills are not resizable googleusercontent art; the
                // largest the row listed is already about card size.
                model = item.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = localizeCardSubtitle(item.subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A music video's frame, or a square one when the listener asked for that — see [VideoThumbnails]. */
val VIDEO_ASPECT: Float get() = if (VideoThumbnails.square) 1f else 16f / 9f

/** Wide enough that a 16:9 card stands about as tall as a square [SHELF_CARD_WIDTH] one. */
val VIDEO_CARD_WIDTH: Dp get() = if (VideoThumbnails.square) SHELF_CARD_WIDTH else 248.dp

/**
 * A card that isn't a thing yet — the dashed "New playlist" tile at the head
 * of the Library's playlist row, sized to sit in line with the covers beside
 * it rather than as a button bolted above them.
 */
@Composable
internal fun NewShelfCard(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** A full-colour mark drawn in place of [icon], for a card that stands for a brand. */
    logo: DrawableResource? = null,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                // The mark is a disc with the bars cut out, so tinting it
                // leaves the bars clear: white on dark, black on light.
                Icon(
                    painter = painterResource(logo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A device-folder card: mesh gradient in the folder's colours with its glyph
 * on top. One composable for local music, WebDAV and SMB rather than three
 * copies of the same box.
 */
@Composable
private fun ServiceCard(colors: List<Color>, trackKey: String, icon: ImageVector) {
    val palette = remember { MeshPalette(colors) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        MeshGradientBackground(
            palette = palette,
            trackKey = trackKey,
            continuous = true,
            blurRadius = 24.dp,
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(40.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** Set on a Library playlist card that's in [AppSettings.pinnedPlaylists][khaled.hassan.tune13.data.settings.AppSettings.pinnedPlaylists]. */
    isPinned: Boolean = false,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        when (item.browseId) {
            "local:downloads" -> {
                val palette = remember { MeshPalette(listOf(Color(0xFF1E3C72), Color(0xFF2A5298))) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    MeshGradientBackground(
                        palette = palette,
                        trackKey = "local:downloads",
                        continuous = true,
                        blurRadius = 24.dp,
                    )
                    Icon(
                        imageVector = Tune13Icons.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            "local:all" -> ServiceCard(
                colors = listOf(Color(0xFF134E5E), Color(0xFF71B280)),
                trackKey = "local:all",
                icon = Icons.Rounded.LibraryMusic,
            )
            "local:cache" -> ServiceCard(
                colors = listOf(Color(0xFF42275A), Color(0xFF734B6D)),
                trackKey = "local:cache",
                icon = Icons.Rounded.Cached,
            )
            "local:webdav" -> ServiceCard(
                colors = listOf(Color(0xFF3A1C71), Color(0xFFD76D77)),
                trackKey = "local:webdav",
                icon = Icons.Rounded.Folder,
            )
            "local:smb" -> ServiceCard(
                colors = listOf(Color(0xFF0F2027), Color(0xFF2C5364)),
                trackKey = "local:smb",
                icon = Icons.Rounded.Storage,
            )
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .thumbnailBorder(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    AsyncImage(
                        model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPinned) {
                Icon(
                    imageVector = Tune13Icons.Pin,
                    contentDescription = stringResource(Res.string.pinned),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        val displaySubtitle = localizeCardSubtitle(item.subtitle)
        Text(
            text = displaySubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
