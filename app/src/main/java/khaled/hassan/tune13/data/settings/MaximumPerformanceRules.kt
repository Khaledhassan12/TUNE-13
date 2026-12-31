package khaled.hassan.tune13.data.settings

/**
 * What Maximum Performance decides for this phone, in arithmetic that can be checked without
 * a phone.
 *
 * The switch is one pass over numbers the system already has — [MaximumPerformanceFacts] reads
 * them — and this file is the only thing that turns those numbers into settings. Nothing here
 * touches Android, so every branch below is a plain JVM test.
 *
 * What it inherits from [HeavyEffectsRules] is the argument that a phone is judged by what it
 * cannot carry, not by what it is called: the memory facts decide whether the look is
 * affordable, and the core count is used only for the one thing cores actually predict, how
 * many threads background analysis can be given. The frames [HeavyEffects] has already counted
 * are inherited rather than measured again, because the switch has to decide in well under a
 * second and a benchmark is the one thing that cannot be done in that time.
 *
 * Three classes of phone, and the third one is Khaled's: a phone that carries everything is not
 * offered the switch at all. It stays on screen, dimmed, with the reason under it. A switch
 * that disappears reads as a bug; a switch that turns on and changes nothing reads as a lie.
 */
internal object MaximumPerformanceRules {

    /**
     * One setting's value, in the type its preference actually holds.
     *
     * Three shapes rather than `Any`: the applier writes a flag, a number or a mode name, and
     * an `Any` that turned out to be the wrong one would fail on the phone rather than here.
     */
    sealed interface Value {
        data class Flag(val on: Boolean) : Value
        data class Number(val value: Int) : Value
        data class Mode(val name: String) : Value
    }

    /** Which of the three shapes a key's preference holds, so it can be read back untyped. */
    enum class Kind { FLAG, NUMBER, MODE }

    /**
     * A setting as the listener counts it, which is not quite the same as a preference.
     *
     * Raising the refresh rate is one thing somebody turns on, and it takes two preferences to
     * say it — the switch and the rate. Counting preferences would make the line under the
     * switch say ten where the plan, and the person reading it, says nine.
     */
    enum class Setting {
        LIVE_BACKGROUND,
        DYNAMIC_BLUR,
        BLEND,
        LYRICS_BLUR,
        PROGRESSIVE_BLUR,
        GLASS,
        CANVAS,
        ANALYSIS,
        REFRESH,
    }

    /**
     * Every setting the profile is allowed to write, and nothing else.
     *
     * This list is the whole permission the switch has. Audio quality, download quality and the
     * Wi-Fi rule, the cache limit, smart track buffering, the battery exemption, the karaoke
     * stems and the theme are deliberately absent: they are the listener's decisions about
     * money, data, background playback and sound, not performance decisions, and a switch that
     * quietly changed one of them would be the app answering a question nobody asked it.
     *
     * [pref] is the key the setting is stored under. The applier reads and writes these
     * strings, and `MaximumPerformanceTest` checks them against the preferences the app itself
     * writes, so the two cannot drift apart.
     *
     * [fallback] is what the setting is worth when the preference has never been written. It
     * matches the default `AppSettings.readAll` uses, so "no change needed" means the same
     * thing before and after a restart.
     */
    enum class Key(
        val pref: String,
        val kind: Kind,
        val fallback: Value,
        val setting: Setting,
    ) {
        /** The moving colour backdrop behind the player and Home. */
        LIVE_BACKGROUND("live_background", Kind.FLAG, Value.Flag(true), Setting.LIVE_BACKGROUND),

        /** The haze blur behind the status bar, the mini player and the bottom fade. */
        DYNAMIC_BLUR("reduce_dynamic_blur", Kind.FLAG, Value.Flag(false), Setting.DYNAMIC_BLUR),

        /** Blending the artwork's colour into the player's glyphs and the dark menus' rows. */
        BLEND("disable_blend_effects", Kind.FLAG, Value.Flag(false), Setting.BLEND),

        /** Blurring every unfocused lyric line on a screen that also scrolls. */
        LYRICS_BLUR("lyrics_blur", Kind.FLAG, Value.Flag(true), Setting.LYRICS_BLUR),

        /** Blurring what scrolls under the status bar, a Liquid Glass option. */
        PROGRESSIVE_BLUR("progressive_blur", Kind.FLAG, Value.Flag(false), Setting.PROGRESSIVE_BLUR),

        /** Frosting the glass instead of running the lens shader, a Liquid Glass option. */
        GLASS_PERFORMANCE("glass_performance", Kind.FLAG, Value.Flag(false), Setting.GLASS),

        /** The looping video behind the cover art, a second stream beside the audio one. */
        ANIMATED_CANVAS("animated_canvas", Kind.FLAG, Value.Flag(true), Setting.CANVAS),

        /** How many threads Automix's background analysis may use. */
        AUTOMIX(
            "automix_performance_mode",
            Kind.MODE,
            Value.Mode(AutomixPerformanceMode.BALANCED.name),
            Setting.ANALYSIS,
        ),

        /** The switch that asks Android for a sustained refresh rate. */
        HIGH_PERFORMANCE("high_performance_mode", Kind.FLAG, Value.Flag(false), Setting.REFRESH),

        /** The rate [HIGH_PERFORMANCE] asks for, in Hz. */
        REFRESH_RATE("performance_refresh_rate", Kind.NUMBER, Value.Number(120), Setting.REFRESH),
    }

