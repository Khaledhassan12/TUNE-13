package khaled.hassan.tune13

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import java.util.Locale
import khaled.hassan.tune13.auth.DiscordLoginScreen
import khaled.hassan.tune13.auth.GoogleAccountSession
import khaled.hassan.tune13.auth.SignInCandidate
import khaled.hassan.tune13.auth.SignInHost
import khaled.hassan.tune13.auth.SpotifyLoginScreen
import khaled.hassan.tune13.auth.WebSessionMode
import khaled.hassan.tune13.auth.YtMusicLoginScreen
import khaled.hassan.tune13.auth.signInHostOf
import khaled.hassan.tune13.data.AppUpdateChecker
import khaled.hassan.tune13.data.LocalGroups
import khaled.hassan.tune13.data.LocalMediaRepository
import khaled.hassan.tune13.data.NerdStats
import khaled.hassan.tune13.data.OfflinePlaylist
import khaled.hassan.tune13.data.OfflinePlaylists
import khaled.hassan.tune13.data.TopPicks
import khaled.hassan.tune13.data.TrackLog
import khaled.hassan.tune13.data.YtMusicRepository
import khaled.hassan.tune13.data.canvas.AppleArtistArtRepository
import khaled.hassan.tune13.data.canvas.keyColors
import khaled.hassan.tune13.data.innertube.InnertubeParser
import khaled.hassan.tune13.data.listentogether.JamInviteLink
import khaled.hassan.tune13.data.listentogether.ListenTogether
import khaled.hassan.tune13.data.listentogether.ServerConnectionState
import khaled.hassan.tune13.data.listentogether.partyQueueIndexOf
import khaled.hassan.tune13.data.lyrics.LyricLine
import khaled.hassan.tune13.data.lyrics.LyricsSource
import khaled.hassan.tune13.data.model.Account
import khaled.hassan.tune13.data.model.BrowseType
import khaled.hassan.tune13.data.model.DetailPage
import khaled.hassan.tune13.data.model.EntityType
import khaled.hassan.tune13.data.model.HomeLayout
import khaled.hassan.tune13.data.model.HomeSectionPref
import khaled.hassan.tune13.data.model.HomeShelf
import khaled.hassan.tune13.data.model.LikeStatus
import khaled.hassan.tune13.data.model.MoodGenre
import khaled.hassan.tune13.data.model.PlaybackSourceType
import khaled.hassan.tune13.data.model.QueueTier
import khaled.hassan.tune13.data.model.SearchFilter
import khaled.hassan.tune13.data.model.SearchHistoryEntity
import khaled.hassan.tune13.data.model.SearchResult
import khaled.hassan.tune13.data.model.ShelfItem
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.model.TopPick
import khaled.hassan.tune13.data.model.TopPickKind
import khaled.hassan.tune13.data.model.TopPickMood
import khaled.hassan.tune13.data.model.UiState
import khaled.hassan.tune13.data.model.UserPlaylist
import khaled.hassan.tune13.data.model.durationMillis
import khaled.hassan.tune13.data.model.isUnresolvedSpotify
import khaled.hassan.tune13.data.model.openableArtists
import khaled.hassan.tune13.data.model.withoutVideos
import khaled.hassan.tune13.data.scrobbling.LastFM
import khaled.hassan.tune13.data.scrobbling.ResonanceManager
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.data.settings.BitPerfectMode
import khaled.hassan.tune13.data.settings.BottomTabs
import khaled.hassan.tune13.data.settings.LibrarySort
import khaled.hassan.tune13.data.settings.LibraryViewType
import khaled.hassan.tune13.data.settings.LocalMusicSort
import khaled.hassan.tune13.data.settings.SongSort
import khaled.hassan.tune13.data.settings.ThemeMode
import khaled.hassan.tune13.data.sources.SourceConfig
import khaled.hassan.tune13.data.sources.SourceKind
import khaled.hassan.tune13.data.sources.SourceRegistry
import khaled.hassan.tune13.data.sources.TrackMatcher
import khaled.hassan.tune13.data.spotify.LocalPlaylist
import khaled.hassan.tune13.data.spotify.SPOTIFY_PAGE_PREFIX
import khaled.hassan.tune13.data.toGroup
import khaled.hassan.tune13.download.DownloadSession
import khaled.hassan.tune13.download.DownloadStore
import khaled.hassan.tune13.download.DownloadTarget
import khaled.hassan.tune13.download.Downloads
import khaled.hassan.tune13.download.MediaTagger
import khaled.hassan.tune13.playback.AudioCache
import khaled.hassan.tune13.playback.BoundedQueuePlanner
import khaled.hassan.tune13.playback.LinkRequest
import khaled.hassan.tune13.playback.MusicLink
import khaled.hassan.tune13.playback.OriginalVersion
import khaled.hassan.tune13.playback.PlayerDeepLink
import khaled.hassan.tune13.playback.PlayerState
import khaled.hassan.tune13.playback.QualityUpgrade
import khaled.hassan.tune13.playback.QueueBuilder
import khaled.hassan.tune13.playback.QueueCoordinator
import khaled.hassan.tune13.playback.QueueCoordinator.asQueueEntry
import khaled.hassan.tune13.playback.QueueScreenUndo
import khaled.hassan.tune13.playback.QueueShuffle
import khaled.hassan.tune13.playback.QueueSource
import khaled.hassan.tune13.playback.QueueUndoNotice
import khaled.hassan.tune13.playback.audio.bitperfect.BitPerfectOutput
import khaled.hassan.tune13.playback.autoplayEnabledFor
import khaled.hassan.tune13.playback.autoplaySectionStart
import khaled.hassan.tune13.playback.beginRadioQueue
import khaled.hassan.tune13.playback.cast.CastController
import khaled.hassan.tune13.playback.clearUserQueueWithUndo
import khaled.hassan.tune13.playback.commitRadioQueue
import khaled.hassan.tune13.playback.contextEntryKey
import khaled.hassan.tune13.playback.fromAutoplay
import khaled.hassan.tune13.playback.hasYouTubeOriginal
import khaled.hassan.tune13.playback.loadAutoplayTracks
import khaled.hassan.tune13.playback.moveQueueEntryToUser
import khaled.hassan.tune13.playback.playBoundedContext
import khaled.hassan.tune13.playback.playSongs
import khaled.hassan.tune13.playback.rememberMediaController
import khaled.hassan.tune13.playback.rememberPlayerState
import khaled.hassan.tune13.playback.removeQueueEntriesWithUndo
import khaled.hassan.tune13.playback.removeQueueItemWithUndo
import khaled.hassan.tune13.playback.replayFromHistory
import khaled.hassan.tune13.playback.revertToOriginal
import khaled.hassan.tune13.playback.setQueueDragActive
import khaled.hassan.tune13.playback.smart.VersionAudioAligner
import khaled.hassan.tune13.playback.swapToVersion
import khaled.hassan.tune13.playback.toDirectYouTubeMediaItem
import khaled.hassan.tune13.playback.toMediaItem
import khaled.hassan.tune13.playback.toSong
import khaled.hassan.tune13.playback.toggleAutoplay
import khaled.hassan.tune13.playback.toggleShuffle
import khaled.hassan.tune13.playback.undoQueueEdit
import khaled.hassan.tune13.playback.upgradeQuality
import khaled.hassan.tune13.sharedui.resources.Res as SharedRes
import khaled.hassan.tune13.sharedui.resources.search_addons_hint
import khaled.hassan.tune13.sharedui.resources.search_hint
import khaled.hassan.tune13.sharedui.resources.search_library_hint
import khaled.hassan.tune13.ui.AddonBlockedAlert
import khaled.hassan.tune13.ui.LyricsProviderState
import khaled.hassan.tune13.ui.MainViewModel
import khaled.hassan.tune13.ui.SearchSource
import khaled.hassan.tune13.ui.auth.SignInConfirmScreen
import khaled.hassan.tune13.ui.auth.SignInDomainChip
import khaled.hassan.tune13.ui.auth.SignInPageFooter
import khaled.hassan.tune13.ui.components.AccountProfileSelector
import khaled.hassan.tune13.ui.components.AppLanguageDialog
import khaled.hassan.tune13.ui.components.ArtistPickerDialog
import khaled.hassan.tune13.ui.components.BottomFadeScrim
import khaled.hassan.tune13.ui.components.BottomTab
import khaled.hassan.tune13.ui.components.BrowseActionsMenu
import khaled.hassan.tune13.ui.components.BrowseTarget
import khaled.hassan.tune13.ui.components.ChoiceAlert
import khaled.hassan.tune13.ui.components.ConfirmationAlert
import khaled.hassan.tune13.ui.components.DacVolumeHud
import khaled.hassan.tune13.ui.components.DacVolumeKeys
import khaled.hassan.tune13.ui.components.DownloadManagerPage
import khaled.hassan.tune13.ui.components.FLOATING_BAR_MAX_WIDTH
import khaled.hassan.tune13.ui.components.FieldConfig
import khaled.hassan.tune13.ui.components.FloatingBarsTapGuard
import khaled.hassan.tune13.ui.components.FloatingBottomBar
import khaled.hassan.tune13.ui.components.FrostedTopBar
import khaled.hassan.tune13.ui.components.GlassNavBar
import khaled.hassan.tune13.ui.components.GlobalProxyEditorAlert
import khaled.hassan.tune13.ui.components.HeldContextMenu
import khaled.hassan.tune13.ui.components.HeldItem
import khaled.hassan.tune13.ui.components.HomeLayoutDialog
import khaled.hassan.tune13.ui.components.InfoAlert
import khaled.hassan.tune13.ui.components.IosMenuPopover
import khaled.hassan.tune13.ui.components.LastfmLoginAlert
import khaled.hassan.tune13.ui.components.ListenBrainzTokenAlert
import khaled.hassan.tune13.ui.components.LocalAppBackdrop
import khaled.hassan.tune13.ui.components.LocalLiquidGlassEnabled
import khaled.hassan.tune13.ui.components.LocalPlayingBarsMotion
import khaled.hassan.tune13.ui.components.LongPressOrigin
import khaled.hassan.tune13.ui.components.LuckCardController
import khaled.hassan.tune13.ui.components.LuckHost
import khaled.hassan.tune13.ui.components.LyricsSourcesDialog
import khaled.hassan.tune13.ui.components.MenuAnchor
import khaled.hassan.tune13.ui.components.MiniPlayer
import khaled.hassan.tune13.ui.components.MiniPlayerPull
import khaled.hassan.tune13.ui.components.PlaylistImportAlert
import khaled.hassan.tune13.ui.components.PlaylistPickerSheet
import khaled.hassan.tune13.ui.components.QueueActionNotice
import khaled.hassan.tune13.ui.components.QueueActionNoticeHost
import khaled.hassan.tune13.ui.components.QueuePlaylistPicker
import khaled.hassan.tune13.ui.components.ReorderPlaylistPage
import khaled.hassan.tune13.ui.components.ResonanceLoginDialog
import khaled.hassan.tune13.ui.components.SearchField
import khaled.hassan.tune13.ui.components.ServerEditorHost
import khaled.hassan.tune13.ui.components.SongActionsMenu
import khaled.hassan.tune13.ui.components.SongRecognitionDialog
import khaled.hassan.tune13.ui.components.SourceProxyEditorAlert
import khaled.hassan.tune13.ui.components.TopBarAccountButton
import khaled.hassan.tune13.ui.components.TopBarDownloadButton
import khaled.hassan.tune13.ui.components.TopFadeBlur
import khaled.hassan.tune13.ui.components.TranslationLanguageDialog
import khaled.hassan.tune13.ui.components.UpdateAvailableDialog
import khaled.hassan.tune13.ui.components.VoiceSearchAlert
import khaled.hassan.tune13.ui.components.VolumeHud
import khaled.hassan.tune13.ui.components.WebDavConflictAlert
import khaled.hassan.tune13.ui.components.backdrop.backdrops.LayerBackdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.SnapshotBackdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.layerBackdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.rememberLayerBackdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.snapshotBackdropSource
import khaled.hassan.tune13.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import khaled.hassan.tune13.ui.components.handleDacVolumeKey
import khaled.hassan.tune13.ui.components.isGlassSupported
import khaled.hassan.tune13.ui.components.menuAnchor
import khaled.hassan.tune13.ui.components.optimizedHazeEffect
import khaled.hassan.tune13.ui.components.rememberVoiceSearch
import khaled.hassan.tune13.ui.components.topBarContentPadding
import khaled.hassan.tune13.ui.components.topBarHeight
import khaled.hassan.tune13.ui.haptics.Haptic
import khaled.hassan.tune13.ui.haptics.rememberHaptics
import khaled.hassan.tune13.ui.icons.Tune13Icons
import khaled.hassan.tune13.ui.navigation.AppDestination
import khaled.hassan.tune13.ui.navigation.AppNavigator
import khaled.hassan.tune13.ui.navigation.AppRoute
import khaled.hassan.tune13.ui.navigation.KeepSelectedTabOnBar
import khaled.hassan.tune13.ui.navigation.rememberBarTabs
import khaled.hassan.tune13.ui.onboarding.OnboardingScreen
import khaled.hassan.tune13.ui.performance.resolvePerformanceRefreshRate
import khaled.hassan.tune13.ui.player.LocalPlayerDock
import khaled.hassan.tune13.ui.player.MixViewRequest
import khaled.hassan.tune13.ui.player.MusicVideoEngine
import khaled.hassan.tune13.ui.player.NowPlayingScreen
import khaled.hassan.tune13.ui.player.PlayerDock
import khaled.hassan.tune13.ui.player.PlayerSheetMotion
import khaled.hassan.tune13.ui.player.QueueAutoMixPill
import khaled.hassan.tune13.ui.player.QueueBulkAction
import khaled.hassan.tune13.ui.player.rememberBookPlayer
import khaled.hassan.tune13.ui.player.rememberMiniAutoMixArtwork
import khaled.hassan.tune13.ui.replay.ReplayScreen
import khaled.hassan.tune13.ui.replay.ReplayShareSheet
import khaled.hassan.tune13.ui.replay.ReplayState
import khaled.hassan.tune13.ui.replay.ReplayStories
import khaled.hassan.tune13.ui.replay.ReplayStoryPage
import khaled.hassan.tune13.ui.replay.cards
import khaled.hassan.tune13.ui.replay.rememberReplayState
import khaled.hassan.tune13.ui.replay.year.ReplayYear
import khaled.hassan.tune13.ui.screens.AUDIOBOOKS_BROWSE_ID
import khaled.hassan.tune13.ui.screens.AccountAndScrobblingScreen
import khaled.hassan.tune13.ui.screens.AudiobooksScreen
import khaled.hassan.tune13.ui.screens.CACHE_FOLDER_BROWSE_ID
import khaled.hassan.tune13.ui.screens.ConnectScreen
import khaled.hassan.tune13.ui.screens.DetailScreen
import khaled.hassan.tune13.ui.screens.DiscordDialog
import khaled.hassan.tune13.ui.screens.DiscordDialogHost
import khaled.hassan.tune13.ui.screens.DiscordScreen
import khaled.hassan.tune13.ui.screens.DriveBackupAlerts
import khaled.hassan.tune13.ui.screens.DriveBackupAlertsHost
import khaled.hassan.tune13.ui.screens.DriveBackupScreen
import khaled.hassan.tune13.ui.screens.DriveDevicesScreen
import khaled.hassan.tune13.ui.screens.EqualizerPresetPage
import khaled.hassan.tune13.ui.screens.EqualizerScreen
import khaled.hassan.tune13.ui.screens.ExploreScreen
import khaled.hassan.tune13.ui.screens.FEED_BROWSE_PREFIX
import khaled.hassan.tune13.ui.screens.GOOGLE_ACCOUNT_URL
import khaled.hassan.tune13.ui.screens.HistoryScreen
import khaled.hassan.tune13.ui.screens.HomeScreen
import khaled.hassan.tune13.ui.screens.KhaLedHassanScreen
import khaled.hassan.tune13.ui.screens.LibraryGridPage
import khaled.hassan.tune13.ui.screens.LibraryReplayEntry
import khaled.hassan.tune13.ui.screens.LibraryScreen
import khaled.hassan.tune13.ui.screens.ListenTogetherScreen
import khaled.hassan.tune13.ui.screens.LocalFolder
import khaled.hassan.tune13.ui.screens.LocalFolderState
import khaled.hassan.tune13.ui.screens.LocalFolderTab
import khaled.hassan.tune13.ui.screens.MixesScreen
import khaled.hassan.tune13.ui.screens.MoodGenrePlaylistsScreen
import khaled.hassan.tune13.ui.screens.MoodGridPage
import khaled.hassan.tune13.ui.screens.PartyServerEditor
import khaled.hassan.tune13.ui.screens.SPOTIFY_BROWSE_ID
import khaled.hassan.tune13.ui.screens.SearchScreen
import khaled.hassan.tune13.ui.screens.SegmentedControl
import khaled.hassan.tune13.ui.screens.SettingsChoicePage
import khaled.hassan.tune13.ui.screens.SettingsScreen
import khaled.hassan.tune13.ui.screens.SignatureApiEditor
import khaled.hassan.tune13.ui.screens.SourceEditorAlert
import khaled.hassan.tune13.ui.screens.SourcesScreen
import khaled.hassan.tune13.ui.screens.SpotifyCanvasAuthScreen
import khaled.hassan.tune13.ui.screens.SpotifyLibraryScreen
import khaled.hassan.tune13.ui.screens.WearOsScreen
import khaled.hassan.tune13.ui.screens.isSpeedDialSource
import khaled.hassan.tune13.ui.screens.libraryDeviceItems
import khaled.hassan.tune13.ui.screens.libraryLinks
import khaled.hassan.tune13.ui.screens.libraryPodcasts
import khaled.hassan.tune13.ui.screens.localizedLabel
import khaled.hassan.tune13.ui.screens.sortedForDetail
import khaled.hassan.tune13.ui.screens.usesShelfPage
import khaled.hassan.tune13.ui.theme.SystemBarIcons
import khaled.hassan.tune13.ui.theme.Tune13Theme
import khaled.hassan.tune13.ui.theme.rememberArtworkPalette
import khaled.hassan.tune13.ui.utils.guardSheetFromContentTouches
import khaled.hassan.tune13.ui.utils.rememberIosOverscrollFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's overlay stack: every menu, sheet, dialog and full-screen host that
 * hangs over the page, held apart from [Tune13App] so the app's body is not one
 * JVM method with a size limit. See [AppOverlays].
 */

