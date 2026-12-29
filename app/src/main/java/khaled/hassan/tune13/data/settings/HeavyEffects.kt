package khaled.hassan.tune13.data.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The heavy effects stepping aside on a phone that cannot carry them, and the one line each
 * of them says for why.
 *
 * Three switches make the app expensive to draw: the live background, the dynamic blur and the
 * blend effects. On a phone that keeps up they are the look the app has always had, and
 * nothing here touches them. On one that does not, asking somebody to find three switches in
 * Settings is asking them to diagnose their own phone first, so the app works it out and says
 * what it worked out. Nothing is hidden: every switch stays where it was, still works, and
 * turns the effect back on when it is tapped.
 *
 * Two ways of finding out, and neither is a benchmark run at launch:
 *
 * - **What the system says.** Android reports whether a build is low-RAM, how much memory the
 *   phone has and how large a heap it hands an app. Read once, at start-up, in one call. A
 *   phone the system itself calls small starts with the effects off, before its owner has had
 *   to watch them stutter; see [HeavyEffectsRules.reasonsFor] for which facts count and which
 *   are deliberately left out.
 * - **What the app's own drawing says.** A four-gigabyte phone from 2020 reports nothing
 *   unusual: plenty of memory, eight cores, a current Android. What it cannot do is draw the
 *   mesh and the blurs at sixty frames a second, and the only honest way to learn that is to
 *   watch the frames it draws anyway — [FrameMetrics] reports each one without the app asking
 *   for a single extra frame or doing any work on the main thread. A phone that keeps missing
 *   is turned off the effects on its own frames, and the line says so.
 *
 * Either way the answer is given once. A switch turned back on stays on, because a default
 * that argues with its owner is worse than no default at all.
 */
internal object HeavyEffects {

    /** The three switches this can turn off, and the value "off" has for each. */
    enum class Switch(val offValue: Boolean) {
        LIVE_BACKGROUND(false),
        DYNAMIC_BLUR(true),
        BLEND(true),
    }

    /** Why one switch is off, with the figures its sentence quotes. */
    class Said(val reason: HeavyEffectsRules.Reason, val args: List<Any>)

    /**
     * Why each switch is off because the app turned it off. A switch somebody set themselves
     * is not in here: the app has nothing to explain about a choice it did not make.
     */
    private val _reasons = MutableStateFlow<Map<Switch, Said>>(emptyMap())
    val reasons: StateFlow<Map<Switch, Said>> = _reasons.asStateFlow()

    /** Whether the app has already turned the effects off for this phone; it never does so twice. */
    @Volatile private var settled = false

    private var prefs: SharedPreferences? = null
    private var facts: HeavyEffectsRules.Facts? = null

    /** One sitting counts as one, however many slow stretches it has. */
    private var sittingCounted = false

    /** Whether the frame watcher has been asked for, so the second activity does not ask again. */
    private var watching = false

    /**
     * Reads this phone's facts and, on the first start after installing, turns the effects off
     * where the facts say they are more than it carries. Called from [AppSettings.init] before
     * the settings are read, so the switches it writes are the ones the app comes up with.
     */
    fun install(context: Context, prefs: SharedPreferences) {
        this.prefs = prefs
        settled = prefs.getBoolean(KEY_SETTLED, false)
        sittingCounted = false
        val read = factsOf(context) ?: return
        facts = read
        // A later build may judge a phone differently, so the check is kept with the rules it
        // was made under and made again once those change.
        if (prefs.getInt(KEY_RULES, 0) < RULES) {
            prefs.edit().putInt(KEY_RULES, RULES).apply()
            val reasons = HeavyEffectsRules.reasonsFor(read)
            if (reasons.isNotEmpty()) {
                turnOff(reasons.first(), read)
            }
            Log.i(
                TAG,
                "memory ${read.totalMemoryBytes / 1_000_000} MB, heap ${read.memoryClassMb} MB, " +
                    "low RAM ${read.lowRamDevice}: " +
                    if (reasons.isEmpty()) "the heavy effects stay on" else "turned off for ${reasons.first()}",
            )
        }
        _reasons.value = readReasons(read)
    }

