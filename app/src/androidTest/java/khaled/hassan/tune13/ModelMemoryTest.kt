package khaled.hassan.tune13

import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import khaled.hassan.tune13.playback.smart.AutomixModels
import khaled.hassan.tune13.playback.smart.BeatTracker
import khaled.hassan.tune13.playback.smart.MelSpectrogram
import khaled.hassan.tune13.playback.smart.VocalTracker
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * What the two Automix models cost in memory while they run: the peak, step by step.
 *
 * The phase plan asks for a number behind "load them lazily, release them when done", and the
 * only honest way to have one is to measure the peak at each stage of the same sequence the
 * analyzer goes through: nothing loaded, the beat model opened and run, the vocal model opened
 * and run, both open at once (which is what a pass has while it works through its windows), and
 * what is left after each is released.
 *
 * Peak here is the kernel's own high-water mark for this process, `/proc/self/status` `VmHWM`,
 * reset with `/proc/self/clear_refs` before every step so each row is that step's peak and not
 * the maximum of everything before it. Resident (`VmRSS`) and the platform's own PSS split are
 * recorded beside it, because a session that is closed is not necessarily memory the process
 * has given back.
 *
 * Not part of the unit suite, and it skips rather than fails when the models cannot be fetched,
 * so a machine with no network never turns the instrumented suite red. Run it with:
 *
 *     ./gradlew :app:connectedDevDebugAndroidTest \
 *         -Pandroid.testInstrumentationRunnerArguments.class=khaled.hassan.tune13.ModelMemoryTest
 *
 * Every row is logged under the tag `ModelMemory` as `MEMORY|step|peakKb|rssKb|pssKb|nativeKb|note`,
 * which is what `benchmark/tools/print_memory.py` reads.
 */
