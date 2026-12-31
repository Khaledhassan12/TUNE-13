package khaled.hassan.tune13.playback

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import khaled.hassan.tune13.data.model.QueueTier
import khaled.hassan.tune13.data.model.Song
import kotlin.system.measureNanoTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sin

/**
 * How long a play request takes to become sound, on a device, in numbers.
 *
 * The question this answers is the one a listener asks with their ears: I
 * tapped the track, how long until I hear it? The clock starts where the app
 * hands the track to the player and stops at the first audio frame, so what it
 * measures is the pipeline: container parse, stream read, decoder creation,
 * AudioTrack open, and the buffer the load control insists on before it will
 * start. It deliberately does not include the work before that call — resolving
 * a YouTube stream, building the queue, the Compose tap — which the cold-start
 * and tab-entry slices measure.
 *
 * Two sources, because they behave differently and the difference is the point:
 *
 *  - local: a file on the device. Nothing to fetch, so what is left is decode
 *    and output setup. This is the floor.
 *  - streamed: the same bytes over HTTP from a server with a real round trip in
 *    front of them (see benchmark/tools/serve_audio.py). Nothing is cached
 *    between iterations, so this is the first play of a track that is not on
 *    the phone.
 *
 * Each case runs twice over: a fresh player every iteration, which is the app's
 * first play after the service starts, and one player reused, which is what
 * skipping to the next track costs. The variants at the end move only the load
 * control, to price the buffer the app asks for before it will start.
 *
 * Marks come from Media3's own analytics: READY (enough buffered to play), the
 * decoder being created, the AudioTrack being opened, isPlaying turning true,
 * and the audio position actually advancing — the last of which is the first
 * frame a listener can hear.
 *
 * Results go to a JSON file the workflow reads back, and to logcat. A number
 * from an emulator says which way a change moved, not what a phone feels; run
 * it on a phone before quoting it as the app's speed.
 */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackStartLatencyTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test(timeout = 900_000)
    fun playRequestToFirstAudioFrame() {
        val context = instrumentation.targetContext
        val source = resolveSource(context)
        Log.i(TAG, "source: ${source.label}")

        Log.i(
            TAG,
            "META " + JSONObject()
                .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                .put("sdk", Build.VERSION.SDK_INT)
                .put("source", source.label)
                .put("audio", audioDescription(context)),
        )

        val cases = CASES.map { setup ->
            val uri = if (setup.streamed) source.streamUrl else source.localUri
            runCase(context, setup, uri)
        }

        cases.forEach { result ->
            Log.i(TAG, "case ${result.name}: " + result.samples.joinToString(" ") { it.describe() })
        }

        val report = JSONObject()
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("sdk", Build.VERSION.SDK_INT)
            .put("source", source.label)
            .put("audio", audioDescription(context))
            .put("cases", JSONArray().apply { cases.forEach { put(it.toJson()) } })

        val out = File(context.getExternalFilesDir(null) ?: context.filesDir, RESULT_NAME)
        out.parentFile?.mkdirs()
        out.writeText(report.toString(2))
        Log.i(TAG, "wrote ${out.absolutePath}")
    }

    /**
     * What a tap costs before the player is asked to do anything.
     *
     * [MediaController.playSongs] turns every song in the queue into a media
     * item and hands the lot over in one call, so a tap on the twelfth song of
     * a fifty-song list pays for all fifty before the first note. On the device
     * and not in a JVM test on purpose: the work here is a Bundle of twenty
     * entries and a MediaMetadata per item, and in a unit test both are the
     * mockable stubs, so the cost being measured would not happen at all.
     *
     * The downloaded case is not covered: the test process has no download
     * records, so every item takes the "nothing on disk" path. A library of
     * downloaded tracks adds one stat per track on top of these numbers.
     */
    @Test(timeout = 300_000)
    fun queueMappingCost() {
        for (size in QUEUE_SIZES) {
            val songs = songs(size)
            repeat(5) { songs.map { it.toMediaItem() } }
            val plain = LongArray(9) { measureNanoTime { songs.map { it.toMediaItem() } } }
                .sortedArray()

            // Shuffle builds the canonical context a second time, so this is the
            // same work twice plus the ordering itself.
            QueueShuffle.setEnabled(true)
            repeat(3) { QueueShuffle.startingOrder(songs, size / 2) }
            val shuffled = LongArray(9) { measureNanoTime { QueueShuffle.startingOrder(songs, size / 2) } }
                .sortedArray()
            QueueShuffle.setEnabled(false)

            Log.i(
                TAG,
                "QUEUE " + JSONObject()
                    .put("songs", size)
                    .put("plainP50Ms", plain[4] / 1_000_000.0)
                    .put("plainMinMs", plain[0] / 1_000_000.0)
                    .put("plainMaxMs", plain[8] / 1_000_000.0)
                    .put("shuffleP50Ms", shuffled[4] / 1_000_000.0),
            )
        }
    }

    private fun songs(size: Int): List<Song> = List(size) { index ->
        Song(
            videoId = "map-queue-$index",
            title = "Track $index",
            artist = "Artist $index",
            thumbnailUrl = null,
            durationText = "3:45",
            queueTier = QueueTier.CONTEXT,
        )
    }

    // ── one case ──────────────────────────────────────────────────────────

    private fun runCase(context: Context, setup: CaseSetup, uri: String): CaseResult {
        val samples = mutableListOf<Sample>()
        // The listener writes into whichever marks the current iteration owns,
        // so a reused player needs only one of them attached for its lifetime.
        val recorder = Recorder()
        val shared = if (setup.reusePlayer) {
            createOnMain(context, setup.loadControl()) { it.addAnalyticsListener(recorder.listener()) }
        } else {
            null
        }
        try {
            for (index in 0 until setup.iterations) {
                val marks = Marks()
                recorder.current = marks
                val player = shared ?: createOnMain(context, setup.loadControl()) { fresh ->
                    fresh.addAnalyticsListener(recorder.listener())
                }
                val itemUri = if (setup.streamed) {
                    // A distinct URL per iteration, so no iteration is served
                    // from anything an earlier one left behind.
                    Uri.parse(uri).buildUpon().appendQueryParameter("n", index.toString()).build()
                } else {
                    Uri.parse(uri)
                }
                instrumentation.runOnMainSync {
                    marks.requestedNs = SystemClock.elapsedRealtimeNanos()
                    player.setMediaItem(MediaItem.fromUri(itemUri))
                    player.prepare()
                    player.play()
                }
                marks.awaitHeard()
                val sample = marks.toSample()
                samples.add(sample)
                // Logcat as well as the file: the connected test task
                // uninstalls the app when it finishes, and the uninstall takes
                // the app's external files with it. A line in the log outlives
                // that, and it is what the workflow reads when the file is
                // gone.
                Log.i(TAG, "SAMPLE ${JSONObject().put("case", setup.name).put("sample", sample.toJson())}")
                recorder.current = null

                if (shared == null) {
                    instrumentation.runOnMainSync { player.release() }
                } else {
                    // Paused, not stopped: stopping releases the audio sink,
                    // which would turn this into the cold case. A skip in the
                    // app keeps the sink open and replaces the item, which is
                    // what the next iteration does.
                    instrumentation.runOnMainSync { player.pause() }
                }
            }
        } finally {
            shared?.let { live -> instrumentation.runOnMainSync { live.release() } }
        }
        return CaseResult(setup.name, setup.note, samples)
    }

    private fun createOnMain(
        context: Context,
        loadControl: DefaultLoadControl,
        attach: (ExoPlayer) -> Unit,
    ): ExoPlayer {
        var created: ExoPlayer? = null
        instrumentation.runOnMainSync {
            val base = DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(15_000)
            created = ExoPlayer.Builder(context)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(DefaultDataSource.Factory(context, base)),
                )
                .setLoadControl(loadControl)
                .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
                .build()
                .also(attach)
        }
        return requireNotNull(created)
    }

    // ── what to play ──────────────────────────────────────────────────────

    private class Source(
        val label: String,
        val localUri: String,
        val streamUrl: String,
    )

    /**
     * The stream URL is handed in by the workflow, which runs the server. The
     * local file is fetched from that same server once, at the start, and kept
     * on the device: a file pushed into the app's directory before the run is
     * deleted by the reinstall the connected test task performs, which is how
     * an earlier on-device suite lost its audio. Downloading it here means the
     * local case is the same bytes as the streamed one, decoder included, and
     * nothing outside the test has to survive an install.
     */
    private fun resolveSource(context: Context): Source {
        val args = InstrumentationRegistry.getArguments()
        val streamUrl = args.getString("streamUrl") ?: DEFAULT_STREAM_URL
        val store = context.getExternalFilesDir(null) ?: context.filesDir
        val local = File(store, SAMPLE_NAME)
        if (!local.isFile || local.length() == 0L) {
            download(streamUrl, local)
        }
        val playable = if (local.isFile && local.length() > 0L) {
            local
        } else {
            File(context.cacheDir, GENERATED_NAME).also { generated ->
                if (!generated.isFile || generated.length() == 0L) {
                    generated.writeBytes(toneWav(seconds = 30))
                }
            }
        }
        return Source(
            label = "${playable.name} (${playable.length()} bytes)",
            localUri = "file://${playable.absolutePath}",
            streamUrl = streamUrl,
        )
    }

    /** One fetch of the sample, off the main thread, with a bound on the wait. */
    private fun download(url: String, into: File) {
        val worker = Thread {
            runCatching {
                into.parentFile?.mkdirs()
                val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.inputStream.use { input ->
                    into.outputStream().use { output -> input.copyTo(output) }
                }
                connection.disconnect()
            }.onFailure {
                Log.w(TAG, "could not fetch $url: ${it.message}")
                into.delete()
            }
        }
        worker.start()
        worker.join(30_000)
        if (worker.isAlive) {
            worker.interrupt()
            into.delete()
        }
    }

    /** A WAV the test can make itself, so a failed fetch is a fallback, not a hole. */
    private fun toneWav(seconds: Int, sampleRate: Int = 44_100): ByteArray {
        val frames = sampleRate * seconds
        val dataBytes = frames * 2
        val out = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray())
        out.putInt(36 + dataBytes)
        out.put("WAVE".toByteArray())
        out.put("fmt ".toByteArray())
        out.putInt(16)
        out.putShort(1)
        out.putShort(1)
        out.putInt(sampleRate)
        out.putInt(sampleRate * 2)
        out.putShort(2)
        out.putShort(16)
        out.put("data".toByteArray())
        out.putInt(dataBytes)
        // A quiet tone rather than true silence: some decoders and sinks treat
        // an all-zero buffer as nothing to do.
        for (i in 0 until frames) {
            out.putShort((sin(2.0 * Math.PI * 440.0 * i / sampleRate) * 4_000).toInt().toShort())
        }
        return out.array()
    }

    private fun audioDescription(context: Context): String {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val rate = manager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "?"
        val frames = manager?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "?"
        return "out ${rate}Hz, $frames frames/buffer"
    }

    // ── marks ─────────────────────────────────────────────────────────────

    /** Holds the marks of the iteration in flight; the listener fills it in. */
    private class Recorder {
        @Volatile var current: Marks? = null

        fun listener(): AnalyticsListener = object : AnalyticsListener {
            override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
                val marks = current ?: return
                if (state == Player.STATE_READY && marks.readyNs == 0L) {
                    marks.readyNs = SystemClock.elapsedRealtimeNanos()
                }
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                val marks = current ?: return
                if (marks.decoderNs == 0L) {
                    marks.decoderNs = SystemClock.elapsedRealtimeNanos()
                    marks.decoderName = decoderName
                }
            }

            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig,
            ) {
                val marks = current ?: return
                if (marks.trackNs == 0L) marks.trackNs = SystemClock.elapsedRealtimeNanos()
            }

            override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
                val marks = current ?: return
                if (isPlaying) {
                    if (marks.playingNs == 0L) marks.playingNs = SystemClock.elapsedRealtimeNanos()
                    marks.heard.countDown()
                }
            }

            override fun onAudioPositionAdvancing(
                eventTime: AnalyticsListener.EventTime,
                playoutStartSystemTimeMs: Long,
            ) {
                val marks = current ?: return
                if (marks.advancingNs == 0L) marks.advancingNs = SystemClock.elapsedRealtimeNanos()
                marks.heard.countDown()
            }

            override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
                val marks = current ?: return
                if (marks.error == null) marks.error = error.errorCodeName
                marks.heard.countDown()
            }
        }
    }

    private class Marks {
        @Volatile var requestedNs = 0L
        @Volatile var readyNs = 0L
        @Volatile var decoderNs = 0L
        @Volatile var trackNs = 0L
        @Volatile var playingNs = 0L
        @Volatile var advancingNs = 0L
        @Volatile var decoderName: String? = null
        @Volatile var error: String? = null

        val heard = CountDownLatch(1)

        /** Waits for sound, or for the reason there will be none. */
        fun awaitHeard() {
            if (!heard.await(25, TimeUnit.SECONDS)) {
                error = "no audio within 25s"
                return
            }
            // The position advancing trails isPlaying by a frame or two of the
            // output device; give it room to land before the sample is read.
            val deadline = SystemClock.elapsedRealtimeNanos() + 1_500_000_000L
            while (advancingNs == 0L && error == null && SystemClock.elapsedRealtimeNanos() < deadline) {
                Thread.sleep(10)
            }
        }

        fun toSample(): Sample {
            fun ms(from: Long, to: Long): Long? =
                if (from == 0L || to == 0L || to < from) null else (to - from) / 1_000_000L
            return Sample(
                totalMs = ms(requestedNs, advancingNs ?: playingNs),
                readyMs = ms(requestedNs, readyNs),
                decoderMs = ms(requestedNs, decoderNs),
                trackMs = ms(requestedNs, trackNs),
                playingMs = ms(requestedNs, playingNs),
                advancingMs = ms(requestedNs, advancingNs),
                decoderName = decoderName,
                error = error,
            )
        }
    }

    private class Sample(
        val totalMs: Long?,
        val readyMs: Long?,
        val decoderMs: Long?,
        val trackMs: Long?,
        val playingMs: Long?,
        val advancingMs: Long?,
        val decoderName: String?,
        val error: String?,
    ) {
        fun describe(): String =
            "total=${totalMs ?: "?"} ready=${readyMs ?: "?"} decoder=${decoderMs ?: "?"} " +
                "track=${trackMs ?: "?"} playing=${playingMs ?: "?"} advancing=${advancingMs ?: "?"}" +
                (error?.let { " error=$it" } ?: "")

        fun toJson(): JSONObject = JSONObject()
            .put("totalMs", totalMs ?: JSONObject.NULL)
            .put("readyMs", readyMs ?: JSONObject.NULL)
            .put("decoderMs", decoderMs ?: JSONObject.NULL)
            .put("trackMs", trackMs ?: JSONObject.NULL)
            .put("playingMs", playingMs ?: JSONObject.NULL)
            .put("advancingMs", advancingMs ?: JSONObject.NULL)
            .put("decoder", decoderName ?: JSONObject.NULL)
            .put("error", error ?: JSONObject.NULL)
    }

    private class CaseResult(
        val name: String,
        val note: String,
        val samples: List<Sample>,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("case", name)
            .put("note", note)
            .put("samples", JSONArray().apply { samples.forEach { put(it.toJson()) } })
    }

    private class CaseSetup(
        val name: String,
        val note: String,
        val streamed: Boolean,
        val reusePlayer: Boolean,
        val iterations: Int,
        val loadControl: () -> DefaultLoadControl,
    )

    private companion object {
        const val TAG = "T13AUDIO"
        const val SAMPLE_NAME = "t13-audio-sample.m4a"
        const val GENERATED_NAME = "t13-audio-sample.wav"
        const val RESULT_NAME = "audio-latency.json"

        /** A single track, a short album, a playlist, and a big library queue. */
        val QUEUE_SIZES = intArrayOf(1, 10, 50, 200)
        const val DEFAULT_STREAM_URL = "http://127.0.0.1:8087/t13-audio-sample.m4a"

        val CASES = listOf(
            CaseSetup(
                name = "local/cold",
                note = "file on the device, a new player each time (first play after the service starts)",
                streamed = false,
                reusePlayer = false,
                iterations = 7,
                loadControl = { productionLoadControl() },
            ),
            CaseSetup(
                name = "local/warm",
                note = "file on the device, one player reused (next track)",
                streamed = false,
                reusePlayer = true,
                iterations = 7,
                loadControl = { productionLoadControl() },
            ),
            CaseSetup(
                name = "stream/cold",
                note = "HTTP with a round trip in front, uncached, a new player each time",
                streamed = true,
                reusePlayer = false,
                iterations = 7,
                loadControl = { productionLoadControl() },
            ),
            CaseSetup(
                name = "stream/warm",
                note = "HTTP, one player reused (next track)",
                streamed = true,
                reusePlayer = true,
                iterations = 7,
                loadControl = { productionLoadControl() },
            ),
            CaseSetup(
                name = "stream/cold/stock-buffer",
                note = "HTTP, Media3's stock 2.5s start threshold, for what the app's 500ms buys",
                streamed = true,
                reusePlayer = false,
                iterations = 5,
                loadControl = { stockLoadControl() },
            ),
            CaseSetup(
                name = "stream/cold/fast-buffer",
                note = "HTTP, 250ms start threshold, for what going lower would buy",
                streamed = true,
                reusePlayer = false,
                iterations = 5,
                loadControl = { fastStartLoadControl() },
            ),
        )
    }
}

// ── the load controls, at file scope so the cases can name them ───────────

/**
 * The app's own buffering, as `farBufferingLoadControl` in [PlaybackService]
 * asks for it: the stock minimum, fifteen minutes of ceiling, and half a second
 * in hand before it will start.
 */
private fun productionLoadControl() = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
        15 * 60 * 1000,
        500,
        2_000,
    )
    .setTargetBufferBytes(8 * 1024 * 1024)
    .setBackBuffer(30_000, true)
    .build()

private fun stockLoadControl() = DefaultLoadControl.Builder()
    .setBufferDurationsMs(50_000, 50_000, 2_500, 5_000)
    .build()

private fun fastStartLoadControl() = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
        15 * 60 * 1000,
        250,
        2_000,
    )
    .setTargetBufferBytes(8 * 1024 * 1024)
    .setBackBuffer(30_000, true)
    .build()