    /**
     * Somebody answered for [switch] themselves. The line that said why the app turned it off
     * goes with it, and the app does not put it back.
     */
    fun forget(switch: Switch) {
        val current = _reasons.value
        if (!current.containsKey(switch)) return
        _reasons.value = current - switch
        prefs?.edit()?.remove(whyKey(switch))?.apply()
    }

    /**
     * Watches this activity's frames while it is on screen, for the phone no memory fact
     * catches. Safe to call more than once; the second call does nothing.
     */
    fun watch(activity: Activity) {
        val owner = activity as? LifecycleOwner ?: return
        if (watching) return
        watching = true
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = start(activity)

            override fun onStop(owner: LifecycleOwner) = stop()
        })
    }

    /** The window whose frames are being counted, while one is. */
    private var listening: Window? = null

    /**
     * Counting happens off the main thread, on a thread of its own: measuring what the phone
     * can draw must not be another thing it has to draw.
     */
    private var counter: HandlerThread? = null

    private var startedAtNanos = 0L
    private var windowFrames = 0
    private var windowLate = 0
    private var slowWindows = 0

    /** One drawn frame, as the window reports it. */
    private val frames = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        count(metrics.getMetric(FrameMetrics.TOTAL_DURATION))
    }

    private fun start(activity: Activity) {
        if (settled || listening != null || !effectsOn()) return
        val thread = HandlerThread("heavy-effects").also { it.start() }
        val handler = Handler(thread.looper)
        counter = thread
        startedAtNanos = System.nanoTime()
        windowFrames = 0
        windowLate = 0
        slowWindows = 0
        listening = activity.window.also { it.addOnFrameMetricsAvailableListener(frames, handler) }
    }

    private fun stop() {
        listening?.removeOnFrameMetricsAvailableListener(frames)
        listening = null
        counter?.quitSafely()
        counter = null
    }

    /** One frame's whole cost, from the window itself. */
    private fun count(durationNanos: Long) {
        if (settled) return
        // Opening the app is heavy on any phone — stores to read, a page to lay out, artwork
        // to fetch. A phone is not judged on the seconds it spends starting.
        if (System.nanoTime() - startedAtNanos < WARM_UP_NANOS) return
        windowFrames++
        if (durationNanos > HeavyEffectsRules.LATE_FRAME_NANOS) windowLate++
        if (windowFrames < HeavyEffectsRules.WINDOW_FRAMES) return
        val slow = HeavyEffectsRules.isSlow(HeavyEffectsRules.Sample(windowFrames, windowLate))
        windowFrames = 0
        windowLate = 0
        slowWindows = if (slow) slowWindows + 1 else 0
        if (slowWindows < HeavyEffectsRules.WINDOWS_PER_STRIKE) return
        slowWindows = 0
        strike()
    }

    /** A stretch of drawing the phone could not hold; enough of them turn the effects off. */
    private fun strike() {
        val stored = prefs ?: return
        val strikes = stored.getInt(KEY_STRIKES, 0) + 1
        val sittings = stored.getInt(KEY_SITTINGS, 0) + if (sittingCounted) 0 else 1
        sittingCounted = true
        stored.edit().putInt(KEY_STRIKES, strikes).putInt(KEY_SITTINGS, sittings).apply()
        Log.i(TAG, "the app is drawing slowly: strike $strikes in $sittings sittings")
        if (!HeavyEffectsRules.leansLight(strikes, sittings)) return
        facts?.let { turnOff(HeavyEffectsRules.Reason.FRAMES, it) }
    }

    /**
     * Turns the three effects off, each with the reason it is off, and settles: the app has
     * said its piece and does not say it again, so a switch turned back on stays on.
     */
    private fun turnOff(reason: HeavyEffectsRules.Reason, facts: HeavyEffectsRules.Facts) {
        val stored = prefs ?: return
        val editor = stored.edit().putBoolean(KEY_SETTLED, true)
        val said = mutableMapOf<Switch, Said>()
        for (switch in Switch.entries) {
            // A stored value is an answer somebody gave before this build existed — or one
            // they gave in it. Either way it is theirs and it stays.
            if (stored.contains(valueKey(switch))) continue
            editor.putBoolean(valueKey(switch), switch.offValue)
            editor.putString(whyKey(switch), reason.name)
            said[switch] = said(reason, facts)
        }
        editor.apply()
        settled = true
        stop()
        _reasons.value = _reasons.value + said
        Log.i(TAG, "the heavy effects are off for this phone: $reason, ${said.keys}")
    }

    /** Why each switch the app turned off is off, as the settings were last left. */
    private fun readReasons(facts: HeavyEffectsRules.Facts): Map<Switch, Said> = buildMap {
        val stored = prefs ?: return@buildMap
        for (switch in Switch.entries) {
            val reason = stored.getString(whyKey(switch), null)
                ?.let { name -> HeavyEffectsRules.Reason.entries.firstOrNull { it.name == name } }
                ?: continue
            // A reason only stands while the switch is still where the app left it.
            if (stored.getBoolean(valueKey(switch), !switch.offValue) != switch.offValue) continue
            put(switch, said(reason, facts))
        }
    }

    /** [reason] said with the figures its sentence quotes, formatted here so the words stay in the resources. */
    private fun said(reason: HeavyEffectsRules.Reason, facts: HeavyEffectsRules.Facts): Said = when (reason) {
        HeavyEffectsRules.Reason.MEMORY ->
            Said(reason, listOf("%.1f".format(facts.totalMemoryBytes / 1e9)))
        HeavyEffectsRules.Reason.HEAP ->
            Said(reason, listOf(facts.memoryClassMb))
        else -> Said(reason, emptyList())
    }

    /** Whether any of the three is still on, and so still worth measuring. */
    private fun effectsOn(): Boolean =
        AppSettings.liveBackground.value ||
            !AppSettings.reduceDynamicBlur.value ||
            !AppSettings.disableBlendEffects.value

    /**
     * What this phone reports about itself, or null where the system will not answer — a figure
     * that could not be read is not evidence about the phone, so nothing is decided on it.
     */
    private fun factsOf(context: Context): HeavyEffectsRules.Facts? {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return null
        val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        return HeavyEffectsRules.Facts(
            lowRamDevice = manager.isLowRamDevice,
            totalMemoryBytes = memory.totalMem,
            memoryClassMb = manager.memoryClass,
        )
    }

    private fun valueKey(switch: Switch): String = when (switch) {
        Switch.LIVE_BACKGROUND -> AppSettings.KEY_LIVE_BACKGROUND
        Switch.DYNAMIC_BLUR -> AppSettings.KEY_REDUCE_BLUR
        Switch.BLEND -> AppSettings.KEY_DISABLE_BLEND_EFFECTS
    }

    private fun whyKey(switch: Switch): String = "heavy_why_" + switch.name.lowercase()

    private const val TAG = "HeavyEffects"

    /** The rules the check was made under; raise it to have every phone looked at again. */
    private const val KEY_RULES = "heavy_effects_rules"

    /** The rules [install] decides by, as they stand in this build. */
    private const val RULES = 1

    /** The effects have been turned off for this phone; nothing more is decided. */
    private const val KEY_SETTLED = "heavy_effects_settled"

    /** Stretches of slow drawing, and how many app openings have had one. */
    private const val KEY_STRIKES = "heavy_effects_strikes"
    private const val KEY_SITTINGS = "heavy_effects_sittings"

    /** Long enough for a start-up's stores, layout and first artwork to be done with. */
    private const val WARM_UP_NANOS = 6_000_000_000L
}
