package khaled.hassan.tune13.data.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The switch: one pass over the phone's own numbers, one write, and an undo that gives back
 * exactly what was there.
 *
 * [MaximumPerformanceRules] decides what to set and [MaximumPerformanceFacts] reads the phone;
 * this object is the only part that touches the preferences, and it does three things the
 * other two cannot:
 *
 * - **It remembers what it overwrote.** Every key it changes has its previous value stored
 *   beside it before the new one is written, so turning the switch off puts each key back to
 *   what it was rather than to a default the app guessed. One `edit()` batch per enable, so
 *   nothing is ever half-applied.
 * - **It never argues with the listener.** A key somebody changed after the switch was on is
 *   no longer the switch's: it is not put back on disable, and the count under the switch drops
 *   by one. The same rule [HeavyEffects.forget] applies to the lines it wrote.
 * - **It says what happened.** The line under the switch is the count and the reason it chose,
 *   stored with the change so a restart shows what was done rather than what would be done now.
 *
 * What it deliberately does not do: touch any key outside [MaximumPerformanceRules.Key], start
 * a measurement, or run on a device it has decided not to offer the switch to. A phone that
 * carries everything keeps the switch visible and dimmed, with the reason in the state below.
 */
internal object MaximumPerformance {

    /**
     * Everything the row draws: whether the switch is on, whether it may be turned on, what the
     * profile did, and the sentence to put under it.
     */
    data class State(
        val on: Boolean,
        val eligibility: MaximumPerformanceRules.Eligibility,
        val device: MaximumPerformanceRules.Device?,
        val changes: List<MaximumPerformanceRules.Change>,
        val note: MaximumPerformanceRules.Note,
        /**
         * The settings it changed, counted the way the listener counts them: the two refresh
         * preferences are one setting, so this is nine at most where [changes] can be ten.
         * This is the number the line under the switch prints.
         */
        val count: Int,
        val args: List<Any> = emptyList(),
    )

    private val _state = MutableStateFlow(
        State(
            on = false,
            eligibility = MaximumPerformanceRules.Eligibility(eligible = true),
            device = null,
            changes = emptyList(),
            note = MaximumPerformanceRules.Note.NOTHING,
            count = 0,
        ),
    )
    val state: StateFlow<State> = _state.asStateFlow()

    private var prefs: SharedPreferences? = null
    private var context: Context? = null

    /** The plan this session is working from; replaced on every enable and on a rules bump. */
    private var plan: MaximumPerformanceRules.Plan? = null

    /** The reader, swapped by the tests so no test depends on the phone it runs on. */
    internal var factsOf: (Context) -> MaximumPerformanceRules.Facts = {
        MaximumPerformanceFacts.read(it)
    }

    /**
     * Reads the phone and what the settings are, so the row can be drawn — dimmed on a phone
     * that carries everything — before anything is tapped. Called from [AppSettings.init]
     * after [HeavyEffects.install], so the values [HeavyEffects] just wrote are the values this
     * sees and is never given credit for.
     */
    fun install(context: Context, prefs: SharedPreferences) {
        this.prefs = prefs
        this.context = context.applicationContext
        val on = prefs.getBoolean(KEY_ON, false)
        // A start knows nothing until something asks it to read: what the last process decided
        // about this phone is not this one's to keep.
        plan = null
        // Nothing is read here unless it has to be. [install] runs on the main thread of every
        // cold start, for every listener, whether or not they ever touch this switch, and the
        // reader touches the filesystem and the display. A start where the switch is off reads
        // nothing; the row reads the phone once, when it is first drawn ([refresh]), and
        // [enable] reads it again for the decision it makes.
        if (on && prefs.getInt(KEY_RULES, 0) < RULES) {
            // A later build may decide differently; what it decides is applied to the keys this
            // switch still owns, and to nothing else.
            val facts = factsOf(context)
            plan = MaximumPerformanceRules.plan(facts, current(), liquidGlass())
            reapply(facts)
        }
        publish(on)
        Log.i(TAG, "installed: on $on, rules ${prefs.getInt(KEY_RULES, 0)}")
    }

