package khaled.hassan.tune13.playback.karaoke

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import khaled.hassan.tune13.BuildConfig
import khaled.hassan.tune13.playback.smart.AutomixModels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How this phone runs Karaoke. The stem separator ([StemSeparator]) works a 7.8 s segment
 * of a song ahead of the playhead in ~0.85 GB and has to stay ahead of playback: a fast
 * phone does that with room to spare, a slower one can't keep up, and one with little
 * memory would have the app killed under it. Every other phone gets [Engine.Vocals]
 * instead: Automix's open-unmix vocal model, which finds only the voice but runs a
 * segment in a few hundred milliseconds on any phone, and is usually on disk already.
 *
 * Two steps. A phone short of memory or cores never tries the stems ([mayRun]), before
 * its user downloads a model it can't use. Any other phone is timed on its first full
 * windows ([record]): first on [THREADS] threads, and if that falls short, once more on
 * [MORE_THREADS] (worth it where the work spreads over more big cores, as on a Snapdragon
 * 888 or 8 Gen 1; on a Galaxy S25 two were already as fast as four). One that prepares
 * song faster than [MIN_SPEED] times real time keeps the stems on the faster thread count;
 * a slower one has its stem model deleted and moves to [Engine.Vocals]. The verdict is kept
 * until the app is updated, since a new version may run the model faster.
 */
object KaraokeDevice {
    enum class Verdict { Unknown, Capable, TooSlow }

    /** What Karaoke runs on: the four stems, or the vocals alone. */
    enum class Engine { Stems, Vocals }

    private val _verdict = MutableStateFlow(Verdict.Unknown)
    val verdict: StateFlow<Verdict> = _verdict.asStateFlow()

    private val _engine = MutableStateFlow(Engine.Vocals)
    val engine: StateFlow<Engine> = _engine.asStateFlow()

    /** [engine] is [Engine.Vocals], for the player's sliders and Settings' line. */
    private val _vocalsOnly = MutableStateFlow(true)
    val vocalsOnly: StateFlow<Boolean> = _vocalsOnly.asStateFlow()

    /** One check this phone failed for the stems, with what it measured, for Settings to say. */
    sealed interface Shortfall {
        /** Android counts it a low-memory device ([ActivityManager.isLowRamDevice]). */
        data object LowRamDevice : Shortfall
        /** The memory it reports, short of [MIN_MEMORY_BYTES]. */
        data class Memory(val bytes: Long) : Shortfall
        /** Its cores, short of [MIN_CORES]. */
        data class Cores(val count: Int) : Shortfall
        /** It runs 32-bit apps only. */
        data object Not64Bit : Shortfall
        /**
         * Timed too slow: its best [speed] (times real time, null when an older version timed
         * it and kept no figure) on [threads] threads, short of [MIN_SPEED].
         */
        data class TooSlow(val speed: Double?, val threads: Int) : Shortfall
    }

    /** Why this phone runs Karaoke on the vocals alone; empty while it runs the stems. */
    private val _shortfalls = MutableStateFlow<List<Shortfall>>(emptyList())
    val shortfalls: StateFlow<List<Shortfall>> = _shortfalls.asStateFlow()

    /**
     * The stem model is not on this phone and could not be fetched, so the four stems are out
     * of reach here until a build can fetch them. Kept per version, like the verdict: a later
     * release may carry the asset.
     */
    private val _stemModelMissing = MutableStateFlow(false)
    val stemModelMissing: StateFlow<Boolean> = _stemModelMissing.asStateFlow()

    /** What [install] found wanting in the hardware; empty is [mayRun]. */
    private var hardware: List<Shortfall> = emptyList()

    /** The best speed timed so far and its threads, for [Shortfall.TooSlow]. */
    private var bestSpeed: Double? = null
    private var bestThreads = THREADS

    /** [MIN_SPEED], for Settings to quote. */
    const val REQUIRED_SPEED = 1.8
    /** The memory the stems need, as a phone's spec sheet would put it. */
    const val REQUIRED_MEMORY_GB = 8
    /** [MIN_CORES], for Settings to quote. */
    const val REQUIRED_CORES = 8

    /** Karaoke can't run here at all: the analysis library the vocal model needs is missing. */
    private val _unsupported = MutableStateFlow(false)
    val unsupported: StateFlow<Boolean> = _unsupported.asStateFlow()

    /**
     * His choice for this phone: run the four stems even where the checks turned them down.
     * Kept per device, and kept when Karaoke is switched off or the app is updated.
     */
    private val _forceStems = MutableStateFlow(false)
    val forceStems: StateFlow<Boolean> = _forceStems.asStateFlow()

