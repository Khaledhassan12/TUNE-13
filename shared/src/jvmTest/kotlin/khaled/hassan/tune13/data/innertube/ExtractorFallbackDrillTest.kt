package khaled.hassan.tune13.data.innertube

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest
import org.schabi.newpipe.extractor.downloader.Response as ExtractorResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.stream.AudioStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.fail

/**
 * Whether the fallback extractor still works, asked of YouTube itself.
 *
 * [StreamResolver] reaches for InnerTubeX first and for NewPipe's extraction
 * only when that finds nothing, which means the fallback is the one path in
 * this app that nobody exercises by using the app. It can rot in two ways that
 * no build or unit test here would notice: YouTube's watch page and player
 * JavaScript change until the extractor cannot parse them, or an upstream
 * release the build pins stops working. Either way the discovery would come
 * from a listener whose track would not play.
 *
 * So this is a drill, not a unit test: it runs the same call [StreamResolver]
 * makes (`getStreamExtractor` → `fetchPage()` → `audioStreams`), then reads the
 * start of the URL it gets back, because a URL that was minted is not the same
 * as a URL that serves bytes. It reaches the network, so it only runs when
 * [DRILL_ENV] is set — `.github/workflows/extractor-drill.yml` sets it weekly.
 *
 * **Blocked is not broken.** NewPipe asks YouTube anonymously, and from an
 * address Google has challenged it answers "Sign in to confirm you're not a
 * bot" for most videos: measured from one address, one of four well-known
 * videos extracts and three are walled, on v0.26.3 and v0.27.1 alike. That is
 * a fact about the address, not about the extractor, and it must not fail the
 * drill or the alert becomes noise. A parse failure, a missing class, an empty
 * stream list or a URL that will not serve bytes is broken, and does fail.
 */
class ExtractorFallbackDrillTest {

    @Test
    fun theFallbackStillExtractsPlayableAudio() {
        if (System.getenv(DRILL_ENV) != "1") {
            println("Skipped: the fallback drill reaches YouTube for real. Set $DRILL_ENV=1 to run it.")
            return
        }

        NewPipe.init(OkHttpDownloader())
        val report = StringBuilder()

        val broken = mutableListOf<String>()
        var blocked = 0
        for (videoId in VIDEO_IDS) {
            val outcome = attempt(videoId)
            val line = "$videoId ${outcome.describe()}"
            report.appendLine(line)
            println("fallback drill: $line")
            when (outcome) {
                is Outcome.Worked -> {
                    writeReport(report)
                    return
                }
                is Outcome.Blocked -> blocked++
                is Outcome.Broken -> broken += "$videoId — ${outcome.reason}"
            }
        }
        writeReport(report)

        if (broken.isNotEmpty()) {
            fail(
                "The fallback extractor could not extract audio:\n" +
                    broken.joinToString("\n") { "  $it" } +
                    "\n\nRun the same drill by hand to see the stack trace. If YouTube's " +
                    "player JavaScript moved, the fix is an upstream NewPipeExtractor release; " +
                    "check the Extractor versions issue before changing anything.",
            )
        }
        // Every attempt was refused rather than failing: the extractor answered,
        // YouTube just would not serve this address. Inconclusive, and said so
        // loudly in the run rather than passed in silence.
        val inconclusive =
            "INCONCLUSIVE — all $blocked attempts were refused with a bot/sign-in wall, " +
                "so nothing was proved either way."
        report.appendLine(inconclusive)
        writeReport(report)
        println("fallback drill: $inconclusive Re-run from another network, or leave it: " + "a walled address is not a broken extractor.")
    }

