package khaled.hassan.tune13.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.data.canvas.CanvasArtwork
import khaled.hassan.tune13.data.settings.LibrarySort
import kotlinx.coroutines.flow.StateFlow

/**
 * What the shared pages — Home, Explore, Library, Search and the rows they are
 * built from — need from the app around them: a handful of the user's settings
 * and which tracks are on disk. The phone answers from `AppSettings` and
 * `Downloads`, the desktop from its own stores; the pages read the same values
 * either way. Installed once at start, beside [khaled.hassan.tune13.ui.player.PlayerPlatform].
 */
interface AppUiHost {
    /** A swipe on a track row plays it next rather than adding it to the end of the queue. */
    val swipeToPlayNext: StateFlow<Boolean>

    /** Playlist browse ids pinned to the front of the Library's Playlists shelf, in pin order. */
    val pinnedPlaylists: StateFlow<List<String>>

    /** How a Library "Show all" grid is ordered. */
    val librarySort: StateFlow<LibrarySort>

    /**
     * The user's "reduce animation" setting, for the shared pages' own motion.
     * Null on a platform that has no such setting, which reads as "animate as
     * usual" - see [rememberReduceMotion].
     */
    val reduceAnimation: StateFlow<Boolean>? get() = null

    /**
     * The user's "live background" setting — the moving colour backdrop on the
     * shared pages. Null on a platform that has no such switch, which reads as
     * "animate as shipped" — see [rememberLiveBackground].
     */
    val liveBackground: StateFlow<Boolean>? get() = null

    /** Video ids of the tracks already downloaded, for the mark on their rows. */
    @Composable
    fun downloadedIds(): Set<String>

    /**
     * A release's motion cover, for Home's Top Picks — the same lookup the
     * album page makes. Null is the normal answer, and the only one where the
     * user has animated artwork off or the platform has no lookup.
     */
    suspend fun releaseMotion(album: String, artist: String): CanvasArtwork? = null

    /**
     * Apple Music's looping clip of the YouTube artist [browseId], billed as
     * [artistName], for Home's Top Picks. Null as for [releaseMotion].
     */
    suspend fun artistMotion(browseId: String, artistName: String): CanvasArtwork? = null
}

/**
 * Whether the shared pages should keep their motion to a minimum.
 *
 * The phone answers from Settings; the desktop has no such switch and animates
 * as usual. Read it wherever a shared component would otherwise animate, the
 * same way the app's own components read `AppSettings.reduceAnimation`.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val setting = AppUi.host.reduceAnimation ?: return false
    return setting.collectAsStateWithLifecycle().value
}

/**
 * Whether the shared pages should keep their colour backdrop still.
 *
 * The phone answers from Settings; the desktop has no such switch and keeps the
 * backdrop moving, as the app ships. Read it wherever a shared component draws
 * the mesh, the same way the app's own components read
 * `AppSettings.liveBackground`.
 */
@Composable
fun rememberLiveBackground(): Boolean {
    val setting = AppUi.host.liveBackground ?: return true
    return setting.collectAsStateWithLifecycle().value
}

object AppUi {
    @Volatile
    private var installed: AppUiHost? = null

    fun install(host: AppUiHost) {
        installed = host
    }

    val host: AppUiHost
        get() = checkNotNull(installed) { "AppUi.install was not called" }
}

/**
 * Whether the feeds answer a pull at the top with a refresh.
 *
 * On a phone that is a drag with a finger. A window has no such gesture — only
 * the mouse wheel, which scrolling up past the top of a page would turn into a
 * refresh nobody asked for — so the desktop switches it off.
 */
val LocalPullToRefreshEnabled = staticCompositionLocalOf { true }
