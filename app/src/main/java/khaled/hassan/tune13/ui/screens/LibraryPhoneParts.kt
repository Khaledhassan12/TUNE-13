package khaled.hassan.tune13.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.R
import khaled.hassan.tune13.sharedui.resources.Res
import khaled.hassan.tune13.sharedui.resources.spotify_logo
import khaled.hassan.tune13.data.feeds.Feed
import khaled.hassan.tune13.data.feeds.FeedStore
import khaled.hassan.tune13.ui.components.books.BooksArtwork
import khaled.hassan.tune13.ui.icons.Tune13Icons
import khaled.hassan.tune13.data.model.ShelfItem
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.download.Downloads
import khaled.hassan.tune13.download.SavedCollection
import khaled.hassan.tune13.ui.components.PAGE_GUTTER
import khaled.hassan.tune13.ui.components.ReplayCardRowSkeleton
import khaled.hassan.tune13.ui.replay.ReplayCardRow
import khaled.hassan.tune13.ui.replay.ReplayHeroCard
import khaled.hassan.tune13.ui.replay.ReplayStoryPage

// The phone's halves of the shared Library page: its list of folders, what
// sits on its "On device" shelf, and the way in to Replay at its head.

/** The Library card that opens the audiobooks page; not a browse page of its own. */
const val AUDIOBOOKS_BROWSE_ID = "local:audiobooks"

/**
 * The prefix a Library row for a subscribed feed carries: the audiobooks page opens on that feed,
 * the same way it opens on a book when a card in the search results is tapped.
 */
const val FEED_BROWSE_PREFIX = "feed:"

/**
 * The phone's folders, drawn as a list under the Replay cards: Downloads and
 * Local Music, the song cache when Settings has it shown, and the two remote
 * libraries it can reach.
 */
@Composable
fun libraryLinks(): List<LibraryLink> {
    val webdavConfigured by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val smbShare by AppSettings.smbShare.collectAsStateWithLifecycle()
    val showCacheFolder by AppSettings.showCacheFolder.collectAsStateWithLifecycle()
    val spotifyConnected by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    fun link(title: String, subtitle: String, browseId: String, icon: ImageVector = deviceFolderIcon(browseId) ?: Icons.Rounded.Cloud) = LibraryLink(
        item = ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = null,
            videoId = null,
            browseId = browseId,
        ),
        icon = icon,
    )
    val fixed = listOfNotNull(
        link(
            stringResource(R.string.downloads),
            stringResource(R.string.downloaded_songs),
            "local:downloads",
        ),
        link(
            stringResource(R.string.local_music),
            stringResource(R.string.audio_files_on_device),
            "local:all",
        ),
        // Always here, whether or not the Books tab is switched on: the card is the
        // second door to the audiobooks page, so the feature is never invisible.
        link(
            stringResource(R.string.audiobooks_title),
            // The row draws the name alone; the subtitle is what the entry carries
            // for anything that reads the shelf item, and it is the same line the
            // card at the head of the audiobooks page uses.
            stringResource(R.string.audiobooks_card_free),
            AUDIOBOOKS_BROWSE_ID,
            khaled.hassan.tune13.ui.icons.Tune13Icons.TabBooks,
        ),
        // Opt-in from Settings → Storage: what the song cache is holding from
        // YouTube and JioSaavn. See [khaled.hassan.tune13.playback.AudioCache.cachedSongs].
        link(
            stringResource(R.string.cached_songs),
            stringResource(R.string.cached_songs_subtitle),
            CACHE_FOLDER_BROWSE_ID,
        ).takeIf { showCacheFolder },
        // Only once set up in Sources; unconfigured, they'd just be dead ends.
        link(
            stringResource(R.string.webdav),
            stringResource(R.string.webdav_subtitle),
            khaled.hassan.tune13.data.webdav.WebDavConfig.BROWSE_ID,
        ).takeIf { webdavConfigured.isNotBlank() },
        link(
            stringResource(R.string.smb),
            stringResource(R.string.smb_subtitle),
            khaled.hassan.tune13.data.smb.SmbConfig.BROWSE_ID,
        ).takeIf { smbHost.isNotBlank() && smbShare.isNotBlank() },
        // Only while signed in to Spotify in Settings → Accounts; it opens that
        // account's playlists rather than a browse page.
        link(
            stringResource(R.string.spotify),
            stringResource(R.string.spotify_library_subtitle),
            SPOTIFY_BROWSE_ID,
        ).takeIf { spotifyConnected.isNotBlank() }?.copy(logo = Res.drawable.spotify_logo),
    )
    return fixed
}

/**
 * The podcasts the listener added themselves, as their own section of the Library.
 *
 * A header that opens and shuts it - its name, how many feeds it holds, and a caret that turns -
 * and under it one row per feed, or, while it is shut, the one row that still opens the books hub
 * so nothing is lost by closing it. Rows are the fixed rows' own height, gutter and dividers; what
 * is different is the artwork, which is the feed's own cover rather than a glyph, and the count at
 * the end, which is what is still unheard of it.
 *
 * Open or shut is the listener's choice and outlives the app: it is kept in the feeds' own
 * preferences. Nothing appears at all until there is a feed to show.
 */
