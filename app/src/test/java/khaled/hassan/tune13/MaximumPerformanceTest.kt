package khaled.hassan.tune13

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.data.settings.AutomixPerformanceMode
import khaled.hassan.tune13.data.settings.MaximumPerformance
import khaled.hassan.tune13.data.settings.MaximumPerformanceFacts
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Facts
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Key
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Note
import khaled.hassan.tune13.data.settings.keysKeptByReset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The switch's edges, which are not arithmetic: what it writes, what it gives back, and what it
 * must never touch. The decisions themselves are checked in [MaximumPerformanceRulesTest],
 * without a phone.
 */
@RunWith(RobolectricTestRunner::class)
// Pinned like the rest of the Robolectric tests here: without it the runner picks the app's
// target SDK, which this Robolectric cannot provide, and every test in the class fails.
@Config(sdk = [34])
class MaximumPerformanceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A settings file of its own, so nothing here can reach the app's real one. */
    private val prefs: SharedPreferences =
        context.getSharedPreferences("maximum_performance_test", Context.MODE_PRIVATE)

    /** Counts the batches: "one write" is a promise the switch makes and this is how it is kept. */
    private class Counting(private val real: SharedPreferences) : SharedPreferences by real {
        var edits = 0
        override fun edit(): SharedPreferences.Editor {
            edits++
            return real.edit()
        }
    }

    private lateinit var counted: Counting

    private val constrained = Facts(
        lowRamDevice = false,
        totalMemoryBytes = 2_000_000_000,
        memoryClassMb = 256,
        cores = 8,
        highestRefreshRate = 60,
        freeBytes = 32_000_000_000,
        powerSaveMode = false,
        thermalSevere = false,
        drawsSlowly = false,
    )

    private val capable = constrained.copy(totalMemoryBytes = 3_700_000_000, highestRefreshRate = 120)

    private val carriesEverything = constrained.copy(totalMemoryBytes = 8_000_000_000, memoryClassMb = 512)

    private val answersNothing = constrained.copy(totalMemoryBytes = 0)

    private val littleMemoryManyCores = constrained.copy(totalMemoryBytes = 2_900_000_000, cores = 8)

    @Before
    fun startFromNothing() {
        prefs.edit().clear().commit()
        counted = Counting(prefs)
        MaximumPerformance.factsOf = { constrained }
    }

    @After
    fun leaveTheRealReader() {
        MaximumPerformance.factsOf = { MaximumPerformanceFacts.read(it) }
    }

    /** Every setting the switch is allowed to hold, as it stands. */
    private fun settings(): Map<String, Any?> {
        val keys = Key.entries.map { it.pref }.toSet()
        return buildMap { for ((key, value) in prefs.all) if (key in keys) put(key, value) }
    }

    private fun seed() {
        prefs.edit()
            .putBoolean("live_background", true)
            .putBoolean("reduce_dynamic_blur", false)
            .putBoolean("disable_blend_effects", false)
            .putBoolean("lyrics_blur", true)
            .putBoolean("progressive_blur", true)
            .putBoolean("glass_performance", false)
            .putBoolean("animated_canvas", true)
            .putString("automix_performance_mode", "BALANCED")
            .putBoolean("high_performance_mode", false)
            .putInt("performance_refresh_rate", 120)
            .commit()
    }

    // ---- what it writes ----

    @Test
    fun oneWriteTurnsItOn() {
        seed()
        MaximumPerformance.install(context, counted)
        counted.edits = 0

        val state = MaximumPerformance.enable()

        assertTrue(state.on)
        assertEquals("the whole profile lands in one batch", 1, counted.edits)
        assertFalse(prefs.getBoolean("live_background", true))
        assertTrue(prefs.getBoolean("reduce_dynamic_blur", false))
        assertTrue(prefs.getBoolean("disable_blend_effects", false))
        assertFalse(prefs.getBoolean("lyrics_blur", true))
        assertFalse(prefs.getBoolean("progressive_blur", true))
        assertFalse(prefs.getBoolean("animated_canvas", true))
        assertEquals("EFFICIENT", prefs.getString("automix_performance_mode", null))
    }

    @Test
    fun turningItOnTwiceWritesNothingTheSecondTime() {
        seed()
        MaximumPerformance.install(context, counted)
        MaximumPerformance.enable()
        counted.edits = 0

        val again = MaximumPerformance.enable()

        assertTrue(again.on)
        assertEquals("a second tap must not replace the values the first one has to give back", 0, counted.edits)
    }

    @Test
    fun aPhoneThatCarriesEverythingIsNeverWrittenTo() {
        seed()
        val before = settings()
        MaximumPerformance.factsOf = { carriesEverything }
        MaximumPerformance.install(context, counted)
        counted.edits = 0

        val state = MaximumPerformance.enable()

        assertFalse("the switch is not offered, so it does not turn on", state.on)
        assertFalse(state.eligibility.eligible)
        assertEquals(MaximumPerformanceRules.Eligibility.Reason.DEVICE_HANDLES_IT, state.eligibility.reason)
        assertEquals("not one setting was touched", 0, counted.edits)
        assertEquals(before, settings())
    }

    // ---- what it gives back ----

    @Test
    fun turningItOffGivesBackExactlyWhatWasThere() {
        seed()
        val before = settings()
        MaximumPerformance.install(context, counted)

        MaximumPerformance.enable()
        MaximumPerformance.disable()

        assertEquals(before, settings())
    }

    @Test
    fun aSettingSomebodyChangesAfterwardsIsNotPutBack() {
        seed()
        MaximumPerformance.install(context, counted)
        MaximumPerformance.enable()
        assertTrue(MaximumPerformance.owns(Key.LIVE_BACKGROUND))

        // The listener turns the mesh back on themselves, through the app's own setter path.
        prefs.edit().putBoolean("live_background", true).commit()
        assertFalse("a value somebody answered is theirs", MaximumPerformance.owns(Key.LIVE_BACKGROUND))

        MaximumPerformance.disable()

        assertTrue("their answer stands", prefs.getBoolean("live_background", false))
        assertTrue("the rest is still given back", prefs.getBoolean("lyrics_blur", false))
    }

    @Test
    fun aProfileThatChangedNothingGivesNothingBack() {
        prefs.edit()
            .putBoolean("live_background", false)
            .putBoolean("reduce_dynamic_blur", true)
            .putBoolean("disable_blend_effects", true)
            .putBoolean("lyrics_blur", false)
            .putBoolean("progressive_blur", false)
            .putBoolean("animated_canvas", false)
            .putString("automix_performance_mode", "EFFICIENT")
            .commit()
        val before = settings()
        MaximumPerformance.install(context, counted)

        val state = MaximumPerformance.enable()
        assertEquals("nothing was needed", Note.NOTHING, state.note)
        assertTrue(state.changes.isEmpty())

        MaximumPerformance.disable()
        assertEquals(before, settings())
    }

    @Test
    fun theKeysItMustNeverTouchAreLeftAlone() {
        val untouched = listOf(
            "audio_quality_wifi",
            "audio_quality_cellular",
            "audio_quality_download",
            "wifi_only_downloads",
            "audio_cache_limit_bytes",
            "smart_track_buffering",
            "stop_on_task_removed",
            "karaoke_feature",
            "theme_mode",
        )
        prefs.edit()
            .putString("audio_quality_wifi", "LOSSLESS")
            .putString("audio_quality_cellular", "HIGH")
            .putString("audio_quality_download", "HIGH")
            .putBoolean("wifi_only_downloads", false)
            .putLong("audio_cache_limit_bytes", 4_000_000_000L)
            .putBoolean("smart_track_buffering", true)
            .putBoolean("stop_on_task_removed", false)
            .putBoolean("karaoke_feature", true)
            .putString("theme_mode", "LIGHT")
            .commit()
        fun guarded(): Map<String, Any?> = buildMap {
            for ((key, value) in prefs.all) if (key in untouched) put(key, value)
        }
        val before = guarded()
        MaximumPerformance.install(context, counted)

        MaximumPerformance.enable()
        MaximumPerformance.disable()

        assertEquals(before, guarded())
    }

    @Test
    fun aPhoneThatAnswersNothingGetsTheSafeKeysOnly() {
        seed()
        prefs.edit().putBoolean("liquid_glass", true).commit()
        MaximumPerformance.factsOf = { answersNothing }
        MaximumPerformance.install(context, counted)

        val state = MaximumPerformance.enable()

        assertEquals(Note.UNKNOWN, state.note)
        assertFalse(prefs.getBoolean("progressive_blur", true))
        assertTrue("there is glass on, so it is frosted", prefs.getBoolean("glass_performance", false))
        assertTrue("the mesh is not touched on a phone that told us nothing", prefs.getBoolean("live_background", true))
        assertFalse(prefs.getBoolean("high_performance_mode", false))
    }

    /**
     * The line prints the settings, not the preferences: the two refresh preferences are one
     * setting, so a phone whose only work was the rate says one, not two.
     */
    @Test
    fun aCapablePhoneCountsItsRefreshPreferencesAsOneSetting() {
        seed()
        prefs.edit()
            .putBoolean("progressive_blur", false)
            .putString("automix_performance_mode", "PERFORMANCE")
            .putInt("performance_refresh_rate", 60)
            .commit()
        MaximumPerformance.factsOf = { capable }
        MaximumPerformance.install(context, counted)

        val state = MaximumPerformance.enable()

        assertTrue("the mesh stays", prefs.getBoolean("live_background", true))
        assertTrue(prefs.getBoolean("high_performance_mode", false))
        assertEquals(120, prefs.getInt("performance_refresh_rate", 0))
        assertEquals("two preferences were written", 2, state.changes.size)
        assertEquals("but they are one setting", 1, state.count)
        assertEquals(listOf(1), state.args)
    }

    // ---- what the app reads back ----

    /**
     * The one place that decides which flow each key lands in. Without this, swapping two
     * branches would turn the mesh off when the listener expected the lyrics blur to go, and
     * every other test here would still pass.
     */
    @Test
    fun everyWrittenPreferenceLandsInTheSettingTheAppReads() {
        seed()
        MaximumPerformance.install(context, counted)
        AppSettings.liveBackground.value = true
        AppSettings.reduceDynamicBlur.value = false
        AppSettings.disableBlendEffects.value = false
        AppSettings.lyricsBlur.value = true
        AppSettings.progressiveBlur.value = true
        AppSettings.animatedCanvas.value = true
        AppSettings.automixPerformanceMode.value = AutomixPerformanceMode.BALANCED

        MaximumPerformance.enable()

        assertFalse(AppSettings.liveBackground.value)
        assertTrue(AppSettings.reduceDynamicBlur.value)
        assertTrue(AppSettings.disableBlendEffects.value)
        assertFalse(AppSettings.lyricsBlur.value)
        assertFalse(AppSettings.progressiveBlur.value)
        assertFalse(AppSettings.animatedCanvas.value)
        assertEquals(AutomixPerformanceMode.EFFICIENT, AppSettings.automixPerformanceMode.value)

        MaximumPerformance.disable()

        assertTrue("the mesh comes back", AppSettings.liveBackground.value)
        assertFalse(AppSettings.reduceDynamicBlur.value)
        assertFalse(AppSettings.disableBlendEffects.value)
        assertTrue(AppSettings.lyricsBlur.value)
        assertTrue(AppSettings.progressiveBlur.value)
        assertTrue(AppSettings.animatedCanvas.value)
        assertEquals(AutomixPerformanceMode.BALANCED, AppSettings.automixPerformanceMode.value)
    }

    // ---- reading the phone only when it is needed ----

    @Test
    fun aStartWithTheSwitchOffReadsNothing() {
        seed()
        var reads = 0
        MaximumPerformance.factsOf = { reads++; constrained }

        MaximumPerformance.install(context, counted)

        assertEquals("no read on a cold start for a switch nobody has turned on", 0, reads)

        MaximumPerformance.refresh()
        assertEquals(1, reads)

        MaximumPerformance.refresh()
        assertEquals("read once per process, not once per frame", 1, reads)
    }

    @Test
    fun aSwitchThatIsOnCanAlwaysBeTurnedOff() {
        seed()
        MaximumPerformance.install(context, counted)
        MaximumPerformance.enable()

        // A start where the phone answers nothing, or a phone that has been judged differently
        // since: the row must never dim a switch that is already on.
        MaximumPerformance.factsOf = { answersNothing }
        MaximumPerformance.reload()
        MaximumPerformance.refresh()

        val state = MaximumPerformance.state.value
        assertTrue(state.on)
        assertTrue("a switch that is on is never dimmed", state.eligibility.eligible)
    }

    @Test
    fun aRestoredBackupShowsTheSwitchOnAndTappingItSaysSo() {
        seed()
        MaximumPerformance.install(context, counted)
        MaximumPerformance.enable()

        // A backup import writes the whole file underneath the app, and the object is told to
        // take it as it now stands.
        MaximumPerformance.reload()

        assertTrue("the row follows the file", MaximumPerformance.state.value.on)
        val tapped = MaximumPerformance.enable()
        assertTrue("tapping it does not go quiet", tapped.on)
        assertTrue("the row is republished from the preferences", tapped.count > 0)
    }

    /** A file that says on with no snapshot behind it must still be a switch somebody can turn off. */
    @Test
    fun aFileThatSaysOnWithNoSnapshotStillShowsOnAndCanBeTurnedOff() {
        seed()
        MaximumPerformance.install(context, counted)

        prefs.edit().putBoolean(MaximumPerformance.KEY_ON, true).commit()
        MaximumPerformance.reload()

        assertTrue(MaximumPerformance.state.value.on)
        assertFalse("nothing is trapped", MaximumPerformance.disable().on)
    }

    // ---- what it says ----

    @Test
    fun theLineItSaidSurvivesARestart() {
        seed()
        MaximumPerformance.factsOf = { littleMemoryManyCores }
        MaximumPerformance.install(context, counted)
        assertEquals(Note.MEMORY_LIMITED, MaximumPerformance.enable().note)

        // The next start of the app.
        MaximumPerformance.install(context, counted)

        val state = MaximumPerformance.state.value
        assertTrue(state.on)
        assertEquals(Note.MEMORY_LIMITED, state.note)
        assertTrue("the count is what it still holds", state.count > 0)
        assertEquals("every setting here is one preference", state.changes.size, state.count)
        assertEquals(
            "the memory line quotes no figure, so it carries no argument",
            emptyList<Any>(),
            state.args,
        )
    }

    @Test
    fun aRulesChangeReappliesOnlyWhatTheSwitchStillOwns() {
        seed()
        MaximumPerformance.install(context, counted)
        MaximumPerformance.enable()
        // The listener takes the lyrics blur back, and a later build brings new rules.
        prefs.edit().putBoolean("lyrics_blur", true).putInt(MaximumPerformance.KEY_RULES, 0).commit()

        MaximumPerformance.install(context, counted)

        assertTrue("their answer stands", prefs.getBoolean("lyrics_blur", true))
        assertFalse("the rest is put back in force", prefs.getBoolean("live_background", true))
        assertEquals(1, prefs.getInt(MaximumPerformance.KEY_RULES, 0))
    }

    @Test
    fun aResetDoesNotKeepTheSwitchOrItsSnapshot() {
        val kept = keysKeptByReset(setOf(MaximumPerformance.KEY_ON, "maximum_performance_wrote_live_background"))

        assertFalse(kept.contains(MaximumPerformance.KEY_ON))
        assertFalse(kept.contains("maximum_performance_wrote_live_background"))
    }
}