    /**
     * What the system said about this phone, and nothing that had to be measured.
     *
     * Every field is a read the device answers from a field or one binder call. The two that
     * can come back unanswered are marked: [totalMemoryBytes] is zero when the system would not
     * say, and [highestRefreshRate] is zero when no display answered.
     */
    data class Facts(
        val lowRamDevice: Boolean,
        val totalMemoryBytes: Long,
        val memoryClassMb: Int,
        val cores: Int,
        val highestRefreshRate: Int,
        val freeBytes: Long,
        val powerSaveMode: Boolean,
        val thermalSevere: Boolean,
        val drawsSlowly: Boolean,
    ) {
        /** Whether the system answered about memory at all. Nothing is judged without it. */
        val memoryKnown: Boolean get() = totalMemoryBytes > 0

        /** The three figures [HeavyEffectsRules] decides on, so both features share one rule. */
        val memoryFacts: HeavyEffectsRules.Facts
            get() = HeavyEffectsRules.Facts(lowRamDevice, totalMemoryBytes, memoryClassMb)
    }

    /** Which of the three phones this is; null when the system would not say. */
    enum class Device { CONSTRAINED, CAPABLE, VERY_CAPABLE }

    /**
     * A phone sold as 8 GB reports about 7.5 with what the system keeps for itself taken off;
     * a 6 GB one reports about 5.7. Eight gigabytes is where Android stops pushing the app out
     * of memory in the background and the look costs nothing anyone can feel.
     *
     * Memory and the heap, and deliberately not the core count: the same argument
     * [HeavyEffectsRules] makes about drawing applies here — a core count is mostly little
     * cores that do no drawing, and a mid-range phone with eight of them and 8 GB carries
     * Tune 13 perfectly well. Counting cores here would dim the switch on it from the first
     * launch with no way to turn it on.
     */
    const val VERY_CAPABLE_MEMORY_BYTES = 7_000_000_000L

    /** The heap an 8 GB phone hands an app; a smaller one is a build that keeps apps on a diet. */
    const val VERY_CAPABLE_HEAP_MB = 256

    /** Under a gigabyte free is worth saying out loud, even though no setting here uses the disk. */
    const val LOW_STORAGE_BYTES = 1_000_000_000L

    /** Cores from which background analysis can take four threads without starving playback. */
    const val ANALYSIS_CORES_FOR_PERFORMANCE = 8

    /**
     * Whether the switch may be turned on here, and why not when it may not.
     *
     * [Reason] carries the key of the sentence the UI puts under the dimmed switch rather than
     * a boolean, so "not offered" can never be shown without a reason beside it.
     */
    data class Eligibility(val eligible: Boolean, val reason: Reason? = null) {
        enum class Reason(val messageKey: String) {
            /** A phone that carries everything: the switch is dimmed and says so. */
            DEVICE_HANDLES_IT("max_perf_reason_capable"),
        }
    }