    /**
     * Reads the phone for the row, once, the first time the Performance group is drawn.
     *
     * This is where the profile is decided while the switch is off: the reader is a handful of
     * cheap calls, but they are calls the app should not make at start-up for somebody who
     * never opens the screen, and they are not needed to know that the switch is off.
     */
    fun refresh() {
        if (plan != null) return
        val context = context ?: return
        val facts = factsOf(context)
        plan = MaximumPerformanceRules.plan(facts, current(), liquidGlass())
        publish(prefs?.getBoolean(KEY_ON, false) ?: false)
    }

    /**
     * The preferences were rewritten underneath this object — the one caller is a backup
     * import — so what it knows is stale. The phone is not read again here; the next
     * [refresh] or [enable] reads it, and until then the row shows what the restored
     * preferences say.
     */
    fun reload() {
        val stored = prefs ?: return
        plan = null
        publish(stored.getBoolean(KEY_ON, false))
    }

    /**
     * Turns it on: one read, one plan, one write.
     *
     * A phone that carries everything is not written to at all — the state comes back with
     * `on = false` and the reason, which is what the row shows under the dimmed switch.
     */
    fun enable(): State {
        val prefs = prefs ?: return _state.value
        // Already on: its snapshot is what undoes it, and rewriting would replace the values it
        // is meant to give back. The state is republished rather than returned as it stands,
        // because the preference and the row can disagree after a backup import or a start
        // where nothing was read yet, and a tap must never look like nothing happened.
        if (prefs.getBoolean(KEY_ON, false)) return publish(on = true)
        val context = context ?: return _state.value

        val facts = factsOf(context)
        val plan = MaximumPerformanceRules.plan(facts, current(), liquidGlass())
        this.plan = plan
        if (!plan.eligibility.eligible) return publish(on = false)

        val before = current()
        val editor = prefs.edit()
            .putBoolean(KEY_ON, true)
            .putInt(KEY_RULES, RULES)
            .putString(KEY_NOTE, plan.note.name)
        for (change in plan.changes) {
            editor.putString(beforeKey(change.key), encode(before[change.key] ?: change.key.fallback))
            editor.putString(wroteKey(change.key), encode(change.value))
            put(editor, change.key, change.value)
        }
        editor.apply()
        push(plan.changes)
        Log.i(TAG, "on: ${plan.changes.size} settings written, ${plan.note}")
        return publish(on = true)
    }

    /**
     * Turns it off: every key it still owns goes back to the value it found, in one write.
     *
     * A key somebody changed themselves is left exactly where they put it, and so is one whose
     * stored value no longer matches what the switch wrote — that is the same thing said in the
     * preferences rather than in the flow.
     */
    fun disable(): State {
        val prefs = prefs ?: return _state.value
        val before = current()
        val editor = prefs.edit().putBoolean(KEY_ON, false).remove(KEY_NOTE)
        val restored = mutableListOf<MaximumPerformanceRules.Change>()
        for (key in MaximumPerformanceRules.Key.entries) {
            val was = decode(prefs.getString(beforeKey(key), null)) ?: continue
            val wrote = decode(prefs.getString(wroteKey(key), null)) ?: continue
            editor.remove(beforeKey(key)).remove(wroteKey(key))
            if (before[key] == wrote) {
                put(editor, key, was)
                restored += MaximumPerformanceRules.Change(key, was)
            }
        }
        editor.apply()
        push(restored)
        Log.i(TAG, "off: ${restored.size} settings given back")
        return publish(on = false)
    }

    /**
     * Whether [key]'s current value is the one the switch put there.
     *
     * The row for a setting asks this to decide whether to say "set by Maximum Performance": a
     * value somebody has changed since is theirs, whatever the switch wrote.
     */
    fun owns(key: MaximumPerformanceRules.Key): Boolean {
        val prefs = prefs ?: return false
        if (!prefs.getBoolean(KEY_ON, false)) return false
        val wrote = decode(prefs.getString(wroteKey(key), null)) ?: return false
        return current()[key] == wrote
    }