@Composable
fun libraryPodcasts(onOpen: (ShelfItem) -> Unit) {
    val feeds by FeedStore.feeds().collectAsStateWithLifecycle()
    if (feeds.isEmpty()) return
    val expanded by FeedStore.libraryExpanded().collectAsStateWithLifecycle()
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    // The caret turns rather than being swapped for a second glyph, so the tap reads as the
    // section opening under it.
    val caret by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.8f, stiffness = 520f),
        label = "podcasts-caret",
    )
    Column(Modifier.padding(top = 4.dp, bottom = 22.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clickable(role = Role.Button) { FeedStore.setLibraryExpanded(!expanded) }
                .padding(horizontal = PAGE_GUTTER),
        ) {
            Text(
                text = stringResource(R.string.feeds_yours),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = pluralStringResource(R.plurals.feeds_count, feeds.size, feeds.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Tune13Icons.ChevronRight,
                contentDescription = stringResource(
                    if (expanded) R.string.feeds_section_collapse else R.string.feeds_section_expand,
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = caret },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (reduceMotion) EnterTransition.None else expandVertically() + fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else shrinkVertically() + fadeOut(),
        ) {
            Column {
                feeds.forEachIndexed { index, feed ->
                    PodcastRow(feed, onOpen)
                    if (index < feeds.lastIndex) PodcastDivider()
                }
            }
        }
        if (!expanded) {
            // Shut, the section is still a way in: the row that opens the books hub.
            // Read here, not inside the click: a string resource is a composable call.
            val hubTitle = stringResource(R.string.audiobooks_title)
            val hubSubtitle = stringResource(R.string.feeds_yours)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clickable(role = Role.Button) {
                        onOpen(
                            ShelfItem(
                                title = hubTitle,
                                subtitle = hubSubtitle,
                                thumbnailUrl = null,
                                videoId = null,
                                browseId = AUDIOBOOKS_BROWSE_ID,
                            ),
                        )
                    }
                    .padding(horizontal = PAGE_GUTTER),
            ) {
                Icon(
                    imageVector = Tune13Icons.TabBooks,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.audiobooks_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Tune13Icons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** One subscribed podcast: its own cover, round, its name, and what is still unheard of it. */
@Composable
private fun PodcastRow(feed: Feed, onOpen: (ShelfItem) -> Unit) {
    val unheard = FeedStore.unheard(feed)
    // Read here, not inside the click: a plural resource is a composable call.
    val episodes = pluralStringResource(R.plurals.feeds_episode_count, feed.episodes.size, feed.episodes.size)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(role = Role.Button) {
                onOpen(
                    ShelfItem(
                        title = feed.title,
                        subtitle = episodes,
                        thumbnailUrl = feed.coverUrl,
                        videoId = null,
                        browseId = FEED_BROWSE_PREFIX + feed.id,
                    ),
                )
            }
            .padding(horizontal = PAGE_GUTTER),
    ) {
        BooksArtwork(
            url = feed.coverUrl,
            contentDescription = null,
            shape = CircleShape,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = feed.title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (unheard > 0) {
            Text(
                text = unheard.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

/** The hairline between two podcasts, at the same inset as the fixed rows' own. */
@Composable
private fun PodcastDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = PAGE_GUTTER + 24.dp + 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline,
    )
}

/**
 * The phone's "On device" shelf: the playlists and albums downloaded whole —
 * the same promise the folders above it make, here, now, without a network.
 * Nothing is truncated: the shelf is a row that scrolls, so "all of them"
 * costs nothing.
 */
@Composable
fun libraryDeviceItems(downloadedReleases: List<SavedCollection>): List<ShelfItem> {
    val downloadedPlaylist = stringResource(R.string.downloaded_playlist)
    return downloadedReleases.map { release ->
        ShelfItem(
            title = release.title,
            // The credit the release was downloaded with, because this is also
            // what the page it opens bills itself by — see `headerLines`, which
            // reads the kind and the owner back out of it. Saying "Downloaded
            // playlist" here instead would make that header read "Downloaded
            // playlist" over "PLAYLIST • 12 SONGS", and the shelf this card is on
            // already says where it lives.
            subtitle = release.subtitle.ifBlank { if (release.playlist) downloadedPlaylist else "" },
            thumbnailUrl = release.thumbnailUrl,
            videoId = null,
            browseId = Downloads.pageIdFor(release.id),
        )
    }
}

/**
 * The glyph a device folder is drawn with — its row on the Library page, and
 * the placeholder cover its own page opens on. Null for anything that isn't
 * one of the folders.
 */
fun deviceFolderIcon(browseId: String): ImageVector? = when (browseId) {
    "local:downloads" -> Icons.Rounded.Download
    AUDIOBOOKS_BROWSE_ID -> Icons.Rounded.PlayArrow
    "local:all" -> Icons.Rounded.Folder
    CACHE_FOLDER_BROWSE_ID -> Icons.Rounded.Storage
    khaled.hassan.tune13.data.webdav.WebDavConfig.BROWSE_ID -> Icons.Rounded.Cloud
    khaled.hassan.tune13.data.smb.SmbConfig.BROWSE_ID -> Icons.Rounded.Lan
    else -> null
}

/** The Library row that opens the connected Spotify account; handled by the app, not a browse page. */
const val SPOTIFY_BROWSE_ID = "app:spotify"

/** The Cached songs folder's page id — one of the `local:` device folders. */
const val CACHE_FOLDER_BROWSE_ID = "local:cache"

/**
 * The phone's way in to Replay: its row of headline cards, placeholders for
 * them while the history is read, and nothing at all while there is not yet
 * enough listening to deal them — Settings still opens Replay either way.
 */
@Composable
fun LibraryReplayEntry(
    cards: List<ReplayHeroCard>,
    loading: Boolean,
    holder: String,
    memberSince: String?,
    onOpenReplay: (ReplayStoryPage) -> Unit,
) {
    if (loading) {
        ReplayCardRowSkeleton()
    } else if (cards.isNotEmpty()) {
        ReplayCardRow(
            cards = cards,
            holder = holder,
            memberSince = memberSince,
            onCardClick = onOpenReplay,
            modifier = Modifier.padding(vertical = 6.dp),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        )
    }
}
