package khaled.hassan.tune13

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import khaled.hassan.tune13.auth.AuthStore
import khaled.hassan.tune13.data.ImageCacheWipe
import khaled.hassan.tune13.data.DebugLog
import khaled.hassan.tune13.data.YouTubeThumbnailFallback
import khaled.hassan.tune13.data.lyrics.LyricsTranslation
import khaled.hassan.tune13.data.Http
import androidx.appcompat.app.AppCompatDelegate
import khaled.hassan.tune13.ui.player.AndroidPlayerHost
import khaled.hassan.tune13.ui.player.PlayerPlatform
import khaled.hassan.tune13.data.canvas.CanvasCache
import khaled.hassan.tune13.data.smb.SmbCoverFetcher
import khaled.hassan.tune13.data.webdav.WebDavCoilAuth
import khaled.hassan.tune13.data.canvas.SpotifyToken
import khaled.hassan.tune13.data.spotify.SpotifyLibrary
import khaled.hassan.tune13.playback.AudioCache
import khaled.hassan.tune13.playback.LastPlayed
import khaled.hassan.tune13.playback.BoundedContextPersistence
import khaled.hassan.tune13.playback.OriginalVersion
import khaled.hassan.tune13.data.innertube.Innertube
import khaled.hassan.tune13.data.innertube.AndroidStreamHooks
import khaled.hassan.tune13.data.listentogether.ListenTogether
import khaled.hassan.tune13.data.scrobbling.LastFM
import khaled.hassan.tune13.data.scrobbling.ScrobbleRetry
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.data.settings.SearchHistory
import khaled.hassan.tune13.data.sources.SourceRegistry
import khaled.hassan.tune13.data.stats.ArtistFacts
import khaled.hassan.tune13.data.stats.ListeningStats
import khaled.hassan.tune13.download.Downloads
import khaled.hassan.tune13.download.PlaylistSync
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

/**
 * How long after launch the download sweep is allowed to run.
 *
 * Long enough that the first screens, their artwork and the media scan the
 * sweep makes are not competing for the same disk; short enough that a session
 * that starts and stays open still sweeps. See the launch in [onCreate].
 */
private const val STARTUP_SWEEP_DELAY_MS = 30_000L