    /**
     * Re-applies the profile to the keys this switch still owns, after the rules changed under
     * an install that was already on. The previous values are untouched: they are still what
     * turning it off gives back.
     */
    private fun reapply(facts: MaximumPerformanceRules.Facts) {
        val prefs = prefs ?: return
        val fresh = MaximumPerformanceRules.plan(facts, current(), liquidGlass())
        plan = fresh
        val before = current()
        val editor = prefs.edit().putInt(KEY_RULES, RULES)
        val written = mutableListOf<MaximumPerformanceRules.Change>()
        for (change in fresh.changes) {
            val wrote = decode(prefs.getString(wroteKey(change.key), null)) ?: continue
            // Somebody has answered this one since; their value stands and the switch lets go.
            if (before[change.key] != wrote) continue
            editor.putString(wroteKey(change.key), encode(change.value))
            put(editor, change.key, change.value)
            written += change
        }
        editor.apply()
        push(written)
        Log.i(TAG, "re-applied after a rules change: ${written.size} settings")
    }

    /** Every key's value as it stands in the preferences. */
    private fun current(): Map<MaximumPerformanceRules.Key, MaximumPerformanceRules.Value> {
        val stored = prefs ?: return emptyMap()
        return MaximumPerformanceRules.Key.entries.associateWith { key ->
            when (key.kind) {
                MaximumPerformanceRules.Kind.FLAG ->
                    MaximumPerformanceRules.Value.Flag(
                        stored.getBoolean(key.pref, (key.fallback as MaximumPerformanceRules.Value.Flag).on),
                    )
                MaximumPerformanceRules.Kind.NUMBER ->
                    MaximumPerformanceRules.Value.Number(
                        stored.getInt(key.pref, (key.fallback as MaximumPerformanceRules.Value.Number).value),
                    )
                MaximumPerformanceRules.Kind.MODE ->
                    MaximumPerformanceRules.Value.Mode(
                        stored.getString(key.pref, null)
                            ?: (key.fallback as MaximumPerformanceRules.Value.Mode).name,
                    )
            }
        }
    }

    /** Whether the glass is on, which decides whether there is a lens to frost. */
    private fun liquidGlass(): Boolean =
        prefs?.getBoolean(AppSettings.KEY_LIQUID_GLASS, false) ?: false

    /**
     * The changes the switch is still holding: a stored value for a key that has not been
     * answered since. Read back from the preferences rather than from [plan], so a restart
     * shows what was done and a key the listener took back drops out of the count.
     */
    private fun applied(): List<MaximumPerformanceRules.Change> = buildList {
        val stored = prefs ?: return@buildList
        if (!stored.getBoolean(KEY_ON, false)) return@buildList
        val values = current()
        for (key in MaximumPerformanceRules.Key.entries) {
            val wrote = decode(stored.getString(wroteKey(key), null)) ?: continue
            if (values[key] == wrote) add(MaximumPerformanceRules.Change(key, wrote))
        }
    }

    private fun publish(on: Boolean): State {
        val stored = prefs
        val note = stored?.getString(KEY_NOTE, null)
            ?.let { name -> MaximumPerformanceRules.Note.entries.firstOrNull { it.name == name } }
        val changes = if (on) applied() else emptyList()
        val count = MaximumPerformanceRules.settingsIn(changes).size
        val said = note ?: plan?.note ?: MaximumPerformanceRules.Note.NOTHING
        // A switch that is on is never dimmed, whatever this start could read: somebody whose
        // settings were changed has to be able to give them back, and a phone whose memory
        // read failed on this start is not a phone to trap them on.
        val verdict = if (on) {
            MaximumPerformanceRules.Eligibility(eligible = true)
        } else {
            plan?.eligibility ?: MaximumPerformanceRules.Eligibility(eligible = true)
        }
        val state = State(
            on = on,
            eligibility = verdict,
            device = plan?.device,
            changes = changes,
            note = said,
            count = count,
            args = if (said == MaximumPerformanceRules.Note.APPLIED) listOf(count) else emptyList(),
        )
        _state.value = state
        return state
    }

