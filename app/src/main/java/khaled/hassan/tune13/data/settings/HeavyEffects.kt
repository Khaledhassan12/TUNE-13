package khaled.hassan.tune13.data.settings

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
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
 * The way of finding out here is what the system already says: Android reports whether a build
 * is low-RAM, how much memory the phone has and how large a heap it hands an app, which is one
 * call at start-up and no frames at all. A phone the system itself calls small starts with the
 * effects off, before its owner has had to watch them stutter; see
 * [HeavyEffectsRules.reasonsFor] for which facts count and which are deliberately left out.
 *
 * The answer is given once. A switch turned back on stays on, because a default that argues
 * with its owner is worse than no default at all.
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


    /**
     * Reads this phone's facts and, on the first start after installing, turns the effects off
     * where the facts say they are more than it carries. Called from [AppSettings.init] before
     * the settings are read, so the switches it writes are the ones the app comes up with.
     */
    fun install(context: Context, prefs: SharedPreferences) {
        this.prefs = prefs
        settled = prefs.getBoolean(KEY_SETTLED, false)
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

}
