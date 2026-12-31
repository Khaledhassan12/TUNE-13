package khaled.hassan.tune13.playback.karaoke


import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import android.util.Log
import khaled.hassan.tune13.playback.AudioCache
import khaled.hassan.tune13.playback.smart.AudioDecoder
import khaled.hassan.tune13.playback.smart.AutomixModels
import khaled.hassan.tune13.playback.smart.LocalAudioSource
import khaled.hassan.tune13.playback.smart.MelSpectrogram
import khaled.hassan.tune13.playback.smart.VocalSpectrogram
import khaled.hassan.tune13.playback.smart.VocalTracker
import khaled.hassan.tune13.playback.karaoke.TrackMasks.Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * [TrackMasks] for the playing track and the next one, their stems worked out on one
 * background thread while Karaoke is on: by the stem separator, or on a phone too slow
 * for it by open-unmix's vocal mask ([KaraokeDevice.engine], [vocalStems]).
 *
 * Read from the very copy the player is reading: the cached rendition its URI resolves to,
 * or the local file. Automix may measure a lighter sibling rendition, but a mask is only any
 * use lined up sample for sample with the audio it is applied to, and another encode (let
 * alone another cut) is not that. Only bytes already on disk are read; a window the player
 * hasn't downloaded yet waits for it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class KaraokeMasks(context: Context) {
    data class Item(val id: String, val uri: Uri, val durationSeconds: Double)

    private val resolver = context.applicationContext.contentResolver
    private val separator = StemSeparator(
        modelPath = { AutomixModels.path(AutomixModels.STEMS) },
        threads = { KaraokeDevice.stemThreads },
    )
    // One thread: a whole 22 s window ran in ~0.3 s on it, so a 7.8 s one is nothing.
    private val vocals = VocalTracker(
        modelPath = { AutomixModels.path(AutomixModels.VOCALS) },
        inferenceThreads = { 1 },
    )
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var order: List<Pair<String, TrackMasks>> = emptyList()
    private var job: Job? = null

    /** When each track first answered NotYet, so a wait that never ends becomes a failure. */
    private val waits = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Playback is paused: the model's memory has been given back and the work waits for [resume]. */
    @Volatile private var paused = false

    /** True while Karaoke's model is still downloading. */
    @Volatile var awaitingModel = false
        private set

    /** Masks for [current] and [next], current worked first; any other track's are let go. */
    @Synchronized
    fun follow(current: Item?, next: Item?): Pair<TrackMasks?, TrackMasks?> {
        val held = order.toMap()
        order = listOfNotNull(current, next).distinctBy { it.id }.map { item ->
            item.id to (held[item.id] ?: TrackMasks { index -> window(item, index) })
        }
        start()
        val byId = order.toMap()
        return current?.let { byId[it.id] } to next?.let { byId[it.id] }
    }

    /** Works the masks ahead of the playhead until there is nothing left to do. */
    @Synchronized
    private fun start() {
        if (paused || job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                val tracks = synchronized(this@KaraokeMasks) { order.map { it.second } }
                if (tracks.isEmpty()) break
                if (tracks.none { it.step() }) delay(IDLE_MS)
            }
        }
    }

    /**
     * Playback stopped: the model's memory goes now, and the masks already worked out stay, so
     * resuming needs no segment separated again before the cut is right. Nothing here is timed -
     * it is the player's own pause that says so - and the next [resume] or [follow] starts the
     * work again, reopening the session for the same ~1 s the analyzer pays per pass.
     */
    @Synchronized
    fun pause() {
        if (paused) return
        paused = true
        job?.cancel()
        job = null
        // On the same single thread, so it lands after any segment still running.
        scope.launch {
            separator.close()
            vocals.release()
        }
    }

    /** Playback again: the masks pick up where they were, reopening the model if the pause released it. */
    @Synchronized
    fun resume() {
        if (!paused) return
        paused = false
        start()
    }

    /** Karaoke is off: stop working and let every mask go, and the model with its memory. */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        paused = false
        order = emptyList()
        // On the same single thread, so after any segment still running.
        scope.launch {
            separator.close()
            vocals.release()
        }
    }

    /**
     * A wait that is allowed to end. Karaoke used to answer NotYet for as long as a window could
     * not be worked out, which left "Getting the vocals ready" on screen for a whole song with
     * nothing behind it. A song's own bytes get [TRACK_WAIT_MS]; a model still downloading gets
     * [MODEL_WAIT_MS], because it is megabytes over someone's connection.
     */
    private fun notYet(item: Item, waitingOnModel: Boolean): Result {
        val now = android.os.SystemClock.elapsedRealtime()
        val since = waits.putIfAbsent(item.id, now) ?: now
        val limit = if (waitingOnModel) MODEL_WAIT_MS else TRACK_WAIT_MS
        if (now - since <= limit) return Result.NotYet
        waits.remove(item.id)
        Log.w(TAG, "No mask for ${item.id} after ${now - since} ms; this track is unreadable")
        return Result.Failed
    }

    /**
     * A window worked out: this track is no longer waiting on anything, and the wait it did have is
     * logged once. That line is how [TRACK_WAIT_MS] gets set from real phones rather than from a
     * guess: "First mask for <id> after N ms of waiting", once per track, for a song that waited.
     */
    private fun ready(item: Item, window: TrackMasks.Window): Result {
        waits.remove(item.id)?.let { since ->
            Log.i(TAG, "First mask for ${item.id} after ${android.os.SystemClock.elapsedRealtime() - since} ms of waiting")
        }
        return Result.Ready(window)
    }

    /** A reason this track will not produce a mask, said once and given up on. */
    private fun fail(item: Item, why: String): Result {
        waits.remove(item.id)
        Log.w(TAG, "Karaoke cannot read ${item.id}: $why")
        return Result.Failed
    }

    private fun window(item: Item, index: Int): Result {
        val start = index * TrackMasks.STEP_SECONDS
        if (item.durationSeconds > 0 && start >= item.durationSeconds) return Result.PastEnd
        val engine = KaraokeDevice.engine.value
        if (engine == KaraokeDevice.Engine.Vocals) {
            // Moved off the stems mid-song: their ~0.85 GB goes now, not at stop().
            separator.close()
            if (!VocalSpectrogram.available) {
                KaraokeDevice.markUnsupported()
                return Result.Failed
            }
        }
        val model = if (engine == KaraokeDevice.Engine.Stems) AutomixModels.STEMS else AutomixModels.VOCALS
        if (!AutomixModels.isReady(model)) {
            // Forced, so a recent failure doesn't hold it back.
            awaitingModel = true
            AutomixModels.downloadKaraoke()
            if (AutomixModels.state.value is AutomixModels.State.Failed) return fail(item, "the Karaoke model failed to download")
            return notYet(item, waitingOnModel = true)
        }
        awaitingModel = false
        // No rendition under this uri's cache key will never appear: waiting on it is the one
        // wait that cannot end, so the track is reported unreadable instead.
        val copy = copyOf(item.uri) ?: return fail(item, "no cached rendition for this song")
        val began = System.currentTimeMillis()
        val end = start + WINDOW_SECONDS
        val decoded = copy.open()?.use { AudioDecoder.decodeRegionStereo(it, start, end) }
            // A whole copy that won't decode here: past its end, unless it's the first window.
            ?: return if (!copy.complete) notYet(item, waitingOnModel = false) else if (index > 0) Result.PastEnd else Result.Failed
        val (pcm, realStart) = decoded
        val decodedAt = System.currentTimeMillis() // TEMP-TIMING
        val left = MelSpectrogram.resample(pcm.left, pcm.sampleRate, TrackMasks.MODEL_RATE) ?: return Result.Failed
        val right = MelSpectrogram.resample(pcm.right, pcm.sampleRate, TrackMasks.MODEL_RATE) ?: return Result.Failed
        Log.i(TAG, "TEMP-TIMING decode ${decodedAt - began} ms, resample ${System.currentTimeMillis() - decodedAt} ms at ${pcm.sampleRate}")
        val wanted = ((minOf(end, item.durationSeconds.takeIf { it > 0 } ?: end) - realStart) *
            TrackMasks.MODEL_RATE).toInt()
        // Short of what was asked for with more still to download: the rest isn't on disk yet.
        if (!copy.complete && left.size < wanted * 0.98) return notYet(item, waitingOnModel = false)
        val samples = minOf(left.size, StemSeparator.SEGMENT_SAMPLES)
        if (samples == 0) return if (index > 0) Result.PastEnd else Result.Failed
        val frames = (samples - 1) / StemSeparator.HOP + 1
        if (engine == KaraokeDevice.Engine.Vocals) {
            val mask = vocals.mask(left.copyOf(samples), right.copyOf(samples), TrackMasks.MODEL_RATE)
                ?: return Result.Failed.also { Log.w(TAG, "No vocal mask for ${item.id} window $index") }
            return ready(item, TrackMasks.Window(realStart, vocalStems(mask, frames)))
        }
        val prepared = System.currentTimeMillis() - began
        val result = separator.separate(left.copyOf(samples), right.copyOf(samples))
            ?: return Result.Failed.also { Log.w(TAG, "No stems for ${item.id} window $index") }
        // The first full windows decide whether this phone can keep up (KaraokeDevice): each
        // takes the playhead TrackMasks.STEP_SECONDS further, and costs its decode as well as
        // the model, but not the session's one-off opening. One that can't loses the stem
        // model and goes on with the vocals alone; this window's stems still play.
        if (samples >= StemSeparator.SEGMENT_SAMPLES * 0.9 &&
            KaraokeDevice.record(TrackMasks.STEP_SECONDS, prepared + result.millis, result.threads) ==
            KaraokeDevice.Verdict.TooSlow
        ) {
            separator.close()
            AutomixModels.deleteStems()
        }
        return ready(item, TrackMasks.Window(realStart, result.stems))
    }

    private class Copy(val complete: Boolean, val open: () -> MediaDataSource?)

    private fun copyOf(uri: Uri): Copy? {
        if (LocalAudioSource.isLocal(uri)) return Copy(complete = true) { LocalAudioSource.open(resolver, uri) }
        val key = AudioCache.cacheKeyOf(uri)
        val rendition = AudioCache.renditionsOf(uri).firstOrNull { it.key == key } ?: return null
        return Copy(rendition.isComplete) { AudioCache.renditionDataSource(uri, rendition) }
    }

    companion object {
        private const val TAG = "KaraokeMasks"
        private const val IDLE_MS = 250L
        /** How long a window may wait on the song's own bytes before the track is given up on. */
        private const val TRACK_WAIT_MS = 30_000L
        /** And how long it may wait on a model that is still downloading. */
        private const val MODEL_WAIT_MS = 300_000L
        private const val WINDOW_SECONDS = StemSeparator.SEGMENT_SECONDS
    }
}