    /**
     * Puts what was written into the settings the app reads, without going through the setters:
     * the preferences are already written, and a setter would write them a second time — and
     * would record the change as the listener's own answer, which it is not.
     */
    private fun push(changes: List<MaximumPerformanceRules.Change>) {
        for (change in changes) {
            when (change.key) {
                MaximumPerformanceRules.Key.LIVE_BACKGROUND ->
                    AppSettings.liveBackground.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.DYNAMIC_BLUR ->
                    AppSettings.reduceDynamicBlur.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.BLEND ->
                    AppSettings.disableBlendEffects.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.LYRICS_BLUR ->
                    AppSettings.lyricsBlur.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.PROGRESSIVE_BLUR ->
                    AppSettings.progressiveBlur.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.GLASS_PERFORMANCE ->
                    AppSettings.glassPerformance.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.ANIMATED_CANVAS ->
                    AppSettings.animatedCanvas.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.AUTOMIX -> {
                    val name = (change.value as MaximumPerformanceRules.Value.Mode).name
                    AppSettings.automixPerformanceMode.value = runCatching {
                        AutomixPerformanceMode.valueOf(name)
                    }.getOrDefault(AutomixPerformanceMode.BALANCED)
                }
                MaximumPerformanceRules.Key.HIGH_PERFORMANCE ->
                    AppSettings.highPerformanceMode.value = (change.value as MaximumPerformanceRules.Value.Flag).on
                MaximumPerformanceRules.Key.REFRESH_RATE ->
                    AppSettings.performanceRefreshRate.value =
                        (change.value as MaximumPerformanceRules.Value.Number).value
            }
        }
    }

    private fun put(
        editor: SharedPreferences.Editor,
        key: MaximumPerformanceRules.Key,
        value: MaximumPerformanceRules.Value,
    ) {
        when (value) {
            is MaximumPerformanceRules.Value.Flag -> editor.putBoolean(key.pref, value.on)
            is MaximumPerformanceRules.Value.Number -> editor.putInt(key.pref, value.value)
            is MaximumPerformanceRules.Value.Mode -> editor.putString(key.pref, value.name)
        }
    }

    /**
     * A stored value, with its type in front.
     *
     * One string rather than three parallel keys: the record has to say both what the value was
     * and what shape it had, and a flag read back as a number would restore a nonsense setting.
     */
    private fun encode(value: MaximumPerformanceRules.Value): String = when (value) {
        is MaximumPerformanceRules.Value.Flag -> "flag:" + value.on
        is MaximumPerformanceRules.Value.Number -> "number:" + value.value
        is MaximumPerformanceRules.Value.Mode -> "mode:" + value.name
    }

    private fun decode(text: String?): MaximumPerformanceRules.Value? = when {
        text == null -> null
        text.startsWith("flag:") -> text.removePrefix("flag:").toBooleanStrictOrNull()
            ?.let { MaximumPerformanceRules.Value.Flag(it) }
        text.startsWith("number:") -> text.removePrefix("number:").toIntOrNull()
            ?.let { MaximumPerformanceRules.Value.Number(it) }
        text.startsWith("mode:") -> MaximumPerformanceRules.Value.Mode(text.removePrefix("mode:"))
        else -> null
    }

    /** Where the value found before the switch wrote over it is kept. */
    private fun beforeKey(key: MaximumPerformanceRules.Key): String = PREFIX + "before_" + key.pref

    /** Where the value the switch itself wrote is kept, which is how it knows a key is still its. */
    private fun wroteKey(key: MaximumPerformanceRules.Key): String = PREFIX + "wrote_" + key.pref

    private const val TAG = "MaxPerformance"
    private const val PREFIX = "maximum_performance_"

    /** Whether the switch is on. */
    const val KEY_ON = PREFIX + "on"

    /** The rules the profile was written under; a later build re-applies once they change. */
    const val KEY_RULES = PREFIX + "rules"

    /** The sentence to show under the switch, kept with the change so a restart still shows it. */
    private const val KEY_NOTE = PREFIX + "note"

    /** The rules [enable] writes by, as they stand in this build. */
    private const val RULES = 1
}