/** The overlay stack's own toggles and selections — one state object, so the stack takes one parameter. */
internal class OverlayFlags {
    val addonLeftOutOfDownload = mutableStateOf<Pair<String, SourceRegistry.DownloadExclusion>?>(null)
    val albumPlaylistTarget = mutableStateOf<BrowseTarget?>(null)
    val artistPickerTarget = mutableStateOf<Song?>(null)
    val blockedAddonSong = mutableStateOf<khaled.hassan.tune13.data.model.Song?>(null)
    val browseActions = mutableStateOf<BrowseTarget?>(null)
    val browseMenuAnchor = mutableStateOf<Rect?>(null)
    val browseMenuOrigin = mutableStateOf<HeldItem?>(null)
    val browseRenameInSheet = mutableStateOf(false)
    val choosingSourceQuality = mutableStateOf<SourceConfig?>(null)
    val confirmBitPerfect = mutableStateOf<BitPerfectMode?>(null)
    val confirmFixedVolume = mutableStateOf(false)
    val confirmJioSaavn = mutableStateOf(false)
    val confirmStartNewDownloadList = mutableStateOf(false)
    val convertedAudioId = mutableStateOf<String?>(null)
    val convertedFromAudio = mutableStateOf<Song?>(null)
    val convertedFromVideo = mutableStateOf<Song?>(null)
    val convertedVideoId = mutableStateOf<String?>(null)
    val creatingOfflinePlaylist = mutableStateOf(false)
    val creatingPlaylist = mutableStateOf(false)
    val discordDialog = mutableStateOf<DiscordDialog?>(null)
    val editingPartyServer = mutableStateOf(false)
    val editingSignatureApi = mutableStateOf(false)
    val editingSource = mutableStateOf<SourceConfig?>(null)
    val editingSourceProxy = mutableStateOf<SourceConfig?>(null)
    val folderMenuOpen = mutableStateOf(false)
    val keepVideoId = mutableStateOf<String?>(null)
    val linksLoading = mutableStateOf(false)
    val menuFromHistory = mutableStateOf(false)
    val menuFromPlayer = mutableStateOf(false)
    val menuFromQueue = mutableStateOf(false)
    val offlinePlaylistTarget = mutableStateOf<Song?>(null)
    val optimisticVersionSong = mutableStateOf<Song?>(null)
    val playerLiveCanvas = mutableStateOf(false)
    val playerMenuSleep = mutableStateOf(false)
    val playlistTarget = mutableStateOf<Song?>(null)
    val queuePlaylistCompletion = mutableStateOf<CompletableDeferred<Boolean>?>(null)
    val queuePlaylistSongs = mutableStateOf<List<Song>?>(null)
    val reorderEntries = mutableStateOf<UiState<List<Song>>>(UiState.Loading)
    val reorderSaving = mutableStateOf(false)
    val reorderTarget = mutableStateOf<UserPlaylist?>(null)
    val showAccountSelector = mutableStateOf(false)
    val showAppLanguage = mutableStateOf(false)
    val showDiscordLogin = mutableStateOf(false)
    val showHomeLayoutEditor = mutableStateOf(false)
    val showLastfmLogin = mutableStateOf(false)
    val showListenBrainzLogin = mutableStateOf(false)
    val showLyricsOffset = mutableStateOf(false)
    val showLyricsSources = mutableStateOf(false)
    val showNowPlaying = mutableStateOf(false)
    val showPlaylistImportDialog = mutableStateOf(false)
    val showProxyEditor = mutableStateOf(false)
    val showResonanceLogin = mutableStateOf(false)
    val showSmbEditor = mutableStateOf(false)
    val showSpotifyCanvasAuth = mutableStateOf(false)
    val showSpotifyLogin = mutableStateOf(false)
    val showTranslationLanguage = mutableStateOf(false)
    val showUpToDateAlert = mutableStateOf(false)
    val showUpdateCheckFailed = mutableStateOf(false)
    val showUpdateDialog = mutableStateOf(false)
    val showWebDavEditor = mutableStateOf(false)
    val songActions = mutableStateOf<Song?>(null)
    val songMenuAnchor = mutableStateOf<Rect?>(null)
    val songMenuOrigin = mutableStateOf<HeldItem?>(null)
    val songSortMenuOpen = mutableStateOf(false)
    val switchingAudioVersion = mutableStateOf(false)
    val webSession = mutableStateOf<WebSessionMode?>(null)
}