@RunWith(AndroidJUnit4::class)
class ModelMemoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** One model window's worth of audio at the model's rate: 22 s of synthetic stereo. */
    private val rate = 44_100.0
    private val samples = 980_000

    private val rows = StringBuilder()

    @Test
    fun peakMemoryWhileTheModelsRun() {
        AutomixModels.install(context)
        val ready = awaitModels()
        assumeTrue("The two models could not be fetched on this machine", ready)

        val left = FloatArray(samples)
        val right = FloatArray(samples)
        // Deterministic, and broad-band: the models read shapes, so the content only has to be
        // audio-like enough that neither front end declines it.
        val random = Random(13)
        for (index in 0 until samples) {
            val t = index / rate
            left[index] = (0.3 * sin(2 * PI * 220 * t) + 0.05 * (random.nextFloat() - 0.5f)).toFloat()
            right[index] = (0.3 * sin(2 * PI * 330 * t) + 0.05 * (random.nextFloat() - 0.5f)).toFloat()
        }
        val mono = MelSpectrogram.resample(
            FloatArray(samples) { index -> (left[index] + right[index]) * 0.5f },
            rate,
            MelSpectrogram.sampleRate,
        )
        assumeTrue("The analysis library is missing on this device", mono != null)
        val beatInput = mono ?: return

        row("device", note = "cores=${Runtime.getRuntime().availableProcessors()} " +
            "sdk=${android.os.Build.VERSION.SDK_INT} abi=${android.os.Build.SUPPORTED_ABIS.first()} " +
            "totalRamMb=${totalRamMb()}")

        val beat = BeatTracker({ AutomixModels.path(AutomixModels.BEAT) }, { THREADS })
        val vocals = VocalTracker({ AutomixModels.path(AutomixModels.VOCALS) }, { THREADS })

        row("baseline", note = "models on disk, no session open")

        // The beat model alone: the first call is the one that parses the graph, the second is
        // what a later window costs once it is open.
        step("beat open+run") { beat.track(beatInput) }
        step("beat run again") { beat.track(beatInput) }
        beat.release()
        row("beat released")

        // The vocal model alone, through the call the analyzer makes.
        step("vocal open+run") { vocals.track(left, right, rate) }
        step("vocal run again") { vocals.track(left, right, rate) }
        // Karaoke's own use of the same session, on the phones that run it on the vocals alone.
        step("vocal mask (karaoke)") { vocals.mask(left, right, rate) }
        vocals.release()
        row("vocal released")

        // Both open at once, which is the state a pass is in while it works through its windows:
        // the beat session is opened by the first window and the vocal one by the same window.
        step("both open+run") {
            beat.track(beatInput)
            vocals.track(left, right, rate)
        }
        step("both run again") {
            beat.track(beatInput)
            vocals.track(left, right, rate)
        }
        beat.release()
        vocals.release()
        row("both released")

        // A second pass, to show that closing gives the memory back and reopening does not grow.
        step("pass 2 open+run") {
            beat.track(beatInput)
            vocals.track(left, right, rate)
        }
        beat.release()
        vocals.release()
        row("pass 2 released")

        // What Karaoke now does on a pause: both sessions closed and the masks kept, measured a
        // second later because the native allocator gives memory back after the close, not with it.
        step("pause: sessions released") {
            beat.release()
            vocals.release()
            Thread.sleep(1_000)
        }
        row("after pause")
        // And what a resume costs: the graphs are parsed again before the next window runs.
        step("resume: reopen and run") {
            beat.track(beatInput)
            vocals.track(left, right, rate)
        }
        beat.release()
        vocals.release()
        row("after resume")

        writeFile()
    }

    /** Runs [block] as one measured step: the peak is that block's own, not the run's so far. */
    private fun step(name: String, block: () -> Unit) {
        resetPeak()
        val began = System.currentTimeMillis()
        block()
        row(name, millis = System.currentTimeMillis() - began)
    }

    private fun row(name: String, millis: Long = -1, note: String = "") {
        val peak = procKb("VmHWM")
        val rss = procKb("VmRSS")
        val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val line = "MEMORY|$name|${peak ?: -1}|${rss ?: -1}|${info.totalPss}|${info.nativePss}|" +
            "${if (millis >= 0) "${millis}ms " else ""}$note"
        Log.i(TAG, line)
        rows.append(line).append('\n')
    }

    /** Resets the kernel's peak for this process, so the next row's peak belongs to it alone. */
    private fun resetPeak() {
        runCatching { File("/proc/self/clear_refs").writeText("5") }
    }

    private fun procKb(key: String): Long? = runCatching {
        File("/proc/self/status").readLines()
            .first { it.startsWith("$key:") }
            .split(Regex("\\s+"))[1]
            .toLong()
    }.getOrNull()

    private fun totalRamMb(): Long {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(info)
        return info.totalMem / (1024 * 1024)
    }

    /** Fetches the two models the way the app does, and waits for them. */
    private fun awaitModels(): Boolean {
        if (AutomixModels.isReady(AutomixModels.BEAT) && AutomixModels.isReady(AutomixModels.VOCALS)) {
            return true
        }
        AutomixModels.download()
        val deadline = System.currentTimeMillis() + FETCH_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (AutomixModels.isReady(AutomixModels.BEAT) && AutomixModels.isReady(AutomixModels.VOCALS)) {
                return true
            }
            Thread.sleep(1_000)
        }
        Log.w(TAG, "models not ready: ${AutomixModels.state.value}")
        return false
    }

    /**
     * The same rows on disk as well as in the log, for a run that keeps the app installed: the
     * pull is best effort, the log line is what the workflow reads.
     */
    private fun writeFile() {
        runCatching {
            val file = File(context.getExternalFilesDir(null) ?: context.filesDir, "model-memory.txt")
            file.writeText(rows.toString())
            Log.i(TAG, "wrote ${file.absolutePath}")
        }
    }

    private companion object {
        const val TAG = "ModelMemory"
        /** Two, the thread count the stem separator settled on and the analyzer's default. */
        const val THREADS = 2
        const val FETCH_TIMEOUT_MS = 240_000L
    }
}