    /** The four stems were tried on his say-so and this phone couldn't keep up: back on the vocals. */
    private val _gaveUp = MutableStateFlow(false)
    val gaveUp: StateFlow<Boolean> = _gaveUp.asStateFlow()

    /** True once he has been told what the four stems cost this phone, so it is said once. */
    @Volatile var forceWarningSeen = false
        private set

    /** Whether this phone may try the stems at all; settles at [install], false until then. */
    @Volatile var mayRun = false
        private set

    /** The threads the stem separator runs on: [THREADS], or [MORE_THREADS] once timed faster on them. */
    @Volatile var stemThreads = THREADS
        private set

    private var prefs: SharedPreferences? = null

    fun install(context: Context) {
        val manager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }
        val cores = Runtime.getRuntime().availableProcessors()
        hardware = hardwareShortfalls(
            managerMissing = manager == null,
            lowRam = manager?.isLowRamDevice == true,
            totalMem = memory.totalMem,
            cores = cores,
            is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
        )
        mayRun = hardware.isEmpty()
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
        // A verdict reached under older rules is forgotten once, whatever the version code: a
        // phone turned away by them (before the second try on more threads, or with the
        // session's opening counted against it) is timed afresh, and only fails on these.
        if (dropsStoredVerdict(stored.getInt(KEY_RULES, 0))) {
            stored.edit().clear().putInt(KEY_RULES, RULES).apply()
            Log.i(TAG, "verdict from older rules dropped: timing again")
        }
        // Timed again when the app or the model changes: either may run faster.
        val timedHere = stored.getInt(KEY_VERSION, -1) == BuildConfig.VERSION_CODE &&
            stored.getString(KEY_MODEL, null) == AutomixModels.STEMS.fileName
        _verdict.value = if (timedHere) {
            Verdict.entries.getOrNull(stored.getInt(KEY_VERDICT, 0)) ?: Verdict.Unknown
        } else {
            Verdict.Unknown
        }
        _forceStems.value = stored.getBoolean(KEY_FORCE_STEMS, false)
        forceWarningSeen = stored.getBoolean(KEY_FORCE_WARNING, false)
        // A fetch that failed under an older build is forgotten on the same terms as the
        // verdict: a new version may be the one that carries the model.
        _stemModelMissing.value = stored.getInt(KEY_VERSION, -1) == BuildConfig.VERSION_CODE &&
            stored.getBoolean(KEY_STEM_MODEL_FAILED, false)
        stemThreads = if (timedHere) stored.getInt(KEY_THREADS, THREADS) else THREADS
        bestSpeed = stored.getFloat(KEY_SPEED, -1f).takeIf { timedHere && it > 0f }?.toDouble()
        bestThreads = if (timedHere) stored.getInt(KEY_SPEED_THREADS, THREADS) else THREADS
        settleEngine()
        Log.i(TAG, "memory ${memory.totalMem / 1_000_000} MB, $cores cores: " +
            "may run $mayRun, verdict ${_verdict.value} on $stemThreads threads, engine ${_engine.value}")
    }

    /**
     * A full stem window's timing: [audioSeconds] of song prepared in [millis] on [threads].
     * Settles the verdict the first time it can; returns it. [Verdict.Unknown] means
     * time the next window again, on [stemThreads] threads.
     */
    fun record(audioSeconds: Double, millis: Long, threads: Int): Verdict {
        if (_verdict.value != Verdict.Unknown) return _verdict.value
        val speed = audioSeconds * 1000.0 / millis.coerceAtLeast(1)
        if (speed > (bestSpeed ?: 0.0)) {
            bestSpeed = speed
            bestThreads = threads
        }
        val verdict = when {
            speed >= MIN_SPEED -> Verdict.Capable
            // Worth one more try where there are cores for it: a little short on two
            // threads may be enough on four.
            threads < MORE_THREADS && speed >= MIN_SPEED / 2 &&
                Runtime.getRuntime().availableProcessors() >= MIN_CORES -> {
                stemThreads = MORE_THREADS
                Verdict.Unknown
            }
            else -> Verdict.TooSlow
        }
        Log.i(TAG, "separated ${"%.1f".format(audioSeconds)} s in $millis ms on $threads threads " +
            "(${"%.2f".format(speed)}x): $verdict")
        if (verdict == Verdict.Unknown) return verdict
        // Too slow on the extra threads too: the stems go back to the default should the
        // verdict ever be timed again.
        if (verdict == Verdict.TooSlow) stemThreads = THREADS
        // Tried on his say-so and it couldn't keep up: the row says so, and the stems are
        // not tried again until the app is updated or he asks again.
        if (verdict == Verdict.TooSlow && _forceStems.value) _gaveUp.value = true
        _verdict.value = verdict
        settleEngine()
        prefs?.edit()
            ?.putInt(KEY_VERDICT, verdict.ordinal)
            ?.putInt(KEY_THREADS, stemThreads)
            ?.putFloat(KEY_SPEED, (bestSpeed ?: 0.0).toFloat())
            ?.putInt(KEY_SPEED_THREADS, bestThreads)
            ?.putInt(KEY_VERSION, BuildConfig.VERSION_CODE)
            ?.putString(KEY_MODEL, AutomixModels.STEMS.fileName)
            ?.apply()
        return verdict
    }

    /**
     * His say-so for this phone. Turning it on forgets what was measured before, so the stems
     * are timed afresh rather than refused on an old verdict; turning it off puts the phone
     * back where the checks put it.
     */
    fun setForceStems(on: Boolean) {
        _forceStems.value = on
        _gaveUp.value = false
        if (on) _verdict.value = Verdict.Unknown
        prefs?.edit()
            ?.putBoolean(KEY_FORCE_STEMS, on)
            ?.apply {
                if (on) remove(KEY_VERDICT)
            }
            ?.apply()
        settleEngine()
    }

    /** He has been told what the four stems cost this phone; it is not said again. */
    fun sawForceWarning() {
        if (forceWarningSeen) return
        forceWarningSeen = true
        prefs?.edit()?.putBoolean(KEY_FORCE_WARNING, true)?.apply()
    }

    /** The vocal model couldn't run here either (no analysis library): Karaoke is out of reach. */
    fun markUnsupported() {
        if (_unsupported.value) return
        Log.w(TAG, "the vocal model can't run here: Karaoke unsupported")
        _unsupported.value = true
    }

    /**
     * The stem model could not be fetched ([AutomixModels] saw the download fail): Karaoke goes
     * back to the vocals and stays there, rather than sitting at "getting ready" forever waiting
     * for a model no release carries. For this version only: a later build may carry the asset.
     */
    fun markStemModelMissing() {
        if (_stemModelMissing.value) return
        Log.w(TAG, "the stem model could not be fetched: Karaoke goes back to the vocals")
        _stemModelMissing.value = true
        prefs?.edit()
            ?.putBoolean(KEY_STEM_MODEL_FAILED, true)
            ?.putInt(KEY_VERSION, BuildConfig.VERSION_CODE)
            ?.apply()
        settleEngine()
    }

    /** The stem model arrived after all: the four stems are back on the table. */
    fun clearStemModelMissing() {
        if (!_stemModelMissing.value) return
        _stemModelMissing.value = false
        prefs?.edit()?.putBoolean(KEY_STEM_MODEL_FAILED, false)?.apply()
        settleEngine()
    }

    private fun settleEngine() {
        val engine = engineFor(mayRun, _verdict.value, _forceStems.value, _stemModelMissing.value)
        _engine.value = engine
        _vocalsOnly.value = engine == Engine.Vocals
        _shortfalls.value = shortfallsFor(
            engine,
            hardware,
            bestSpeed,
            bestThreads,
            _stemModelMissing.value,
        )
    }

    /**
     * The engine [mayRun], [verdict] and the phone's own state leave: the stems only where this
     * phone passed every hardware check, was not timed too slow, and can actually get the stem
     * model. Everything else runs the vocals alone, rather than Karaoke being turned off on it.
     */
    internal fun engineFor(
        mayRun: Boolean,
        verdict: Verdict,
        force: Boolean = false,
        stemModelMissing: Boolean = false,
    ): Engine = when {
        // A phone that was timed and couldn't keep up is never overridden: the measurement is
        // the one thing his say-so cannot answer, and running it anyway is what stalls a song.
        verdict == Verdict.TooSlow -> Engine.Vocals
        // Nor is a model that cannot be fetched: the stems would wait on it forever. This one
        // his say-so cannot answer either, because there is nothing to run.
        stemModelMissing -> Engine.Vocals
        force || mayRun -> Engine.Stems
        else -> Engine.Vocals
    }

    /**
     * Every check [hardware] failed, and for a phone that passed them all but was timed too
     * slow, that timing. Empty only while the stems are the engine.
     */
    internal fun shortfallsFor(
        engine: Engine,
        hardware: List<Shortfall>,
        bestSpeed: Double?,
        bestThreads: Int,
        stemModelMissing: Boolean = false,
    ): List<Shortfall> = when {
        engine == Engine.Stems -> emptyList()
        // With the model missing, no hardware check is to blame and a speed figure would name
        // a cause that is not the cause: the row's own line says the model isn't here. A
        // phone that also fails a check still says so, because that is true as well.
        stemModelMissing -> hardware
        hardware.isNotEmpty() -> hardware
        else -> listOf(Shortfall.TooSlow(bestSpeed, bestThreads))
    }

    /** What [install] found wanting in the hardware, in the order Settings lists it. */
    internal fun hardwareShortfalls(
        managerMissing: Boolean,
        lowRam: Boolean,
        totalMem: Long,
        cores: Int,
        is64Bit: Boolean,
    ): List<Shortfall> = buildList {
        // No ActivityManager at all says nothing about the phone; it is turned away as
        // short of memory, since that is what couldn't be read.
        if (managerMissing) add(Shortfall.Memory(0L))
        if (lowRam) add(Shortfall.LowRamDevice)
        if (!managerMissing && totalMem < MIN_MEMORY_BYTES) add(Shortfall.Memory(totalMem))
        if (cores < MIN_CORES) add(Shortfall.Cores(cores))
        if (!is64Bit) add(Shortfall.Not64Bit)
    }

    /** Whether the stem model is one this phone counts on: Karaoke on, and the stems its engine. */
    internal fun wantsStems(karaokeOn: Boolean, stemsEngine: Boolean): Boolean = karaokeOn && stemsEngine

    /** The six reasons Settings can give for running the vocals alone, each with one string. */
    enum class Reason { LowRam, Memory, Cores, Not64Bit, TooSlow, TooSlowUntimed }

    /** How Settings says one shortfall: which of the six reasons, and the figures it quotes. */
    class Said(val reason: Reason, val args: List<Any>)

    /**
     * The reason [shortfall] is said with and the figures its string takes, formatted here so
     * the words stay in the resources and the numbers stay testable. A count stays an Int:
     * its sentence says `%d`, and a String would throw as the phone formatted it.
     */
    internal fun said(shortfall: Shortfall): Said = when (shortfall) {
        Shortfall.LowRamDevice -> Said(Reason.LowRam, emptyList())
        is Shortfall.Memory -> Said(
            Reason.Memory,
            listOf("%.1f".format(shortfall.bytes / 1e9), REQUIRED_MEMORY_GB),
        )
        is Shortfall.Cores -> Said(Reason.Cores, listOf(shortfall.count, REQUIRED_CORES))
        Shortfall.Not64Bit -> Said(Reason.Not64Bit, emptyList())
        is Shortfall.TooSlow -> shortfall.speed?.let { speed ->
            Said(
                Reason.TooSlow,
                listOf("%.2f".format(speed), shortfall.threads, "%.1f".format(REQUIRED_SPEED)),
            )
        } ?: Said(Reason.TooSlowUntimed, emptyList())
    }

    /** Whether a verdict stored under [storedRules] was reached by rules this version replaced. */
    internal fun dropsStoredVerdict(storedRules: Int): Boolean = storedRules < RULES

    private const val TAG = "KaraokeDevice"
    private const val PREFS = "karaoke_device"
    private const val KEY_VERDICT = "verdict"
    private const val KEY_THREADS = "threads"
    private const val KEY_SPEED = "speed"
    private const val KEY_SPEED_THREADS = "speed_threads"
    private const val KEY_VERSION = "version"
    private const val KEY_MODEL = "model"
    private const val KEY_RULES = "rules"
    private const val KEY_FORCE_STEMS = "force_stems"
    private const val KEY_FORCE_WARNING = "force_warning"
    private const val KEY_STEM_MODEL_FAILED = "stem_model_failed"

    /** The rules a stored verdict was reached by; raise it to have every phone timed again. */
    private const val RULES = 2

    /** An 8 GB phone reports a little under 8e9 bytes, what the system keeps for itself taken off. */
    private const val MIN_MEMORY_BYTES = 7_000_000_000L
    private const val MIN_CORES = 8

    /** On a Galaxy S25 one thread ran a segment at 1.8x real time, two at 3x, and four were no faster than two. */
    const val THREADS = 2
    const val MORE_THREADS = 4

    /**
     * How much faster than playback Karaoke has to prepare song on its first, cool window.
     * Minutes of it heat a phone up: a Galaxy S25 charging at the same time slowed to ~55%
     * of its first window's speed. A phone has to stay above 1x through that, so its first
     * window has to manage nearly twice playback.
     */
    private const val MIN_SPEED = REQUIRED_SPEED
}