class Tune13Application : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    init {
        // SLF4J (through Ktor) has no provider here and says so on System.err, which
        // R8's Log stripping cannot reach. Only errors from its own setup in a release
        // build. In the constructor, ahead of the content providers that can reach it first.
        if (!BuildConfig.DEBUG) System.setProperty("slf4j.internal.verbosity", "ERROR")
    }

    /** Asked for on first use rather than at launch; see [PlaylistSync.init]. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // Ahead of every other start-up step, because it decides which launcher
        // entry the phone shows: anyone still on a retired BitChord alias is moved
        // to the current default, and a state with no entry at all is repaired.
        // Cheap and idempotent — one PackageManager read on the common path.
        AppIcon.migrateLegacy(this)
        // Before anything else can fail: a crash during start-up is the one we
        // most need to hear about, and the handler has to be in place first.
        // The switch is read live, so the handler is safe to install before the
        // saved settings are: it stays quiet until they say otherwise.
        khaled.hassan.tune13.data.crash.CrashReporter.install(this) {
            AppSettings.crashReportsOn
        }
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, the Canvas decoder, outputs, the party.
        AndroidStreamHooks.installEarly()
        PlayerPlatform.install(AndroidPlayerHost(this))
        khaled.hassan.tune13.ui.AppUi.install(khaled.hassan.tune13.ui.AndroidAppUiHost)
        // The shared data layer (lyrics, the YouTube Music client) logs to
        // logcat on debug builds only, as the app's own DebugLog always has.
        if (BuildConfig.DEBUG) {
            DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        } else {
            // R8 strips android.util.Log from a release build (proguard-rules.pro);
            // this stops Media3 composing the lines it would have handed it.
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            // java.util.logging reaches logcat without android.util.Log, through
            // the handler Android installs on its root logger — the Discord
            // gateway's connection chatter went out that way.
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        // Compose re-votes the window's frame rate from dispatchDraw on every
        // frame (API 35+), and Samsung's View logs each vote together with a
        // stack walk of its caller: measured on an S22, 8,000 lines in two
        // minutes, two stack traces built on the main thread per frame. The app
        // asks for its refresh rate itself (MainActivity.applyPerformanceMode),
        // so those votes buy nothing — and they kept resetting that request.
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        // The Spotify library and import live in the shared module; the tokens are the WebView's.
        SpotifyLibrary.auth = SpotifyLibrary.Auth {
            SpotifyToken.accessToken()?.let { SpotifyLibrary.Tokens(it, SpotifyToken.clientToken()) }
        }
        // The per-app language picker, which YouTube Music's `hl` follows.
        // Full tag (zh-Hant / zh-Hans preserved); Innertube maps to hl/gl.
        Innertube.appLanguage = { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }
        migrateScriptOnlyAppLocale()
        LyricsTranslation.cacheDir = cacheDir
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        // Opened off the main thread, alongside everything below: none of these
        // reads a setting or the session, and between them they are the slowest
        // opens at startup — SourceRegistry's encrypted store most of all.
        // Started only once [AuthStore] exists, because both encrypted stores
        // share one keystore master key and a first launch must not have two
        // threads racing to create it. Joined before onCreate returns, so
        // nothing that runs after startup can see any of them half open — and
        // so one that cannot open does not take the others with it, below.
        //
        // One step at a time, for the reason [StartupSteps] gives: run as one
        // block, a throw anywhere in it ended this thread silently — `join()`
        // below returns normally, the main thread never hears about it — and
        // every step after the failing one stayed uninitialised, to surface
        // later as `UninitializedPropertyAccessException` at the first search
        // or the first play. A component that cannot open is a broken feature
        // and is logged as one; it is not three other features' failure.
        val backgroundInit = thread(name = "startup-init") {
            // The addon token: the second of the two Keystore-backed stores that
            // used to open on the main thread, and needed for one thing only - the
            // first search after a process restart not having to attest the device
            // again. Here rather than above, and after [AuthStore] either way: the
            // encrypted stores share one master key, which [AuthStore] has already
            // created by the time this thread starts, and the join below still puts
            // the token in place before anything after startup can read it.
            StartupSteps.run("addon auth") {
                khaled.hassan.tune13.data.sources.addon.AddonAuth.init(this)
            }
            // The join below is what makes this safe today, and it is the join
            // that the next change to this file removes. AddonAuth's session is
            // read by the first search after a restart; when onCreate stops
            // waiting here, this step needs a readiness gate of its own - the
            // shape ImageCacheWipe has - or that search reads a token that has
            // not been restored yet.
            StartupSteps.run("sources") { SourceRegistry.init(this) }
            // The listener's own feeds: opened here so the audiobooks page and the source that
            // answers for an episode both read a library that is already in memory.
            StartupSteps.run("feeds") { khaled.hassan.tune13.data.feeds.FeedStore.init(this) }
            StartupSteps.run("innertube x") { AndroidStreamHooks.initInnerTubeX(this) }
            // Its own directory: canvas clips are looping video, not audio, and
            // belong in a cache AudioCache's own limit and eviction policy were
            // never sized for. See CanvasCache's doc for why this one exists at
            // all — it is the fix for canvas clips re-fetching the same few
            // seconds of video from the network on every loop.
            StartupSteps.run("canvas cache") { CanvasCache.init(this) }
        }
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        // Which account that cookie actually acts as. Read here rather than on
        // demand so the answer is usually in hand before the first request needs
        // it: a play registered under the wrong account is indistinguishable, to
        // the listener, from one that was never registered at all. Fire and
        // forget — every caller works without it, just less precisely.
        if (restoredSession != null) {
            // After the cookie, never before: setting the cookie clears any
            // channel the last session was acting as, so restoring the choice
            // first would restore it into the value about to be wiped.
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            CoroutineScope(Dispatchers.IO).launch { Innertube.ensureSessionScope() }
        }
        AppSettings.init(this, authStore)
        // Only now is the crash-report switch the listener's rather than the
        // default, so this is the first moment a stored report may be sent.
        khaled.hassan.tune13.data.crash.CrashReporter.sendPending(this)
        // Before the service can be created: whether the last process was playing when it
        // stopped, which is what the next launch resumes from. See [PlaybackRecovery].
        khaled.hassan.tune13.playback.PlaybackRecovery.install(this)
        // Before anything resolves a track: an addon with `checkValidLossless`
        // is gated on this, and the gate reads "no" until it has looked.
        khaled.hassan.tune13.playback.audio.LosslessOutput.init(this)
        // Restores a party this device is still a member of, so a process death
        // mid-session is something the rest of the party never sees. The socket
        // and the clock offset are not restored — both are re-established on
        // the next connect, which is the only way to be sure they are current.
        ListenTogether.init(this)
        // Eight preference files and the song cache's own index, and each of
        // them is a synchronous disk read the moment it is first asked for: the
        // XML is parsed on a loader thread, but the first getter waits for it. Opened
        // one after another on the main thread that is nine waits between
        // process start and the first frame. Opened together on a thread of
        // their own they overlap, and the join below keeps the one thing that
        // mattered: nothing running after startup can see one half open.
        //
        // Ordered as before. After [AppSettings], because Karaoke and Automix
        // each read a switch; before the queue restore, because
        // [OriginalVersion] is read by [Song.toMediaItem].
        val storesInit = thread(name = "startup-stores") {
            // Each step is isolated: a store that throws is logged and the rest
            // still open. Run as one block, a throw anywhere ended this thread
            // quietly and left every later store uninitialised — see
            // [StartupSteps].
            //
            // The durable scrobble queue: it has to be open before the first listen
            // can be accepted, and delivery starts from the flush below.
            StartupSteps.run("scrobble queue") { ScrobbleRetry.install(this) }
            // After AppSettings: fetches Automix's models as soon as Automix is on,
            // rather than waiting for the first song it would mix. Karaoke's verdict on this
            // phone is settled here too, before anything asks which engine it runs on: without
            // this it stays on its default, the vocals alone, and the four stems are never tried.
            StartupSteps.run("karaoke device") {
                khaled.hassan.tune13.playback.karaoke.KaraokeDevice.install(this)
            }
            StartupSteps.run("automix models") {
                khaled.hassan.tune13.playback.smart.AutomixModels.install(this)
            }
            StartupSteps.run("search history") { SearchHistory.init(this) }
            StartupSteps.run("last played") { LastPlayed.init(this) }
            StartupSteps.run("queue snapshot") { BoundedContextPersistence.init(this) }
            StartupSteps.run("party queue stash") {
                khaled.hassan.tune13.playback.PartyPersonalQueueStash.init(this)
            }
            // Which tracks the listener has reverted to YouTube's own upload. Read
            // by [Song.toMediaItem], so it has to be open before the restart
            // snapshot below is turned back into queue items.
            StartupSteps.run("original version") { OriginalVersion.init(this) }
            // One cache directory can only be opened once per process, and
            // PlaybackService shares this one — so it's opened here, not there.
            StartupSteps.run("song cache") { AudioCache.init(this) }
            // The offscreen WebView that mints a Spotify access token from the
            // listener's own session cookie needs a Context, and nothing in the
            // suspend call chain that reaches it (a track's canvas lookup) has
            // one to hand — see SpotifyToken's doc for why.
            StartupSteps.run("spotify token") { SpotifyToken.init(this) }
        }
        // What's already saved to Downloads, and the playlist sync that reads
        // it. Both parsed on their own thread: [Downloads.init] decodes three
        // JSON blobs whose size follows the size of someone's download library,
        // and doing that between process start and the first frame is a cost
        // that only grows with use.
        //
        // Started here rather than in [backgroundInit] because PlaylistSync
        // reads a setting as well as the record, so it has to follow
        // [AppSettings.init] above; joined below, so everything after startup —
        // including the orphan reclamation, which treats the record as its list
        // of live files — still sees a fully loaded one.
        val recordInit = thread(name = "startup-records") {
            Downloads.init(this)
        }
        // The device's own listening record. Opened here rather than in
        // PlaybackService because the Replay page reads it from the UI side and
        // both live in this process — one owner, one directory.
        ListeningStats.init(this)
        // After AppSettings, whose switch decides whether half of it runs.
        ArtistFacts.init(this)
        // A sideloaded update is just a new APK over the old one, so app data —
        // including whatever the old build left in the image cache — survives
        // it untouched. Wipe that on the first launch of a higher versionCode so
        // a format change between builds can't serve stale bytes.
        //
        // The song cache is deliberately *not* wiped here any more. It is the
        // Cached songs folder and what plays offline, and clearing it on every
        // update is what made the whole folder disappear overnight whenever a
        // new build was installed. A build that really does change its keys or
        // its bytes says so through AudioCache's own cache format instead.
        if (AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)) {
            // The memory cache holds nothing yet - this runs before a single cover
            // has been asked for - so it clears here for nothing. The disk cache is
            // a directory of thousands of files, and walking it is the whole cost
            // of this block; it is the first launch of a new version only, and the
            // first frame does not need it done. Off the main thread, then: the
            // journal Coil keeps for it is safe to use from one, and a cover that
            // is served from the old bytes in the meantime is one Coil re-decodes
            // or misses, not one it crashes on.
            SingletonImageLoader.get(this).memoryCache?.clear()
            ImageCacheWipe.begin()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    // Guarded like every other start-up step: a full disk, a
                    // permission or Coil's journal being written elsewhere is a
                    // wipe that did not finish, and the old bytes staying put is
                    // a cache doing less than it could - not the first launch
                    // after an update crashing.
                    StartupSteps.run("image cache wipe") {
                        SingletonImageLoader.get(this@Tune13Application).diskCache?.clear()
                    }
                } finally {
                    // However that ended, Home's prefetch is waiting on it and
                    // must not wait for a wipe that is over.
                    ImageCacheWipe.finish()
                }
            }
        }
        recordInit.join()
        storesInit.join()
        // Deliberately still on the main thread: init registers a lifecycle
        // observer, and Android refuses addObserver off it. The join above is
        // what lets it read a record that is already loaded rather than racing
        // the decode.
        PlaylistSync.init(this)
        // And for the same reason: [DriveBackup.init] registers a
        // ProcessLifecycleOwner observer, and a lifecycle refuses addObserver
        // off the main thread. It was moved onto the startup thread with the
        // rest of the stores, and that is what closed the app on opening in
        // 1.18.12 - the throw happens before the first frame, so the screen
        // stayed black. Only the observer needs the main thread; its prefs read
        // and its schedule are cheap, and its worker still runs off it.
        khaled.hassan.tune13.data.backup.DriveBackup.init(this)
        // Initialize LastFM with saved settings if available
        initLastfm()
        // The public "apps open right now" count; see Presence.
        khaled.hassan.tune13.data.presence.AndroidPresence.install(this)
        backgroundInit.join()
        // Offline packages no record points at are reclaimed away from the
        // startup path: a save interrupted by process death, or a re-download
        // whose directory moved, leaves the whole package — segments, lyrics
        // and cover — with nothing that will ever read it. Deliberately after
        // [Downloads.init] (the record is the reference) and off the joined
        // thread, because deleting files is not something the first frame should
        // wait for, and the age guard means nothing in flight can match.
        CoroutineScope(Dispatchers.IO).launch {
            // Held back rather than started on the first frame. The sweep is
            // garbage collection, and since 1.18.16 it also asks the media
            // provider a question it can only answer by walking the device's
            // whole audio table (see DownloadStore.reclaimAbandonedTransfers),
            // then lists and deletes files. Run at launch it lands in the same
            // seconds as the first screens: the page, its artwork and this
            // sweep all want the disk and the media provider at once, which is
            // what "heavy for the first minute, then it settles" measures.
            // Nothing waits on it - it deletes only what the record does not
            // name, and only after the record has been read and the age guard
            // has cleared anything still in flight - so it keeps its guarantee
            // and moves out of the way. A process that dies before the delay
            // elapses simply sweeps on its next launch.
            delay(STARTUP_SWEEP_DELAY_MS)
            Downloads.reclaimOrphanedPackages(this@Tune13Application)
            Downloads.reclaimOrphanedArtwork(this@Tune13Application)
        }
        // Listens queued before the app was killed go out now rather than
        // waiting for the next play to trigger a flush. Off the joined thread:
        // a service that is slow to answer must not delay the first frame.
        ScrobbleRetry.flushAsync()
    }

    /**
     * Coil's own transport, separate from [Http][khaled.hassan.tune13.data.Http]'s
     * playback-tuned client.
     *
     * Wikimedia (which serves signature art) answers generic clients with
     * HTTP 403 under its User-Agent policy, so every image request carries an
     * identifying agent. Anything else falls through to Coil's own fetchers.
     */
    private val coilHttpClient: OkHttpClient by lazy {
        // Artwork follows the same proxy route as the music it illustrates.
        // The transport client, since WebDAV covers carry their credential
        // per request (WebDavCoilAuth); and a dispatcher of its own, as
        // before, so a screen of artwork never queues audio requests.
        Http.transportClient.newBuilder()
            .dispatcher(okhttp3.Dispatcher())
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "Tune 13/${BuildConfig.VERSION_NAME} (Android; +https://github.com/Khaledhassan12/TUNE-13)",
                        )
                        .build(),
                )
            }
            .build()
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                add(WebDavCoilAuth())
                // A larger YouTube cover than the video has 404s; this
                // falls back to the size every video has. See the class.
                add(YouTubeThumbnailFallback())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, imageCacheHeapShare(context))
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(imageCacheDiskBytes(context))
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing.
            .crossfade(200)
            .allowHardware(!emulatedGpu)
            .build()

    /**
     * How much of the heap the covers may hold, by the device's own memory
     * class rather than by one number for every phone.
     *
     * A fifth of the heap is the right answer on a small phone and a timid one
     * on a large phone. Where the system has handed the app 128MB, a fifth is
     * 25MB and every byte past it is memory the system takes back and then
     * kills the app in the background for — the worst thing that can happen to
     * a listener who left the app to answer a call. So a low-memory device
     * keeps Coil's 20%, and only a device with room holds more of the feed.
     */
    private fun imageCacheHeapShare(context: PlatformContext): Double {
        val memoryClass = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.memoryClass ?: return imageCacheHeapShareFor(DEFAULT_MEMORY_CLASS_MB)
        return imageCacheHeapShareFor(memoryClass)
    }

    /**
     * How much disk the covers may hold.
     *
     * Coil's own default is 2% of free space, which on a phone with a few
     * gigabytes left is a couple of screens of covers and gone by the next
     * launch — the opposite of what a cache is for, since a cover is worth
     * having tomorrow. A fifth of what is free, at least 64MB, at most 512MB,
     * and never more than half of what is actually free, so a phone that is
     * nearly full is not pushed over the edge by its own artwork. This is a
     * ceiling, not a reservation: nothing is written until a cover is fetched.
     */
    private fun imageCacheDiskBytes(context: PlatformContext): Long =
        imageCacheDiskBytesFor(context.cacheDir.usableSpace)

    /**
     * Whether graphics here go through an emulator's GL translator rather than
     * a real GPU driver — see [newImageLoader].
     *
     * On BlueStacks (Android 9) uploading a hardware bitmap aborts the whole
     * process: the renderer turns a cover into a texture, the translator
     * answers GL_INVALID_ENUM, and hwui's own error check kills the app —
     * `glGenTextures error! GL_INVALID_ENUM`, from RenderThread, each time the
     * app came back to the foreground with a 640px cover to decode. Covers in
     * ordinary bitmaps never take that path.
     *
     * Asked of the driver on disk rather than of build properties, because
     * emulators spoof those — BlueStacks reports itself as a Qualcomm Galaxy
     * S22. `libEGL_emulation` is the AOSP emulator's translator, which no
     * phone ships.
     */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    private fun initLastfm() {
        val sessionKey = AppSettings.lastfmSessionKey.value
        if (sessionKey.isBlank()) return
        val endpoint = AppSettings.lastfmEndpoint.value.ifBlank { LastFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.lastfmApiKey.value.trim()
        val secret = AppSettings.lastfmSecret.value.trim()
        if (apiKey.isBlank() || secret.isBlank()) return
        LastFM.configure(
            endpoint = endpoint,
            apiKey = apiKey,
            secret = secret,
            sessionKey = sessionKey,
        )
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}

/** Android's own default when a device will not say how much heap it hands out. */
private const val DEFAULT_MEMORY_CLASS_MB = 128

/**
 * The share of the heap covers may hold on a device of [memoryClassMb].
 *
 * Split out of [imageCacheHeapShare] so the steps can be held to their numbers
 * without a phone of each size in hand. The reasoning is on the caller: a fifth
 * on a small phone is right, a fifth on a large one is timid, and a device the
 * system has given 128MB to is killed in the background if the app keeps more.
 */
internal fun imageCacheHeapShareFor(memoryClassMb: Int): Double = when {
    memoryClassMb >= 512 -> 0.30
    memoryClassMb >= 256 -> 0.25
    else -> 0.20
}

/**
 * How much disk covers may hold when [freeBytes] are free.
 *
 * A fifth of what is free, never below 64MB, never above 512MB, and never more
 * than half of what is actually free - a phone that is nearly full is not
 * pushed over the edge by its own artwork. Split out of [imageCacheDiskBytes]
 * for the same reason as [imageCacheHeapShareFor]: the bounds are the point and
 * they can be checked here.
 */
internal fun imageCacheDiskBytesFor(freeBytes: Long): Long {
    val share = (freeBytes / 5).coerceAtLeast(64L * 1024 * 1024)
    return minOf(share, 512L * 1024 * 1024, freeBytes / 2)
}
