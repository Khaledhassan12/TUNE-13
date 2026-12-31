package khaled.hassan.tune13.ui.player

import khaled.hassan.tune13.wear.WearBridge
import khaled.hassan.tune13.connect.LanConnect
import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import khaled.hassan.tune13.data.canvas.CanvasArtwork
import khaled.hassan.tune13.data.canvas.CanvasRepository
import khaled.hassan.tune13.data.listentogether.ListenTogether
import khaled.hassan.tune13.data.lyrics.LyricLine
import khaled.hassan.tune13.data.lyrics.LyricsTranslation
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.data.settings.LastPlayerScreen
import khaled.hassan.tune13.playback.MusicOnlyPlayback
import khaled.hassan.tune13.playback.AudioOutputStatus
import khaled.hassan.tune13.playback.AudioRouting
import khaled.hassan.tune13.playback.AutoMixVisualFeed
import khaled.hassan.tune13.playback.audio.bitperfect.BitPerfectOutput
import khaled.hassan.tune13.playback.audio.bitperfect.DacVolume
import khaled.hassan.tune13.playback.cast.CastController
import khaled.hassan.tune13.playback.dlna.DlnaOutput
import khaled.hassan.tune13.ui.components.backdrop.backdrops.SnapshotBackdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.snapshotBackdropSource
import khaled.hassan.tune13.ui.components.isGlassSupported
import khaled.hassan.tune13.ui.components.menuBackdropFrost
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The phone's answers to [PlayerHost]: AppSettings, the Media3 Canvas decoder,
 * AudioRouting and the music stream's volume, the party, and the lyric
 * translation endpoint — each exactly what the player read directly before it
 * moved into the shared module.
 */