    /**
     * The one line under the switch after it has run, and the key of the sentence it uses.
     *
     * The order of these entries is also the order they are preferred in: what could not be
     * read beats what was held back, which beats what was done.
     */
    enum class Note(val messageKey: String) {
        /** The system would not answer, so only the keys that are safe on any phone were set. */
        UNKNOWN("max_perf_note_unknown"),

        /** A phone with the cores for anything and not the memory: the memory won. */
        MEMORY_LIMITED("max_perf_note_memory"),

        /** Battery saver was on, so the refresh rate was left where it was. */
        BATTERY_SAVER("max_perf_note_battery"),

        /** The phone was already running hot, so the refresh rate was left where it was. */
        TOO_HOT("max_perf_note_hot"),

        /** Very little space left. Nothing disk-related changes; the line says so. */
        LOW_STORAGE("max_perf_note_storage"),

        /** Everything the profile wanted was already set. */
        NOTHING("max_perf_note_nothing"),

        /** [Plan.changes] were written; the count is the one argument. */
        APPLIED("max_perf_note_applied"),
    }

    /** One setting to write, with the value to write into it. */
    data class Change(val key: Key, val value: Value)

    /**
     * The settings [changes] touch, each counted once however many preferences say it.
     *
     * This is the number the line under the switch prints. [Change.key] stays the unit the
     * applier writes, so the two never have to agree on anything but [Key.setting].
     */
    fun settingsIn(changes: List<Change>): Set<Setting> = changes.map { it.key.setting }.toSet()

    /**
     * Everything the switch needs to show: what class of phone this is, whether it may be
     * turned on, what turning it on would write, and the line to show afterwards.
     */
    data class Plan(
        val device: Device?,
        val eligibility: Eligibility,
        val changes: List<Change>,
        val note: Note,
        /** The settings [changes] touch, as the listener counts them: nine, not ten. */
        val count: Int,
        val args: List<Any> = emptyList(),
    )

    /** Which phone this is, from the facts alone. Null when the system would not answer. */
    fun deviceOf(facts: Facts): Device? = when {
        // No memory figures at all: the phone has not told us what it is, and a class guessed
        // from nothing would either strip a good phone's look or do nothing useful.
        !facts.memoryKnown -> null
        // What the phone cannot draw beats what it is called: a phone that has already missed
        // frames is constrained however much memory it reports.
        HeavyEffectsRules.reasonsFor(facts.memoryFacts).isNotEmpty() || facts.drawsSlowly ->
            Device.CONSTRAINED
        facts.totalMemoryBytes >= VERY_CAPABLE_MEMORY_BYTES &&
            facts.memoryClassMb >= VERY_CAPABLE_HEAP_MB -> Device.VERY_CAPABLE
        else -> Device.CAPABLE
    }

    /** Whether the switch may be turned on here. */
    fun eligibility(facts: Facts): Eligibility =
        if (deviceOf(facts) == Device.VERY_CAPABLE) {
            Eligibility(eligible = false, reason = Eligibility.Reason.DEVICE_HANDLES_IT)
        } else {
            Eligibility(eligible = true)
        }

    /**
     * The whole decision: the class, the verdict, the settings that differ from [current], and
     * the line to show. [current] is every [Key]'s value as it stands, so a key that is already
     * where the profile wants it is not returned and is never counted as something the switch
     * did.
     */
    fun plan(
        facts: Facts,
        current: Map<Key, Value>,
        liquidGlassOn: Boolean,
    ): Plan {
        val device = deviceOf(facts)
        val wanted = when (device) {
            Device.CONSTRAINED -> constrained(facts, liquidGlassOn)
            Device.CAPABLE -> capable(facts, liquidGlassOn)
            Device.VERY_CAPABLE -> emptyList()
            null -> safeOnly(liquidGlassOn)
        }
        val changes = wanted.filter { current[it.key] != it.value }
        val said = note(facts, device, changes)
        val count = settingsIn(changes).size
        return Plan(
            device = device,
            eligibility = eligibility(facts),
            changes = changes,
            note = said,
            count = count,
            args = if (said == Note.APPLIED) listOf(count) else emptyList(),
        )
    }