/** The overlay stack's saveable state, made in the composition that owns it. */
internal class OverlaySaved(
    val detailSearching: MutableState<Boolean>,
    val replaySharePage: MutableState<ReplayStoryPage?>,
    val replayStory: MutableState<ReplayStoryPage?>,
    val selectedTab: MutableIntState,
    val showReplayShare: MutableState<Boolean>,
    val yearStoryOpen: MutableState<Boolean>,
)

/** What the overlay stack reads and calls: the app's values and actions, passed once. */
internal class OverlayValues(
    val account: Account?,
    val activeAccountId: String?,
    val activeDock: PlayerDock?,
    val activeProfileId: String?,
    val addSongsToQueue: (List<Song>) -> Unit,
    val addToQueue: (Song) -> Unit,
    val clipboard: ClipboardManager,
    val context: Context,
    val controller: MediaController?,
    val detail: DetailPage?,
    val dismissPlayer: () -> Unit,
    val downloadFromCache: (List<Song>) -> Unit,
    val downloadSong: (Song) -> Unit,
    val driveAlerts: DriveBackupAlerts,
    val folderSortOf: (String) -> LocalMusicSort,
    val folderViewTypeOf: (String) -> LibraryViewType,
    val googleAccounts: List<GoogleAccountSession>,
    val hazeState: HazeState,
    val hideHomeMoods: Boolean,
    val hideTopPicks: Boolean,
    val likeStatusOf: (Song) -> LikeStatus,
    val listenBrainzToken: String,
    val livePlayerBackdrop: LayerBackdrop,
    val localPlaylists: List<LocalPlaylist>,
    val luck: LuckCardController,
    val missingVersions: SnapshotStateList<String>,
    val navigator: AppNavigator,
    val nowPlaying: @Composable (Song) -> Unit,
    val offlinePlaylists: List<OfflinePlaylist>,
    val onboardingComplete: Boolean,
    val onboardingShown: MutableTransitionState<Boolean>,
    val pageBackdrop: SnapshotBackdrop,
    val partyState: ListenTogether.State,
    val pinnedToOriginal: Set<String>,
    val play: (List<Song>, Int) -> Unit,
    val playAudiobook: (List<Song>, Int, Long) -> Unit,
    val playFrom: (List<Song>, Int, QueueSource) -> Unit,
    val playNext: (Song) -> Unit,
    val playRadio: (Song, QueueSource) -> Unit,
    val playSongsNext: (List<Song>) -> Unit,
    val player: PlayerState,
    val playerBackdrop: SnapshotBackdrop,
    val playerDock: PlayerDock,
    val playerRaised: Boolean,
    val playerSheetMotion: PlayerSheetMotion,
    val playerSong: Song?,
    val playlists: List<UserPlaylist>,
    val playlistsLoading: Boolean,
    val qualityUpgradesInFlight: Set<String>,
    val reduceDynamicBlur: Boolean,
    val reducePlayerMotion: Boolean,
    val removeFromCache: (List<Song>) -> Unit,
    val replay: ReplayState,
    val replayYear: ReplayYear?,
    val scope: CoroutineScope,
    val showQueueNotice: (String) -> Unit,
    val signedIn: Boolean,
    val songSort: SongSort,
    val startDownload: (List<Song>, DownloadTarget?) -> Unit,
    val startRadio: (Song) -> Unit,
    val switchToMusicOnly: suspend (Song, Boolean) -> Unit,
    val switchToVideo: suspend (Song, Boolean) -> Unit,
    val toggleLikeOf: (Song) -> Unit,
    val updateNotice: AppUpdateChecker.UpdateInfo?,
    val uploadToWebDav: (List<Song>) -> Unit,
    val versionContext: Context,
    val viewModel: MainViewModel,
    val visibleHomeState: UiState<List<HomeShelf>>,
    val webdavUrl: String,
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppOverlays(
    state: OverlayFlags,
    saved: OverlaySaved,
    v: OverlayValues,
) {
    // ---- The page's still, for a menu hung over it ----
    // Taken as a ⋮ or ⋯ menu opens over a page, let go once it has played
    // its way out — see [pageBackdrop]. Read in a scope of its own, as
    // the menus are below, so a menu opening recomposes only this.
    Isolated {
        val pageMenuUp =
            (state.songActions.value != null && state.songMenuOrigin.value == null && !(state.menuFromPlayer.value && v.playerRaised)) ||
                (state.browseActions.value != null && state.browseMenuOrigin.value == null && !state.browseRenameInSheet.value)
        LaunchedEffect(pageMenuUp, v.reduceDynamicBlur) {
            if (pageMenuUp && !v.reduceDynamicBlur && isGlassSupported()) {
                v.pageBackdrop.capture()
            } else {
                delay(SNAPSHOT_RELEASE_DELAY_MS)
                v.pageBackdrop.release()
            }
        }
    }

    // ---- Long-press track actions ----
    // One body for every frame the track menu comes in: the panel hung off
    // a ⋮ or the player's ⋯, and the one a held row lifts into. Every
    // callback below is the same in each; only the frame differs.
    val songMenuBody: @Composable (Song) -> Unit = { heldSong ->
        SongActionsMenuHost(
            heldSong = heldSong,
            menuFromPlayer = state.menuFromPlayer.value,
            openSleepTimer = state.playerMenuSleep.value,
            menuFromQueue = state.menuFromQueue.value,
            menuFromHistory = state.menuFromHistory.value,
            linksLoading = state.linksLoading.value,
            optimisticVersionSong = state.optimisticVersionSong.value,
            convertedAudioId = state.convertedAudioId.value,
            convertedVideoId = state.convertedVideoId.value,
            keepVideoId = state.keepVideoId.value,
            convertedFromVideo = state.convertedFromVideo.value,
            convertedFromAudio = state.convertedFromAudio.value,
            switchingAudioVersion = state.switchingAudioVersion.value,
            controller = v.controller,
            playerSongId = v.player.song?.videoId,
            partyInParty = v.partyState.inParty,
            versionContext = v.versionContext,
            context = v.context,
            scope = v.scope,
            viewModel = v.viewModel,
            detail = v.detail,
            signedIn = v.signedIn,
            webdavUrl = v.webdavUrl,
            pinnedToOriginal = v.pinnedToOriginal,
            qualityUpgradesInFlight = v.qualityUpgradesInFlight,
            missingVersions = v.missingVersions,
            localPlaylists = v.localPlaylists,
            likeStatusOf = v.likeStatusOf,
            toggleLikeOf = v.toggleLikeOf,
            playNext = v.playNext,
            addToQueue = v.addToQueue,
            startRadio = v.startRadio,
            showQueueNotice = v.showQueueNotice,
            downloadFromCache = v.downloadFromCache,
            downloadSong = v.downloadSong,
            uploadToWebDav = { songs -> v.uploadToWebDav(songs) },
            removeFromCache = v.removeFromCache,
            clipboard = v.clipboard,
            switchToMusicOnly = { song, pause -> v.switchToMusicOnly(song, pause) },
            switchToVideo = { song, pause -> v.switchToVideo(song, pause) },
            onSongActionsChange = { state.songActions.value = it },
            onPlaylistTargetChange = { state.playlistTarget.value = it },
            onOfflinePlaylistTargetChange = { state.offlinePlaylistTarget.value = it },
            onArtistPickerTargetChange = { state.artistPickerTarget.value = it },
            onShowLyricsOffsetChange = { state.showLyricsOffset.value = it },
            onOptimisticVersionSongChange = { state.optimisticVersionSong.value = it },
            onConvertedFromVideoChange = { state.convertedFromVideo.value = it },
            onConvertedAudioIdChange = { state.convertedAudioId.value = it },
            onConvertedFromAudioChange = { state.convertedFromAudio.value = it },
            onConvertedVideoIdChange = { state.convertedVideoId.value = it },
            onKeepVideoIdChange = { state.keepVideoId.value = it },
            dismissPlayer = v.dismissPlayer,
        )
    }

    // ---- Now Playing ----
    val playerSong = v.playerSong
    if (v.playerRaised && playerSong != null) {
        PlayerSheetHost(
            playerSheetMotion = v.playerSheetMotion,
            playerDock = v.playerDock,
            reducePlayerMotion = v.reducePlayerMotion,
            reduceDynamicBlur = v.reduceDynamicBlur,
            activeDock = v.activeDock,
            playerSong = playerSong,
            nowPlaying = v.nowPlaying,
            songActions = state.songActions.value,
            onSongActionsChanged = { state.songActions.value = it },
            songMenuOrigin = state.songMenuOrigin.value,
            menuFromPlayer = state.menuFromPlayer.value,
            menuFromQueue = state.menuFromQueue.value,
            songMenuAnchor = state.songMenuAnchor.value,
            playerBackdrop = v.playerBackdrop,
            livePlayerBackdrop = v.livePlayerBackdrop,
            playerLiveCanvas = state.playerLiveCanvas.value,
            onClose = { state.showNowPlaying.value = false },
            dismissPlayer = v.dismissPlayer,
            viewModel = v.viewModel,
            songMenuBody = songMenuBody,
        )
    }

    // ---- Replay stories ----
    // Mounted out here rather than inside the pane above, because a story
    // covers the window: on a tablet the page is only the left half of the
    // row, and a story laid out inside it would run alongside the player
    // instead of over it.
    saved.replayStory.value?.let { start ->
        v.replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
            ReplayStories(
                summary = summary,
                start = start,
                onClose = { saved.replayStory.value = null },
                onShare = { card ->
                    saved.replaySharePage.value = card
                    saved.showReplayShare.value = true
                },
                paused = saved.showReplayShare.value,
            )
        }
    }

    // ---- Share the Replay ----
    if (saved.showReplayShare.value) {
        v.replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
            ModalBottomSheet(
                onDismissRequest = { saved.showReplayShare.value = false },
                // Straight to full height. The sheet is a picture and two
                // buttons, and half-open it showed the picture with both
                // buttons below the fold — a sheet whose only two controls
                // need a drag to reach.
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                ReplayShareSheet(
                    summary = summary,
                    holder = v.account?.name.orEmpty(),
                    memberSince = v.replay.memberSince,
                    page = saved.replaySharePage.value,
                    onDismiss = { saved.showReplayShare.value = false },
                )
            }
        }
    }

    // ---- Replay year story ----
    // Mounted over the window like the Replay story, for the same reason.
    khaled.hassan.tune13.ui.replay.year.ReplayYearHost(
        year = v.replayYear,
        open = saved.yearStoryOpen.value,
        onClose = { saved.yearStoryOpen.value = false },
        // A chapter is watched once the story has moved past its last card,
        // which the story itself reports as it goes.
        onChapterWatched = { chapter ->
            v.replayYear?.let { AppSettings.markReplayChapterWatched(it.year, chapter.name) }
        },
    )

    // ---- Track menu ----
    // In a recompose scope of its own: whether a menu is up is read in
    // here, and read in the app's own body it recomposed all of the app
    // on the frame the menu starts to grow — the stutter at the start of
    // its spring, blur or no blur.
    Isolated {
        // Drawn over everything, tab bar and mini player included, and kept
        // composed through its own exit — so it is not gated on songActions.
        HeldContextMenu(
            item = state.songActions.value?.takeUnless { state.menuFromPlayer.value && v.playerRaised },
            held = state.songMenuOrigin.value,
            hazeState = v.hazeState,
            onDismiss = { state.songActions.value = null },
            preview = if (state.menuFromQueue.value) {
                { song -> khaled.hassan.tune13.ui.player.QueueSongPreview(song) }
            } else null,
            // Tapping the lifted track opens its album, as Apple Music's does.
            onPreviewClick = { song ->
                song.albumId?.let { id ->
                    state.songActions.value = null
                    v.dismissPlayer()
                    v.viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                }
            },
        ) { song ->
            songMenuBody(song)
        }
        // A tap on a ⋮ — or on the player's ⋯ while the player is part of the
        // page, as on a tablet — hangs the same menu off that button. While the
        // player is a sheet the sheet draws its own (above), so it can sit
        // over the player and blur it.
        // A player menu goes with the player: left up, it would carry on here,
        // over the page.
        LaunchedEffect(v.playerRaised) {
            if (!v.playerRaised && state.menuFromPlayer.value) state.songActions.value = null
        }
        IosMenuPopover(
            item = state.songActions.value?.takeIf { state.songMenuOrigin.value == null && !(state.menuFromPlayer.value && v.playerRaised) },
            anchor = state.songMenuAnchor.value,
            onDismiss = { state.songActions.value = null },
            backdrop = v.pageBackdrop,
            hazeState = v.hazeState,
        ) { song ->
            songMenuBody(song)
        }
        // A closed menu forgets where it was held and what it hung off, so
        // whatever opens it next starts from nothing.
        LaunchedEffect(state.songActions.value == null) {
            if (state.songActions.value == null) {
                state.songMenuOrigin.value = null
                state.songMenuAnchor.value = null
                state.menuFromQueue.value = false
                state.menuFromHistory.value = false
                state.playerMenuSleep.value = false
            }
        }
    }

    state.queuePlaylistSongs.value?.let { targets ->
        val completion = state.queuePlaylistCompletion.value
        val finish: (Boolean) -> Unit = { completed ->
            completion?.complete(completed)
            if (state.queuePlaylistCompletion.value === completion) state.queuePlaylistSongs.value = null
        }
        key(completion) {
            QueuePlaylistPicker(
                songs = targets,
                viewModel = v.viewModel,
                onNotice = { message -> Toast.makeText(v.context, message, Toast.LENGTH_LONG).show() },
                onComplete = { finish(true) },
                onDismiss = { finish(false) },
            )
        }
    }

    // ---- Pick which credited artist to open ----
    state.artistPickerTarget.value?.let { target ->
        ArtistPickerHost(
            target = target,
            context = v.context,
            viewModel = v.viewModel,
            onDismiss = { state.artistPickerTarget.value = null },
            dismissPlayer = { v.dismissPlayer() },
        )
    }

    // ---- Add to playlist / new playlist ----
    // One sheet for both, because they are one decision: the list of
    // playlists with a way to make another. `creatingPlaylist` opens it
    // straight onto the form, which is what the Library tile means.
    if (state.playlistTarget.value != null || state.creatingPlaylist.value) {
        val target = state.playlistTarget.value
        val dismiss = {
            state.playlistTarget.value = null
            state.creatingPlaylist.value = false
        }
        PlaylistPickerSheet(
            playlists = v.playlists,
            loading = v.playlistsLoading,
            song = target,
            startCreating = target == null,
            onDismiss = dismiss,
            onAdd = { picked ->
                target?.let { song ->
                    v.viewModel.addToPlaylists(picked, song) { added, alreadyThere, failed ->
                        // One line for the whole batch, saying the outcome
                        // that matters most: what went in, else that it was
                        // all there already, else that it didn't work.
                        v.showQueueNotice(
                            when {
                                added > 1 -> v.context.resources.getQuantityString(
                                    R.plurals.added_to_playlists_notice, added, added,
                                )
                                added == 1 -> v.context.getString(R.string.song_added_to_playlist)
                                alreadyThere > 0 && failed == 0 ->
                                    v.context.getString(R.string.song_already_in_playlist)
                                else -> v.context.getString(R.string.failed)
                            },
                        )
                    }
                }
            },
            onCreate = { title, privacy ->
                v.viewModel.createPlaylist(title, privacy, target)
            },
        )
    }

    state.albumPlaylistTarget.value?.let { target ->
        PlaylistPickerSheet(
            playlists = v.playlists,
            loading = v.playlistsLoading,
            song = target.songs.firstOrNull(),
            headerTitle = target.title,
            onDismiss = { state.albumPlaylistTarget.value = null },
            onAdd = { picked ->
                v.viewModel.addSongsToPlaylists(picked, target.songs) { added, alreadyThere, failed ->
                    // The whole line, brackets and all, comes from the string: this app is
                    // Arabic first, and a sentence assembled in Kotlin puts Latin brackets
                    // and a Latin separator around a right-to-left fragment. Only the
                    // counts that happened are in it - this path has no "incompatible" rows.
                    val songs = target.songs.size
                    v.showQueueNotice(
                        when {
                            alreadyThere > 0 && failed > 0 -> v.context.getString(
                                R.string.playlist_add_partial_both, added, songs, alreadyThere, failed,
                            )
                            alreadyThere > 0 -> v.context.getString(
                                R.string.playlist_add_partial_already, added, songs, alreadyThere,
                            )
                            failed > 0 -> v.context.getString(
                                R.string.playlist_add_partial_failed, added, songs, failed,
                            )
                            else -> v.context.getString(R.string.queue_playlist_added, added, songs)
                        },
                    )
                }
            },
            onCreate = { title, privacy ->
                v.viewModel.createPlaylistWithVideoIds(
                    title = title,
                    privacy = privacy,
                    videoIds = target.songs.map { it.videoId },
                    songs = target.songs,
                )
            },
        )
    }

    // ---- Add to a device playlist / new device playlist ----
    // The sheet above over the offline player's own playlists, for a track
    // that is a file on this device. Nothing here waits on a network, so
    // there is no loading state and the outcome is known on the tap.
    if (state.offlinePlaylistTarget.value != null || state.creatingOfflinePlaylist.value) {
        val target = state.offlinePlaylistTarget.value
        val dismiss = {
            state.offlinePlaylistTarget.value = null
            state.creatingOfflinePlaylist.value = false
        }
        val choices = remember(v.offlinePlaylists) {
            v.offlinePlaylists.map { playlist ->
                UserPlaylist(
                    playlistId = playlist.id,
                    title = playlist.title,
                    subtitle = v.context.resources.getQuantityString(
                        R.plurals.song_count_plural,
                        playlist.songs.size,
                        playlist.songs.size,
                    ),
                    thumbnailUrl = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                        .takeUnless { playlist.isLiked },
                )
            }
        }
        PlaylistPickerSheet(
            playlists = choices,
            loading = false,
            song = target,
            startCreating = target == null,
            offline = true,
            onDismiss = dismiss,
            onAdd = { picked ->
                target?.let { song ->
                    val result = OfflinePlaylists.add(picked.mapTo(HashSet()) { it.playlistId }, listOf(song))
                    v.showQueueNotice(
                        when {
                            result.added > 1 -> v.context.resources.getQuantityString(
                                R.plurals.added_to_playlists_notice, result.added, result.added,
                            )
                            result.added == 1 -> v.context.getString(R.string.song_added_to_playlist)
                            result.alreadyThere > 0 -> v.context.getString(R.string.song_already_in_playlist)
                            else -> v.context.getString(R.string.failed)
                        },
                    )
                }
            },
            onCreate = { title, _ ->
                OfflinePlaylists.create(title, listOfNotNull(target))
                if (target != null) v.showQueueNotice(v.context.getString(R.string.song_added_to_playlist))
            },
        )
    }

    if (state.showPlaylistImportDialog.value) {
        BackHandler { state.showPlaylistImportDialog.value = false }
        PlaylistImportAlert(
            hazeState = v.hazeState,
            signedIn = v.signedIn,
            onImported = { title, privacy, songs ->
                v.viewModel.createPlaylistWithVideoIds(
                    title,
                    privacy,
                    songs.map { it.videoId },
                    songs,
                ) { browseId, pTitle, savedLocally ->
                    v.showQueueNotice(
                        v.context.getString(
                            if (savedLocally && v.signedIn) R.string.spotify_import_local_fallback
                            else R.string.spotify_import_done,
                            pTitle,
                        ),
                    )
                    browseId?.let { id ->
                        v.viewModel.openDetail(id, pTitle, "${songs.size} songs", songs.firstOrNull()?.thumbnailUrl)
                    }
                }
            },
            onDismiss = { state.showPlaylistImportDialog.value = false },
        )
    }

    // ---- Album / playlist actions ----
    // Opened by holding a card on any tab, or from the release page's own
    // overflow. What a track's long-press menu is to one song, this is to
    // the whole release — the queue rows above all.
    // One body for every frame alike — see songMenuBody.
    val browseMenuBody: @Composable (BrowseTarget) -> Unit = { target ->
        BrowseActionsMenuHost(
            target = target,
            viewModel = v.viewModel,
            signedIn = v.signedIn,
            playlists = v.playlists,
            localPlaylists = v.localPlaylists,
            withBrowseSongs = v.withBrowseSongs,
            playSongsNext = v.playSongsNext,
            addSongsToQueue = v.addSongsToQueue,
            play = v.play,
            startDownload = v.startDownload,
            browseRenameInSheet = state.browseRenameInSheet.value,
            onBrowseActionsChange = { state.browseActions.value = it },
            onBrowseRenameInSheetChange = { state.browseRenameInSheet.value = it },
            onBrowseMenuOriginChange = { state.browseMenuOrigin.value = it },
            onAlbumPlaylistTargetChange = { state.albumPlaylistTarget.value = it },
            detail = v.detail,
            onDetailSearchingChange = { saved.detailSearching.value = it },
            reorderTarget = state.reorderTarget.value,
            onReorderTargetChange = { state.reorderTarget.value = it },
            onReorderEntriesChange = { state.reorderEntries.value = it },
            onReorderSavingChange = { state.reorderSaving.value = it },
            context = v.context,
            scope = v.scope,
        )
    }

    // In a recompose scope of its own, as the track menu's is.
    Isolated {
        // Rename is a text field and a keyboard, which have no place on a menu
        // floating over the page: the menu hands it on, and the form comes up
        // here on a sheet of its own.
        state.browseActions.value?.takeIf { state.browseRenameInSheet.value }?.let { target ->
            ModalBottomSheet(
                onDismissRequest = { state.browseActions.value = null },
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                browseMenuBody(target)
            }
        }
        HeldContextMenu(
            item = state.browseActions.value,
            held = state.browseMenuOrigin.value,
            hazeState = v.hazeState,
            onDismiss = { state.browseActions.value = null },
            // Tapping the lifted card opens it, as a tap on it in the list
            // would have. Not for a Local Music grouping, which has no page.
            onPreviewClick = { target ->
                target.browseId?.let { id ->
                    state.browseActions.value = null
                    v.viewModel.openDetail(
                        browseId = id,
                        title = target.title,
                        subtitle = target.subtitle,
                        thumbnailUrl = target.thumbnailUrl,
                        type = target.type,
                    )
                }
            },
        ) { target ->
            browseMenuBody(target)
        }
        // A tap on a ⋯ — the release page's own — hangs the menu off it.
        IosMenuPopover(
            item = state.browseActions.value?.takeIf { state.browseMenuOrigin.value == null && !state.browseRenameInSheet.value },
            anchor = state.browseMenuAnchor.value,
            onDismiss = { state.browseActions.value = null },
            backdrop = v.pageBackdrop,
            hazeState = v.hazeState,
        ) { target ->
            browseMenuBody(target)
        }
        LaunchedEffect(state.browseActions.value == null) {
            if (state.browseActions.value == null) {
                state.browseMenuOrigin.value = null
                state.browseMenuAnchor.value = null
                state.browseRenameInSheet.value = false
            }
        }
    }

    // ---- Welcome (once; under the sign-in WebView it can open) ----
    // There from the first frame, so no way in; on the way out it drops
    // like a dismissed sheet onto the app it was standing in front of.
    AnimatedVisibility(
        visibleState = v.onboardingShown,
        enter = EnterTransition.None,
        exit = slideOutVertically(
            tween<IntOffset>(durationMillis = 560, easing = OnboardingDismissEasing),
        ) { it },
    ) {
        OnboardingScreen(
            signedIn = v.signedIn,
            initialName = remember {
                ListenTogether.nickname().ifBlank { v.account?.name.orEmpty() }
            },
            onNameChosen = ListenTogether::setNickname,
            onSignIn = { state.webSession.value = WebSessionMode.SIGN_IN },
            onFinish = AppSettings::setOnboardingComplete,
        )
    }

    // ---- Google sign-in (full screen WebView) ----
    state.webSession.value?.let { mode ->
        GoogleSignInWebViewHost(
            mode = mode,
            googleAccounts = v.googleAccounts,
            activeAccountId = v.activeAccountId,
            viewModel = v.viewModel,
            navigator = v.navigator,
            selectedTab = saved.selectedTab.value,
            onSelectedTabChange = { saved.selectedTab.value = it },
            onWebSessionChange = { state.webSession.value = it },
        )
    }

    // ---- Update available (once per launch; held until the welcome is done) ----
    if (state.showUpdateDialog.value && v.onboardingComplete) {
        v.updateNotice?.let { update ->
            UpdateAvailableDialog(
                version = update.version,
                notes = update.notes,
                hazeState = v.hazeState,
                // A download in progress keeps running behind the closed
                // sheet — only the sheet itself goes away. The top bar's
                // update icon reopens it onto whatever state it reached.
                // Closing the sheet is the dismissal: the scrim and Remind
                // Me Later are the same answer, and both are remembered.
                onDismiss = {
                    state.showUpdateDialog.value = false
                    AppSettings.snoozeUpdate(update.version)
                },
                onDownload = {
                    if (update.apkUrl != null) {
                        v.scope.launch { AppUpdateChecker.downloadApk(v.context) }
                    } else {
                        v.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                        state.showUpdateDialog.value = false
                    }
                },
                onCancelDownload = {
                    AppUpdateChecker.cancelDownload()
                },
                onInstall = {
                    val ready = AppUpdateChecker.download.value as? AppUpdateChecker.DownloadState.Ready
                    ready?.let { AppUpdateChecker.installApk(v.context, it.file) }
                },
                onOpenReleasePage = {
                    AppUpdateChecker.resetDownload()
                    v.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                    state.showUpdateDialog.value = false
                },
            )
        }
    }

    // ---- Check for Updates: the two answers that have nothing to install ----
    if (state.showUpToDateAlert.value) {
        InfoAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.update_up_to_date_title),
            description = stringResource(R.string.update_up_to_date_body, BuildConfig.VERSION_NAME),
            onDismiss = { state.showUpToDateAlert.value = false },
        )
    }

    if (state.showUpdateCheckFailed.value) {
        // Why the look failed, not only that it did: "make sure you're online"
        // was shown for a refusal from GitHub too, which is how a phone that
        // was online came to be told its connection was the problem.
        val failure = (AppUpdateChecker.status.collectAsStateWithLifecycle().value
            as? AppUpdateChecker.Status.Failed)?.reason
        InfoAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.update_check_failed_title),
            description = stringResource(
                failure?.let { AppUpdateChecker.failureText(it) } ?: R.string.update_check_failed_body,
            ),
            onDismiss = { state.showUpdateCheckFailed.value = false },
        )
    }

    if (state.showLyricsSources.value) {
        BackHandler { state.showLyricsSources.value = false }
        LyricsSourcesDialog(
            hazeState = v.hazeState,
            onDismiss = { state.showLyricsSources.value = false },
        )
    }

    if (state.showHomeLayoutEditor.value) {
        HomeLayoutEditorHost(
            state = v.visibleHomeState,
            includeTopPicks = !v.hideTopPicks,
            includeMoods = !v.hideHomeMoods,
            hazeState = v.hazeState,
            onDismiss = { state.showHomeLayoutEditor.value = false },
        )
    }

    if (state.songSortMenuOpen.value) {
        BackHandler { state.songSortMenuOpen.value = false }
        FrostedSortMenu(
            hazeState = v.hazeState,
            selected = v.songSort,
            // Only a page whose files carry track tags — a local album —
            // has anything to sort by track number.
            offerTrackNumber = (v.detail?.songs as? UiState.Success)?.data
                .orEmpty()
                .any { it.trackNumber != null },
            onSelect = { option ->
                v.detail?.browseId?.let { AppSettings.setDetailSongSort(it, option) }
                state.songSortMenuOpen.value = false
            },
            // Flipping the date direction deliberately leaves the menu up:
            // closing it here would cut the arrow's rotation animation off
            // before it played, and the open menu lets the direction flip
            // read against the list reordering behind the frost.
            onFlipDateDirection = {
                v.detail?.browseId?.let { browseId ->
                    val next = when (v.songSort) {
                        SongSort.DATE_ADDED_DESC -> SongSort.DATE_ADDED_ASC
                        SongSort.DATE_ADDED_ASC -> SongSort.DATE_ADDED_DESC
                        else -> SongSort.DATE_ADDED_DESC
                    }
                    AppSettings.setDetailSongSort(browseId, next)
                }
            },
            onDismiss = { state.songSortMenuOpen.value = false },
        )
    }

    val menuFolder = v.detail?.browseId?.takeIf { it.isDeviceFolder() }
    if (state.folderMenuOpen.value && menuFolder != null) {
        BackHandler { state.folderMenuOpen.value = false }
        val downloadsFolder = menuFolder == "local:downloads"
        val viewType = v.folderViewTypeOf(menuFolder)
        FrostedFolderMenu(
            hazeState = v.hazeState,
            sort = v.folderSortOf(menuFolder),
            viewType = viewType,
            onSort = { option ->
                if (downloadsFolder) AppSettings.setDownloadedMusicSort(option)
                else AppSettings.setLocalMusicSort(option)
                state.folderMenuOpen.value = false
            },
            onToggleViewType = {
                val next = if (viewType == LibraryViewType.GRID) LibraryViewType.LIST else LibraryViewType.GRID
                if (downloadsFolder) AppSettings.setDownloadedMusicViewType(next)
                else AppSettings.setLocalMusicViewType(next)
                state.folderMenuOpen.value = false
            },
            onDismiss = { state.folderMenuOpen.value = false },
        )
    }

    if (state.showAccountSelector.value) {
        BackHandler { state.showAccountSelector.value = false }
        AccountProfileSelector(
            accounts = v.googleAccounts,
            activeAccountId = v.activeAccountId,
            activeProfileId = v.activeProfileId,
            hazeState = v.hazeState,
            onSelect = { selected, profile -> v.viewModel.selectProfile(selected.accountId, profile.profileId) },
            onAddAccount = {
                state.showAccountSelector.value = false
                state.webSession.value = WebSessionMode.SIGN_IN
            },
            onRemoveAccount = { selected ->
                v.viewModel.removeAccount(selected.accountId)
                state.showAccountSelector.value = false
            },
            onOpenSettings = {
                state.showAccountSelector.value = false
                v.navigator.push(AppRoute.Settings)
            },
            onDismiss = { state.showAccountSelector.value = false },
        )
    }

    if (state.showAppLanguage.value) {
        BackHandler { state.showAppLanguage.value = false }
        AppLanguageDialog(
            hazeState = v.hazeState,
            onDismiss = { state.showAppLanguage.value = false },
        )
    }

    if (state.showTranslationLanguage.value) {
        BackHandler { state.showTranslationLanguage.value = false }
        TranslationLanguageDialog(
            hazeState = v.hazeState,
            onDismiss = { state.showTranslationLanguage.value = false },
        )
    }

    SignInAndStorageHost(
        hazeState = v.hazeState,
        showListenBrainzLogin = state.showListenBrainzLogin.value,
        listenBrainzToken = v.listenBrainzToken,
        showResonanceLogin = state.showResonanceLogin.value,
        showLastfmLogin = state.showLastfmLogin.value,
        showWebDavEditor = state.showWebDavEditor.value,
        showSmbEditor = state.showSmbEditor.value,
        onShowListenBrainzLoginChange = { state.showListenBrainzLogin.value = it },
        onShowResonanceLoginChange = { state.showResonanceLogin.value = it },
        onShowLastfmLoginChange = { state.showLastfmLogin.value = it },
        onShowWebDavEditorChange = { state.showWebDavEditor.value = it },
        onShowSmbEditorChange = { state.showSmbEditor.value = it },
    )

    // A clash mid-upload, answered here so the scrim covers the tab bar
    // and mini player like every other alert. Backing out is a skip —
    // leaving the batch suspended on a dismissed dialog would hang the
    // upload with no way to reach the question again.
    val uploadConflict by khaled.hassan.tune13.data.webdav.WebDavUploads.conflict.collectAsStateWithLifecycle()
    uploadConflict?.let { req ->
        var applyToAll by remember(req) { mutableStateOf(false) }
        val answer: (khaled.hassan.tune13.data.webdav.WebDavUploads.Choice) -> Unit = { choice ->
            req.answer.complete(
                khaled.hassan.tune13.data.webdav.WebDavUploads.Resolution(choice, applyToAll),
            )
        }
        BackHandler { answer(khaled.hassan.tune13.data.webdav.WebDavUploads.Choice.SKIP) }
        WebDavConflictAlert(
            hazeState = v.hazeState,
            fileName = req.fileName,
            showApplyToAll = req.remaining > 0,
            applyToAll = applyToAll,
            onApplyToAllChange = { applyToAll = it },
            onOverwrite = { answer(khaled.hassan.tune13.data.webdav.WebDavUploads.Choice.OVERWRITE) },
            onKeepBoth = { answer(khaled.hassan.tune13.data.webdav.WebDavUploads.Choice.KEEP_BOTH) },
            onSkip = { answer(khaled.hassan.tune13.data.webdav.WebDavUploads.Choice.SKIP) },
            onDismiss = { answer(khaled.hassan.tune13.data.webdav.WebDavUploads.Choice.SKIP) },
        )
    }

    // ---- Discord sign-in (full screen WebView) ----
    if (state.showDiscordLogin.value) {
        BackHandler { state.showDiscordLogin.value = false }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { state.showDiscordLogin.value = false }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        "Sign in to Discord",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                DiscordLoginScreen(
                    onTokenCaptured = { token ->
                        AppSettings.setDiscordToken(token)
                        state.showDiscordLogin.value = false
                    },
                )
            }
        }
    }

    // ---- Spotify sign-in (full screen WebView) ----
    // Out here with Discord's rather than on the Spotify page itself: see
    // SpotifyLoginScreen for what the blurred content tree does to a WebView.
    if (state.showSpotifyLogin.value) {
        BackHandler { state.showSpotifyLogin.value = false }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { state.showSpotifyLogin.value = false }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        stringResource(R.string.spotify_sign_in),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                SpotifyLoginScreen(
                    modifier = Modifier.navigationBarsPadding(),
                    onConnected = { token ->
                        AppSettings.setSpotifySpdcToken(token)
                        state.showSpotifyLogin.value = false
                    },
                )
            }
        }
    }

    if (state.showSpotifyCanvasAuth.value) {
        BackHandler { state.showSpotifyCanvasAuth.value = false }
        SpotifyCanvasAuthScreen(
            onNavigateUp = { state.showSpotifyCanvasAuth.value = false }
        )
    }

    // At the root, like the source editor and for the same reason: the
    // ceremony is a full-window scrim, and it has to sit over the tab bar
    // and the mini player rather than under them — and outlive a tab
    // change, so a spin is never cut in half and started again. It is also
    // where the card is wired to the app's own ways to play.
    LuckHost(
        controller = v.luck,
        nowPlayingId = v.player.song?.videoId, haze = v.hazeState,
        playRadio = v.playRadio,
        playList = { songs, index, source -> v.playFrom(songs, index, source) },
        playBook = v.playAudiobook,
        openAlbum = { browseId, title, subtitle, artworkUrl ->
            v.viewModel.openDetail(browseId, title, subtitle, artworkUrl, BrowseType.ALBUM)
        },
        openBooks = { v.navigator.push(AppRoute.Audiobooks) },
    )

    state.discordDialog.value?.let { which ->
        DiscordDialogHost(
            which = which,
            hazeState = v.hazeState,
            onDismiss = { state.discordDialog.value = null },
        )
    }

    // At the root with the source editor, and for the same two reasons: it
    // is a haze card that has to sample the backdrop it is *not* inside,
    // and a full-window scrim that has to be full-window.
    if (state.editingPartyServer.value) {
        PartyServerEditor(
            hazeState = v.hazeState,
            onDismiss = { state.editingPartyServer.value = false },
        )
    }

    if (state.editingSignatureApi.value) {
        SignatureApiEditor(
            hazeState = v.hazeState,
            onDismiss = { state.editingSignatureApi.value = false },
        )
    }

    state.editingSource.value?.let { config ->
        SourceEditorAlert(
            hazeState = v.hazeState,
            config = config,
            onDismiss = { state.editingSource.value = null },
            onSaved = { state.editingSource.value = null },
            onDelete = {
                SourceRegistry.remove(config.id)
                state.editingSource.value = null
            },
            scope = v.scope,
        )
    }

    if (state.showProxyEditor.value) {
        GlobalProxyEditorAlert(
            hazeState = v.hazeState,
            onDismiss = { state.showProxyEditor.value = false },
        )
    }

    state.editingSourceProxy.value?.let { config ->
        SourceProxyEditorAlert(
            hazeState = v.hazeState,
            config = config,
            onDismiss = { state.editingSourceProxy.value = null },
            onSaved = { state.editingSourceProxy.value = null },
        )
    }

    state.choosingSourceQuality.value?.let { config ->
        ChoiceAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.audio_quality),
            message = null,
            options = config.qualityOptions,
            selected = config.activeQuality,
            label = { it?.label.orEmpty() },
            onSelect = { option ->
                // Off the stored config, not the one this list opened with:
                // a probe may have refreshed it since.
                SourceRegistry.config(config.id)?.let {
                    SourceRegistry.update(it.copy(pickedQuality = option?.value))
                }
                state.choosingSourceQuality.value = null
            },
            onDismiss = { state.choosingSourceQuality.value = null },
        )
    }

    if (state.confirmJioSaavn.value) {
        ConfirmationAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.enable_jiosaavn),
            description = stringResource(R.string.jiosaavn_mismatch_warning),
            confirmLabel = stringResource(R.string.enable_anyway),
            onConfirm = {
                SourceRegistry.configs.value
                    .firstOrNull { it.kind == SourceKind.JIOSAAVN }
                    ?.let { SourceRegistry.setEnabled(it.id, true) }
                state.confirmJioSaavn.value = false
            },
            onDismiss = { state.confirmJioSaavn.value = false },
        )
    }

    state.confirmBitPerfect.value?.let { mode ->
        ConfirmationAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.bit_perfect_confirm_title),
            description = stringResource(R.string.bit_perfect_confirm_message),
            confirmLabel = stringResource(R.string.enable),
            onConfirm = {
                AppSettings.setBitPerfectMode(mode)
                state.confirmBitPerfect.value = null
            },
            onDismiss = { state.confirmBitPerfect.value = null },
        )
    }

    // Google Drive backup's questions; see DriveBackupAlertsHost.
    DriveBackupAlertsHost(
        alerts = v.driveAlerts,
        hazeState = v.hazeState,
        // Back to the backup page, where the bar shows the restore running.
        onRestoreStarted = { if (v.navigator.visibleRoute() == AppRoute.DriveDevices) v.navigator.pop() },
    )

    if (state.confirmFixedVolume.value) {
        ConfirmationAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.usb_allow_fixed_volume_confirm_title),
            description = stringResource(R.string.usb_allow_fixed_volume_confirm_message),
            confirmLabel = stringResource(R.string.enable),
            onConfirm = {
                AppSettings.setUsbAllowFixedVolume(true)
                state.confirmFixedVolume.value = false
            },
            onDismiss = { state.confirmFixedVolume.value = false },
        )
    }

    // The Downloads page's way out of a record that could not be read. Asked
    // here rather than on the page: starting a new list hands the downloads the
    // old record named to the next sweep, and the answer to a question about
    // the whole page belongs over it, not in its list.
    if (state.confirmStartNewDownloadList.value) {
        ConfirmationAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.downloads_record_new_list_title),
            description = stringResource(R.string.downloads_record_new_list_message),
            confirmLabel = stringResource(R.string.downloads_record_new_list),
            onConfirm = {
                state.confirmStartNewDownloadList.value = false
                v.viewModel.startNewDownloadList()
            },
            onDismiss = { state.confirmStartNewDownloadList.value = false },
        )
    }

    // Over the page and its frosted bars, under nothing but the alerts.
    DacVolumeHud(v.hazeState)

    state.blockedAddonSong.value?.let { song ->
        AddonBlockedAlert(
            hazeState = v.hazeState,
            song = song,
            onDismiss = { state.blockedAddonSong.value = null },
        )
    }

    state.addonLeftOutOfDownload.value?.let { (addon, why) ->
        InfoAlert(
            hazeState = v.hazeState,
            title = stringResource(R.string.download_addon_left_out_title, addon),
            description = when (why) {
                SourceRegistry.DownloadExclusion.DOWNLOADS_NOT_ALLOWED ->
                    stringResource(R.string.download_addon_not_allowed, addon)
                SourceRegistry.DownloadExclusion.NEEDS_LOSSLESS_OUTPUT ->
                    stringResource(R.string.download_addon_needs_lossless_output, addon)
            },
            onDismiss = { state.addonLeftOutOfDownload.value = null },
            // A download can be asked for from the player or from either
            // menu, and each is a window of its own over this one. Drawn
            // here, the alert opened behind whichever it was.
            inOwnWindow = v.playerRaised || state.songActions.value != null || state.browseActions.value != null,
        )
    }

}