class AndroidPlayerHost(context: Context) : PlayerHost {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())

    override val autoMixVisualState get() = AutoMixVisualFeed.state

    override fun onAutoMixScrubIntent() = AutoMixVisualFeed.cancel()

    @Composable
    override fun autoMixIncomingReveal(
        eased: () -> Float,
        reducedMotion: () -> Boolean,
        generation: Long,
        blur: Boolean,
    ): Modifier = androidAutoMixIncomingReveal(eased, reducedMotion, generation, blur)

    override val supportsAutoMixCanvas: Boolean get() = true


    override val settings: PlayerSettingsSource = object : PlayerSettingsSource {
        override val animatedCanvas get() = AppSettings.animatedCanvas
        override val disableArtistVideo get() = AppSettings.disableArtistVideo
        override val audioQualityCellular get() = AppSettings.audioQualityCellular
        override val audioQualityWifi get() = AppSettings.audioQualityWifi
        override val canvasOverCellular get() = AppSettings.canvasOverCellular
        override val fullBleedArtwork get() = AppSettings.fullBleedArtwork
        override val portraitCoverArt get() = AppSettings.portraitCoverArt
        override val showTotalDuration get() = AppSettings.showTotalDuration
        override val hideSongStatus get() = AppSettings.hideSongStatus
        override val hideLyricsPreview get() = AppSettings.hideLyricsPreview
        override val showQueueHistory get() = AppSettings.showQueueHistory
        override val hideVolumeBar get() = AppSettings.hideVolumeBar
        override val hidePlayerHandle get() = AppSettings.hidePlayerHandle
        override val hideStatusBar get() = AppSettings.hideStatusBarInPlayer
        override val lastPlayerScreen get() = AppSettings.lastPlayerScreen
        override val playerTheme get() = AppSettings.playerTheme
        override val lyricsBlur get() = AppSettings.lyricsBlur
        override val lyricsOffsetMs get() = AppSettings.lyricsOffsetMs
        override val lyricsSourceOrder get() = AppSettings.lyricsSourceOrder
        override val meteredConnection get() = AppSettings.meteredConnection
        override val streamCeilingOverride get() = AppSettings.streamCeilingOverride
        override val preferUsbDac get() = AppSettings.preferUsbDac
        override val disableSpotifyCanvas get() = AppSettings.disableSpotifyCanvas
        override val prioritizeSpotifyCanvas get() = AppSettings.effectivePrioritizeSpotifyCanvas
        override val reduceAnimation get() = AppSettings.reduceAnimation
        override val liveBackground get() = AppSettings.liveBackground
        override val reduceDynamicBlur get() = AppSettings.reduceDynamicBlur
        override val disableBlendEffects get() = AppSettings.disableBlendEffects
        override val showNerdStats get() = AppSettings.showNerdStats
        override val showBestPart get() = AppSettings.showBestPart
        override val showListenTogetherButton get() = AppSettings.showListenTogetherButton
        override val smartAnalysis get() = AppSettings.smartAnalysis
        override val automixDetail get() = AppSettings.automixDetail
        override val automixCooling get() = AppSettings.automixCooling
        override val smartFadeEnabled get() = AppSettings.smartFadeEnabled
        override val autoMixArtwork get() = AppSettings.autoMixArtwork
        override val smartMixInProgress get() = AppSettings.smartMixInProgress
        override val smartMixBlend get() = AppSettings.smartMixBlend
        override val smartMixView get() = AppSettings.smartMixView
        override val smartMixProgress get() = AppSettings.smartMixProgress
        override val smartMixPreview get() = AppSettings.smartMixPreview
        override val smartTransitionWindow get() = AppSettings.smartTransitionWindow
        override val spotifyCanvasAutoHide get() = AppSettings.effectiveSpotifyCanvasAutoHide
        override val syncedLyrics get() = AppSettings.syncedLyrics
        override val translationLanguage get() = AppSettings.translationLanguage
        override val versionAlignmentInProgress get() = AppSettings.versionAlignmentInProgress

        override fun setLastPlayerScreen(value: LastPlayerScreen) = AppSettings.setLastPlayerScreen(value)
        override fun setLyricsOffsetMs(value: Int) = AppSettings.setLyricsOffsetMs(value)
        override val karaokeFeature get() = AppSettings.karaokeFeature
        override val karaokeEnabled get() = AppSettings.karaokeEnabled
        override val karaokeMix get() = AppSettings.karaokeMix
        override val karaokeStatus get() = AppSettings.karaokeStatus
        override val karaokeUnsupported get() = khaled.hassan.tune13.playback.karaoke.KaraokeDevice.unsupported
        override val karaokeVocalsOnly get() = khaled.hassan.tune13.playback.karaoke.KaraokeDevice.vocalsOnly
        override fun setKaraokeEnabled(on: Boolean) {
            // A phone that can't run it never switches it on; the button says why instead.
            AppSettings.karaokeEnabled.value = on && AppSettings.karaokeFeature.value &&
                !khaled.hassan.tune13.playback.karaoke.KaraokeDevice.unsupported.value
        }
        override fun setKaraokeLevel(stem: khaled.hassan.tune13.ui.player.KaraokeStem, value: Float) =
            AppSettings.setKaraokeLevel(stem, value)
        override fun setMixViewOpen(open: Boolean) {
            AppSettings.mixViewOpen.value = open
        }
    }

    override fun cachedCanvas(song: Song): CanvasArtwork? = CanvasRepository.cached(song)

    override suspend fun canvasFor(song: Song): CanvasArtwork? = CanvasRepository.canvasFor(song)

    override suspend fun bestPartMs(song: Song): Long? =
        khaled.hassan.tune13.ui.replay.year.BestParts.startFor(app, song)
            .takeIf { it.source != khaled.hassan.tune13.ui.replay.year.BestPartStart.Source.FALLBACK }
            ?.startMs

    @Composable
    override fun CanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) = AndroidCanvasVideo(spec, modifier)

    override val musicVideoSupported: Boolean get() = true

    @Composable
    override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) =
        AndroidMusicVideo(videoId, fit, onRenderedChanged, modifier)

    override fun showsMusicVideoPicture(videoId: String): Boolean = MusicOnlyPlayback.showsPicture(videoId)

    override val musicVideoAspect: StateFlow<Float> get() = MusicVideoEngine.aspect

    override val musicVideoQuality: StateFlow<MusicVideoQualityUi> get() = MusicVideoEngine.quality

    override fun setMusicVideoQuality(height: Int?) = MusicVideoEngine.setQuality(height)

    @Composable
    override fun rememberRemoteArtworkUrl(song: Song?): String? =
        khaled.hassan.tune13.ui.components.rememberRemoteArtworkUrl(song)

    // Lazy, all three: the player is not the first thing the process does, and
    // none of these objects should be woken for a launch that never opens it.
    override val volume: SystemVolume by lazy { CastAwareVolume(MusicStreamVolume(app), scope) }

    @Composable
    override fun rememberAudioOutputs(): List<AudioOutputDevice> {
        val outputs = rememberAndroidAudioOutputs()
        val cast by CastController.state.collectAsStateWithLifecycle()
        val watch by WearBridge.watchOutput.collectAsStateWithLifecycle()
        val pc by LanConnect.speakerPeer.collectAsStateWithLifecycle()
        val dlna by DlnaOutput.state.collectAsStateWithLifecycle()
        // While a receiver is the speaker no output of this phone is the one
        // playing, so none of them is lit; the Cast, watch, PC or network
        // speaker row is.
        return if (cast.casting || watch.active || pc != null || dlna.active) {
            outputs.withNothingActive()
        } else {
            outputs
        }
    }

    @Composable
    override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = rememberAndroidOutputPicker(onOpen)

    override fun selectAudioOutput(id: Int?) {
        // Picking an output of this phone is picking this phone: the receiver
        // is let go of, and the music carries on here if it was playing.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = true)
        AudioRouting.select(id)
        WearBridge.leaveWatchOutput()
        LanConnect.leavePeer(resumeHere = true)
        DlnaOutput.leave(resumeHere = true)
    }

    override val connectOutputs: StateFlow<List<ConnectOutputUi>> by lazy {
        combine(LanConnect.peers, LanConnect.speakerPeer) { peers, speaker ->
            peers.map { peer ->
                ConnectOutputUi(
                    id = peer.id,
                    name = peer.name,
                    form = peer.form,
                    active = peer.id == speaker,
                    playing = peer.state?.takeIf { it.active && it.playing && peer.id != speaker }?.track?.title,
                )
            }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    }

    override fun selectConnectOutput(id: String) {
        // One speaker at a time, as with the watch and the network speakers.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        WearBridge.leaveWatchOutput()
        DlnaOutput.leave(resumeHere = false)
        LanConnect.selectPeer(id)
    }

    override val networkSpeakers: StateFlow<List<NetworkSpeakerUi>> by lazy {
        DlnaOutput.state
            .map { state ->
                state.devices.map { NetworkSpeakerUi(id = it.id, name = it.name, active = it.id == state.activeId) }
            }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())
    }

    override fun refreshNetworkSpeakers() = DlnaOutput.refresh()

    override fun selectNetworkSpeaker(id: String) {
        // One speaker at a time: a Cast receiver lets go quietly, the PC and
        // the watch hand the music back to the phone, and the renderer picks
        // the queue up from there.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        LanConnect.leavePeer(resumeHere = false)
        WearBridge.leaveWatchOutput()
        DlnaOutput.select(id)
    }

    override val watchOutput: StateFlow<WatchOutputUi> by lazy {
        WearBridge.watchOutput
            .map { WatchOutputUi(available = it.available, name = it.name, active = it.active) }
            .stateIn(scope, SharingStarted.Eagerly, WatchOutputUi())
    }

    override fun refreshWatchOutput() = WearBridge.refreshWatchOutput(app)

    override fun selectWatchOutput() {
        // One speaker at a time: a receiver lets go first, quietly, and the
        // watch picks the queue up from where the phone's player is.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        LanConnect.leavePeer(resumeHere = false)
        DlnaOutput.leave(resumeHere = false)
        WearBridge.selectWatchOutput()
    }

    override val outputFormat: StateFlow<OutputFormatUi> by lazy {
        combine(AudioOutputStatus.current, BitPerfectOutput.status) { status, bitPerfect ->
            status.toOutputFormat(bitPerfect)
        }.stateIn(
            scope,
            SharingStarted.Eagerly,
            AudioOutputStatus.current.value.toOutputFormat(BitPerfectOutput.status.value),
        )
    }

    override val party: StateFlow<PartyUi> by lazy {
        ListenTogether.state
            .map { it.toPartyUi() }
            .stateIn(scope, SharingStarted.Eagerly, ListenTogether.state.value.toPartyUi())
    }

    override suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult =
        when (val result = LyricsTranslation.translate(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.Result.Translated -> LyricsTranslationResult.Translated(result.lines)
            is LyricsTranslation.Result.SameLanguage -> LyricsTranslationResult.SameLanguage(result.language)
            LyricsTranslation.Result.Unavailable -> LyricsTranslationResult.Unavailable
        }

    override suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult =
        when (val result = LyricsTranslation.romanize(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.RomanizationResult.Romanized -> LyricsRomanizationResult.Romanized(result.lines)
            LyricsTranslation.RomanizationResult.AlreadyRomanized -> LyricsRomanizationResult.AlreadyRomanized
            LyricsTranslation.RomanizationResult.Unavailable -> LyricsRomanizationResult.Unavailable
        }

    override fun showMessage(message: String) {
        main.post { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
    }

    override val castState: StateFlow<CastUi> by lazy {
        CastController.ensureStarted(app)
        CastController.state
            .map { CastUi(supported = it.supported, connectedName = it.connectedName, connecting = it.connecting) }
            .stateIn(scope, SharingStarted.Eagerly, CastUi())
    }

    @Composable
    override fun CastDialog(hazeState: HazeState, onDismiss: () -> Unit) =
        khaled.hassan.tune13.ui.components.CastDialog(hazeState = hazeState, onDismiss = onDismiss)

    @Composable
    override fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit) =
        khaled.hassan.tune13.ui.components.AudioPipelineDialog(
            hazeState = hazeState,
            onDismiss = onDismiss,
            isPlaying = isPlaying,
        )

    // The ⋯ menu's own material: a still of the player, blurred under each
    // panel exactly as [menuBackdropFrost] blurs it under the menu. Below
    // Android 12 there is no RenderEffect to blur it with.
    @Composable
    override fun rememberPlayerFrost(): PlayerFrost? {
        if (!isGlassSupported()) return null
        val backdrop = rememberSnapshotBackdrop()
        return remember(backdrop) { BackdropPlayerFrost(backdrop) }
    }

    // The phone is the platform that can turn picked lyrics into a picture: a
    // bitmap, a canvas, the gallery and the chooser are all Android's here. The
    // desktop has no answer to it, so it never sees the pick mode at all.
    override val lyricsShareAvailable: Boolean get() = true

    @Composable
    override fun LyricsShareSheet(
        hazeState: HazeState,
        request: LyricsShareRequest,
        onDismiss: () -> Unit,
    ) = AndroidLyricsShareSheet(hazeState = hazeState, request = request, onDismiss = onDismiss)
}

/**
 * The output's format line, and whether the track is reaching the DAC
 * bit-perfect. On the exclusive output the format is the one written to
 * the DAC, not the ordinary AudioTrack's, which is idle meanwhile.
 */
private fun AudioOutputStatus.Snapshot.toOutputFormat(bitPerfect: BitPerfectOutput.Status): OutputFormatUi {
    val encoding = if (bitPerfect.active) "${bitPerfect.outputBits}-bit PCM" else AudioOutputStatus.encodingLabel(this)
    val rate = (if (bitPerfect.active) bitPerfect.sampleRateHz else actualSampleRateHz)?.takeIf { it > 0 }
    val format = if (rate == null) {
        encoding
    } else {
        "$encoding · ${"%.1f".format(Locale.ROOT, rate / 1000f).removeSuffix(".0")} kHz"
    }
    val dacLimited = bitPerfect.active && bitPerfect.dacLimited
    return OutputFormatUi(
        summary = if (dacLimited) "$format · DAC max" else format,
        bitPerfect = bitPerfect.active && bitPerfect.exact,
        dacLimited = dacLimited,
    )
}

private fun ListenTogether.State.toPartyUi() = PartyUi(
    inParty = inParty,
    controlsLocked = controlsLocked,
    members = members,
    you = you,
    code = code,
)

/**
 * The volume bar's level: the receiver's while the music is on one, the DAC's
 * own while direct USB output drives it, the music stream's otherwise. The two are different numbers on different devices, and
 * the bar must never show one while moving the other.
 */
private class CastAwareVolume(
    private val system: SystemVolume,
    scope: CoroutineScope,
) : SystemVolume {
    override val level: StateFlow<Float> = combine(
        system.level,
        CastController.volume,
        CastController.state.map { it.casting },
        WearBridge.watchOutput,
        DacVolume.level,
        LanConnect.speakerVolume,
        DlnaOutput.state,
    ) { values ->
        val phone = values[0] as Float
        val receiver = values[1] as Float
        val casting = values[2] as Boolean
        val watch = values[3] as khaled.hassan.tune13.wear.WatchOutputState
        val dac = values[4] as Float?
        val pc = values[5] as Float?
        val dlna = values[6] as khaled.hassan.tune13.playback.dlna.DlnaOutputState
        when {
            dlna.active -> dlna.volume
            casting -> receiver
            pc != null -> pc
            watch.active -> watch.volume
            // Direct USB: the music stream no longer reaches the DAC, so its
            // own hardware volume is the only one that means anything.
            dac != null -> dac
            else -> phone
        }
    }
        .stateIn(scope, SharingStarted.Eagerly, system.level.value)

    override fun set(level: Float) {
        when {
            CastController.state.value.casting -> CastController.setVolume(level)
            DlnaOutput.state.value.active -> DlnaOutput.setVolume(level)
            LanConnect.speakerPeer.value != null -> LanConnect.setPeerVolume(level)
            WearBridge.watchOutput.value.active -> WearBridge.setWatchVolume(level)
            DacVolume.level.value != null -> DacVolume.set(level)
            else -> system.set(level)
        }
    }

    override fun refresh() = system.refresh()
}

/**
 * The music stream's volume. Hardware keys and the system panel change it
 * behind the app's back, so Settings is watched and the level follows.
 */
private class MusicStreamVolume(private val context: Context) : SystemVolume {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val _level = MutableStateFlow(read())
    override val level: StateFlow<Float> = _level.asStateFlow()

    /**
     * Held in a field rather than created inline at registration: an observer
     * registered with an anonymous object can never be taken off again, and
     * the next change to how the host is built (a second install, a test host,
     * a per-activity host) would leave one more of them on this process's
     * ContentResolver, holding its context and its flow alive.
     */
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    init {
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
    }

    /**
     * Nothing calls this today: the host is a process-lifetime singleton, so
     * one registration is the correct lifetime for it. It exists so that the
     * lifetime stays explicit when the host stops being one.
     */
    fun close() {
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
    }

    private fun max(): Int = manager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15

    private fun read(): Float =
        (manager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / max()

    override fun set(level: Float) {
        manager?.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max()).roundToInt(), 0)
    }

    override fun refresh() {
        _level.value = read()
    }
}

/**
 * The same rows with nothing lit, for the time a receiver or another device is
 * the speaker: no output of this phone is the one playing then.
 *
 * A function rather than a `map` in the composable above because the receiver is
 * a List and lint's FlowOperatorInvokedInComposition reads a bare `map {` inside
 * composition as a Flow operator, whatever the type says. Naming it says what it
 * is for either way.
 */
private fun List<AudioOutputDevice>.withNothingActive(): List<AudioOutputDevice> =
    map { it.copy(isActive = false) }

private class BackdropPlayerFrost(private val backdrop: SnapshotBackdrop) : PlayerFrost {
    @Composable
    override fun Modifier.frostSource(): Modifier = snapshotBackdropSource(backdrop)

    override fun capture() = backdrop.capture()

    override fun release() = backdrop.release()

    override fun Modifier.frostPanel(shape: Shape, fill: Color): Modifier = menuBackdropFrost(backdrop, shape, fill)
}