    /**
     * The look goes, and the analysis steps aside.
     *
     * Every key here removes work rather than moving it: the mesh stops being redrawn, three
     * blur passes and one colour blend stop running, a video decode stops competing with the
     * audio stream, and the analysis threads stop competing with playback for cores the phone
     * does not have. The glass is only frosted when glass is actually on; with it off there is
     * nothing to frost and the key is left alone.
     */
    private fun constrained(facts: Facts, liquidGlassOn: Boolean): List<Change> = buildList {
        add(Change(Key.LIVE_BACKGROUND, Value.Flag(false)))
        add(Change(Key.DYNAMIC_BLUR, Value.Flag(true)))
        add(Change(Key.BLEND, Value.Flag(true)))
        add(Change(Key.LYRICS_BLUR, Value.Flag(false)))
        add(Change(Key.PROGRESSIVE_BLUR, Value.Flag(false)))
        if (liquidGlassOn) add(Change(Key.GLASS_PERFORMANCE, Value.Flag(true)))
        add(Change(Key.ANIMATED_CANVAS, Value.Flag(false)))
        add(Change(Key.AUTOMIX, Value.Mode(AutomixPerformanceMode.EFFICIENT.name)))
    }

    /**
     * A phone that carries the look keeps it. What changes is the rate the panel is asked for
     * and how many threads analysis may use, which are the two things a phone with headroom
     * can turn into something the listener sees.
     *
     * The rate is left alone while battery saver is on or the phone is already too hot: asking
     * a throttled phone for more frames is how a switch makes a phone worse.
     */
    private fun capable(facts: Facts, liquidGlassOn: Boolean): List<Change> = buildList {
        // Progressive blur is a Liquid Glass option, honoured only while the glass is on. With
        // the glass off it changes nothing anyone can see, so it is left where its owner put it.
        if (liquidGlassOn) add(Change(Key.PROGRESSIVE_BLUR, Value.Flag(false)))
        if (!facts.powerSaveMode && !facts.thermalSevere && facts.highestRefreshRate > 0) {
            add(Change(Key.HIGH_PERFORMANCE, Value.Flag(true)))
            add(Change(Key.REFRESH_RATE, Value.Number(facts.highestRefreshRate)))
        }
        add(
            Change(
                Key.AUTOMIX,
                Value.Mode(
                    if (facts.cores >= ANALYSIS_CORES_FOR_PERFORMANCE) {
                        AutomixPerformanceMode.PERFORMANCE.name
                    } else {
                        AutomixPerformanceMode.BALANCED.name
                    },
                ),
            ),
        )
    }

    /**
     * The keys that are safe on a phone that told us nothing: two that only ever remove a blur
     * pass, and neither of them touches the look, the rate or the analysis budget. Guessing
     * "constrained" would strip a good phone on no evidence; guessing "capable" would raise the
     * rate of one that may not hold it.
     */
    private fun safeOnly(liquidGlassOn: Boolean): List<Change> = buildList {
        add(Change(Key.PROGRESSIVE_BLUR, Value.Flag(false)))
        if (liquidGlassOn) add(Change(Key.GLASS_PERFORMANCE, Value.Flag(true)))
    }

    /**
     * The one line the listener reads. What could not be read is said first, then what was held
     * back and why, then what was done — a phone that was not raised for battery should say
     * that rather than report a count.
     */
    private fun note(facts: Facts, device: Device?, changes: List<Change>): Note = when {
        device == null -> Note.UNKNOWN
        device == Device.CONSTRAINED &&
            changes.isNotEmpty() &&
            facts.cores >= ANALYSIS_CORES_FOR_PERFORMANCE &&
            HeavyEffectsRules.reasonsFor(facts.memoryFacts).isNotEmpty() -> Note.MEMORY_LIMITED
        device == Device.CAPABLE && facts.powerSaveMode -> Note.BATTERY_SAVER
        device == Device.CAPABLE && facts.thermalSevere -> Note.TOO_HOT
        facts.freeBytes in 0 until LOW_STORAGE_BYTES -> Note.LOW_STORAGE
        changes.isEmpty() -> Note.NOTHING
        else -> Note.APPLIED
    }
}