    private fun attempt(videoId: String): Outcome {
        val started = System.currentTimeMillis()
        val streams: List<AudioStream> = try {
            val extractor = ServiceList.YouTube.getStreamExtractor(WATCH_URL + videoId)
            extractor.fetchPage()
            extractor.audioStreams
        } catch (e: SignInConfirmNotBotException) {
            return Outcome.Blocked(e.message ?: "sign-in wall")
        } catch (e: ReCaptchaException) {
            return Outcome.Blocked(e.message ?: "captcha wall")
        } catch (e: Throwable) {
            // Deliberately Throwable: a NoSuchMethodError out of the extractor's
            // URL codec is exactly the shape of "this pin no longer works", and
            // it arrives as an Error rather than an Exception.
            return Outcome.Broken("${e.javaClass.simpleName}: ${e.message}")
        }
        val took = System.currentTimeMillis() - started
        if (streams.isEmpty()) return Outcome.Broken("the extractor returned no audio streams")

        val best = streams.filter { it.averageBitrate > 0 }.maxByOrNull { it.averageBitrate }
            ?: streams.first()
        val url = best.url
            ?: return Outcome.Broken("the extractor returned a stream with no URL")
        val unplayable = probe(url)
        return if (unplayable != null) Outcome.Broken(unplayable)
        else Outcome.Worked(best.averageBitrate, took)
    }

    /** Null when the URL served audio bytes, or what was wrong with it. */
    private fun probe(url: String): String? = try {
        client.newCall(
            Request.Builder()
                .url(url)
                .header("Range", "bytes=0-16383")
                .header("User-Agent", USER_AGENT)
                .build(),
        ).execute().use { response ->
            val type = response.header("Content-Type")
            // peekBody reads the bytes rather than trusting the headers: a URL
            // that answers 206 and then sends nothing is a failure too, and it
            // is the failure this app's own probe exists to catch.
            val bytes = response.peekBody(PROBE_BYTES).bytes().size
            when {
                response.code !in 200..299 -> "the stream URL answered HTTP ${response.code}"
                type?.startsWith("audio/") != true -> "the stream URL served $type, not audio"
                bytes < 1024 -> "the stream URL sent $bytes bytes, too few to be audio"
                else -> null
            }
        }
    } catch (e: Throwable) {
        "the stream URL could not be read: ${e.javaClass.simpleName}: ${e.message}"
    }

    /**
     * The verdict of the weekly run, for the workflow to read back: it is the
     * only way the run can say "inconclusive" out loud without failing.
     */
    private fun writeReport(report: StringBuilder) {
        runCatching {
            val file = File("build/extractor-drill.txt")
            file.parentFile?.mkdirs()
            file.writeText(report.toString())
        }.onFailure { println("fallback drill: could not write the report: ${it.message}") }
    }

    private sealed class Outcome {
        class Worked(val kbps: Int, val tookMs: Long) : Outcome()
        class Blocked(val why: String) : Outcome()
        class Broken(val reason: String) : Outcome()

        fun describe(): String = when (this) {
            is Worked -> "OK — ${kbps}kbps in ${tookMs}ms"
            is Blocked -> "BLOCKED — $why"
            is Broken -> "BROKEN — $reason"
        }
    }

    /**
     * The app's own downloader shape, minus the parts that only matter when
     * something is being played: this one exists to let the extractor make the
     * requests it makes, and to fail in the open when it cannot.
     */
    private class OkHttpDownloader : Downloader() {
        override fun execute(request: ExtractorRequest): ExtractorResponse {
            val builder = Request.Builder()
                .url(request.url())
                .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            request.headers().forEach { (name, values) ->
                if (values.isNotEmpty()) builder.header(name, values[0])
            }
            if (request.headers().keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                builder.header("User-Agent", USER_AGENT)
            }
            return client.newCall(builder.build()).execute().use { response ->
                ExtractorResponse(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    response.body?.string().orEmpty(),
                    request.url(),
                )
            }
        }
    }

    private companion object {
        const val DRILL_ENV = "TUNE13_EXTRACTOR_DRILL"
        const val WATCH_URL = "https://www.youtube.com/watch?v="
        const val PROBE_BYTES = 16 * 1024L

        /**
         * Chrome, as the app's own downloader sends it: NewPipe's internal
         * fetches — the player JavaScript included — go out under this, and a
         * Firefox user agent here is the one input that differed between this
         * app and the reference build when both were failing to parse it.
         */
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

        /**
         * Long-lived, ordinary videos, tried in order until one extracts. More
         * than one because a single id is a single answer from one address on
         * one day: any of them may come back walled without the extractor being
         * any worse than it was last week.
         */
        val VIDEO_IDS = listOf("dQw4w9WgXcQ", "09R8_2nJtjg", "aqz-KE-bpKQ")

        val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}
