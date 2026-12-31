package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.AutomixPerformanceMode
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Change
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Device
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Facts
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Key
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Note
import khaled.hassan.tune13.data.settings.MaximumPerformanceRules.Value
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What Maximum Performance decides for a phone, and — more to the point — when it must decide
 * nothing at all.
 *
 * The second half matters more. A phone that is turned plain for no reason is a phone whose
 * owner lost the app's look without asking, and a phone that is offered a switch which cannot
 * help it is a switch that lies. Most of these cases are phones that report something ordinary
 * and have to be left exactly as they are.
 */
class MaximumPerformanceRulesTest {

    private fun facts(
        lowRam: Boolean = false,
        memoryGb: Double = 4.0,
        heapMb: Int = 256,
        cores: Int = 8,
        refresh: Int = 120,
        freeGb: Double = 32.0,
        saver: Boolean = false,
        hot: Boolean = false,
        slow: Boolean = false,
    ) = Facts(
        lowRamDevice = lowRam,
        totalMemoryBytes = (memoryGb * 1_000_000_000).toLong(),
        memoryClassMb = heapMb,
        cores = cores,
        highestRefreshRate = refresh,
        freeBytes = (freeGb * 1_000_000_000).toLong(),
        powerSaveMode = saver,
        thermalSevere = hot,
        drawsSlowly = slow,
    )

    /** Every key at the value the app ships it with, with the named ones changed. */
    private fun current(vararg overrides: Pair<Key, Value>): Map<Key, Value> =
        Key.entries.associateWith { it.fallback } + overrides.toMap()

    private fun plan(
        facts: Facts,
        current: Map<Key, Value> = current(),
        liquidGlassOn: Boolean = false,
    ) = MaximumPerformanceRules.plan(facts, current, liquidGlassOn)

    private fun keys(plan: MaximumPerformanceRules.Plan): List<Key> = plan.changes.map { it.key }

    // ---- which phone is this ----

    @Test
    fun aPhoneThatCarriesEverythingIsNotOfferedTheSwitch() {
        val plan = plan(facts(memoryGb = 8.0, heapMb = 512))

        assertEquals(Device.VERY_CAPABLE, plan.device)
        assertFalse(plan.eligibility.eligible)
        assertEquals(
            MaximumPerformanceRules.Eligibility.Reason.DEVICE_HANDLES_IT,
            plan.eligibility.reason,
        )
        assertEquals("nothing is written on a phone the switch is not offered to", emptyList<Change>(), plan.changes)
    }

    /** The dimmed switch has to say why, so the verdict carries the key of that sentence. */
    @Test
    fun theDimmedSwitchCarriesTheKeyOfItsReason() {
        val reason = MaximumPerformanceRules.eligibility(facts(memoryGb = 8.0, heapMb = 512)).reason

        assertEquals("max_perf_reason_capable", reason?.messageKey)
    }

    /**
     * The gate is memory and the heap. A core count is mostly little cores that do no drawing,
     * and dimming the switch on a mid-range phone because of it would be the app arguing with
     * a phone that carries Tune 13 perfectly well.
     */
    @Test
    fun aPhoneWithTheMemoryCarriesItWhateverItsCoreCount() {
        assertEquals(Device.VERY_CAPABLE, plan(facts(memoryGb = 8.0, heapMb = 512, cores = 6)).device)
    }

    /**
     * Progressive blur is a Liquid Glass option. On a capable phone with the glass off there is
     * nothing to see, so it is left where its owner put it rather than being switched off to
     * make a number look bigger.
     */
    @Test
    fun aCapablePhoneKeepsItsProgressiveBlurUnlessTheGlassIsOn() {
        val blurOn = current(Key.PROGRESSIVE_BLUR to Value.Flag(true))

        val withGlass = plan(facts(memoryGb = 3.7), blurOn, liquidGlassOn = true)
        val without = plan(facts(memoryGb = 3.7), blurOn, liquidGlassOn = false)

        assertEquals(
            Value.Flag(false),
            withGlass.changes.first { it.key == Key.PROGRESSIVE_BLUR }.value,
        )
        assertTrue(
            "with the glass off there is nothing to see: ${keys(without)}",
            without.changes.none { it.key == Key.PROGRESSIVE_BLUR },
        )
    }

    @Test
    fun aFourGigabytePhoneIsOfferedItAndKeepsItsLook() {
        val plan = plan(facts(memoryGb = 3.7, refresh = 144))

        assertEquals(Device.CAPABLE, plan.device)
        assertTrue(plan.eligibility.eligible)
        assertTrue(
            "a capable phone keeps the mesh, the blurs and the canvas: ${keys(plan)}",
            keys(plan).none {
                it == Key.LIVE_BACKGROUND || it == Key.DYNAMIC_BLUR || it == Key.BLEND ||
                    it == Key.LYRICS_BLUR || it == Key.ANIMATED_CANVAS || it == Key.GLASS_PERFORMANCE
            },
        )
        assertTrue(keys(plan).contains(Key.HIGH_PERFORMANCE))
        assertEquals(Value.Number(144), plan.changes.first { it.key == Key.REFRESH_RATE }.value)
    }

    @Test
    fun aTwoGigabytePhoneGetsTheLightProfile() {
        // The progressive blur is on, which is the one key the profile has to turn off by hand.
        val plan = plan(
            facts(memoryGb = 1.9, refresh = 60),
            current(Key.PROGRESSIVE_BLUR to Value.Flag(true)),
        )

        assertEquals(Device.CONSTRAINED, plan.device)
        assertEquals(
            listOf(
                Key.LIVE_BACKGROUND,
                Key.DYNAMIC_BLUR,
                Key.BLEND,
                Key.LYRICS_BLUR,
                Key.PROGRESSIVE_BLUR,
                Key.ANIMATED_CANVAS,
                Key.AUTOMIX,
            ),
            keys(plan),
        )
        assertFalse("a constrained phone is never raised", keys(plan).contains(Key.HIGH_PERFORMANCE))
        assertEquals(Value.Mode(AutomixPerformanceMode.EFFICIENT.name), plan.changes.first { it.key == Key.AUTOMIX }.value)
    }

    @Test
    fun aBuildAndroidCallsLowOnRamIsConstrainedHoweverMuchMemoryItReports() {
        assertEquals(Device.CONSTRAINED, plan(facts(lowRam = true, memoryGb = 8.0, heapMb = 512)).device)
    }

    @Test
    fun aPhoneThatHasAlreadyMissedFramesIsConstrainedWhateverItIsCalled() {
        assertEquals(Device.CONSTRAINED, plan(facts(memoryGb = 8.0, heapMb = 512, slow = true)).device)
    }

    // ---- the five ambiguous cases ----

    @Test
    fun fastCoresDoNotRescueLittleMemory() {
        val plan = plan(facts(memoryGb = 2.9, cores = 8))

        assertEquals(Device.CONSTRAINED, plan.device)
        assertEquals(Note.MEMORY_LIMITED, plan.note)
        assertTrue(plan.changes.none { it.key == Key.HIGH_PERFORMANCE || it.key == Key.REFRESH_RATE })
    }

    @Test
    fun aFullDiskIsSaidOutLoudAndChangesNothing() {
        val full = plan(facts(memoryGb = 3.7, freeGb = 0.5))
        val roomy = plan(facts(memoryGb = 3.7))

        assertEquals(Note.LOW_STORAGE, full.note)
        assertEquals("the disk is read to be said, never to be changed", roomy.changes, full.changes)
    }

    @Test
    fun aPhoneThatAnswersNothingGetsOnlyTheKeysThatAreSafeWithoutIt() {
        val plan = plan(
            facts(memoryGb = 0.0),
            current(Key.PROGRESSIVE_BLUR to Value.Flag(true)),
        )

        assertNull(plan.device)
        assertEquals(Note.UNKNOWN, plan.note)
        assertTrue("the switch is still offered, it just does less", plan.eligibility.eligible)
        assertEquals(listOf(Key.PROGRESSIVE_BLUR), keys(plan))
        assertTrue(
            "nothing that changes the look, the rate or the analysis budget",
            plan.changes.none {
                it.key == Key.LIVE_BACKGROUND || it.key == Key.ANIMATED_CANVAS ||
                    it.key == Key.HIGH_PERFORMANCE || it.key == Key.AUTOMIX
            },
        )
    }

    @Test
    fun theSafeKeysIncludeTheGlassWhenTheGlassIsOn() {
        val plan = plan(
            facts(memoryGb = 0.0),
            current(Key.PROGRESSIVE_BLUR to Value.Flag(true)),
            liquidGlassOn = true,
        )

        assertEquals(listOf(Key.PROGRESSIVE_BLUR, Key.GLASS_PERFORMANCE), keys(plan))
        assertEquals(Value.Flag(true), plan.changes.last().value)
    }

    @Test
    fun batterySaverKeepsTheRefreshRateWhereItIs() {
        val plan = plan(facts(memoryGb = 3.7, saver = true))

        assertEquals(Note.BATTERY_SAVER, plan.note)
        assertTrue(plan.changes.none { it.key == Key.HIGH_PERFORMANCE || it.key == Key.REFRESH_RATE })
        assertTrue("the rest of the profile still applies", keys(plan).contains(Key.AUTOMIX))
    }

    @Test
    fun aPhoneAlreadyRunningHotIsNotAskedForMoreFrames() {
        val plan = plan(facts(memoryGb = 3.7, hot = true))

        assertEquals(Note.TOO_HOT, plan.note)
        assertTrue(plan.changes.none { it.key == Key.HIGH_PERFORMANCE || it.key == Key.REFRESH_RATE })
    }

    @Test
    fun aPanelThatReportsNoModesIsNotRaised() {
        val plan = plan(facts(memoryGb = 3.7, refresh = 0))

        assertTrue(plan.changes.none { it.key == Key.HIGH_PERFORMANCE || it.key == Key.REFRESH_RATE })
        assertEquals(Note.APPLIED, plan.note)
    }

    @Test
    fun aPhoneAlreadySetTheWayTheProfileWantsHasNothingToChange() {
        val light = mapOf(
            Key.LIVE_BACKGROUND to Value.Flag(false),
            Key.DYNAMIC_BLUR to Value.Flag(true),
            Key.BLEND to Value.Flag(true),
            Key.LYRICS_BLUR to Value.Flag(false),
            Key.PROGRESSIVE_BLUR to Value.Flag(false),
            Key.ANIMATED_CANVAS to Value.Flag(false),
            Key.AUTOMIX to Value.Mode(AutomixPerformanceMode.EFFICIENT.name),
        )

        val plan = plan(facts(memoryGb = 1.9), current(*light.toList().toTypedArray()))

        assertEquals(emptyList<Change>(), plan.changes)
        assertEquals(Note.NOTHING, plan.note)
    }

    // ---- what the profile writes ----

    @Test
    fun theGlassIsOnlyFrostedWhenThereIsGlassToFrost() {
        val off = plan(facts(memoryGb = 1.9), liquidGlassOn = false)
        val on = plan(facts(memoryGb = 1.9), liquidGlassOn = true)

        assertTrue(off.changes.none { it.key == Key.GLASS_PERFORMANCE })
        assertEquals(Value.Flag(true), on.changes.first { it.key == Key.GLASS_PERFORMANCE }.value)
    }

    @Test
    fun theAnalysisThreadsFollowTheCoresAndTheClass() {
        fun automix(plan: MaximumPerformanceRules.Plan): Value =
            plan.changes.first { it.key == Key.AUTOMIX }.value

        assertEquals(
            Value.Mode(AutomixPerformanceMode.PERFORMANCE.name),
            automix(plan(facts(memoryGb = 3.7, cores = 8))),
        )
        assertEquals(
            "six cores are not enough for four analysis threads",
            Value.Mode(AutomixPerformanceMode.BALANCED.name),
            automix(
                plan(
                    facts(memoryGb = 3.7, cores = 6),
                    current(Key.AUTOMIX to Value.Mode(AutomixPerformanceMode.EFFICIENT.name)),
                ),
            ),
        )
        assertEquals(
            Value.Mode(AutomixPerformanceMode.EFFICIENT.name),
            automix(plan(facts(memoryGb = 1.9, cores = 8))),
        )
    }

    @Test
    fun theRefreshRateIsTheHighestThePanelReports() {
        val plan = plan(facts(memoryGb = 3.7, refresh = 144))

        assertEquals(Value.Number(144), plan.changes.first { it.key == Key.REFRESH_RATE }.value)
    }

    /**
     * Raising the rate is one setting written through two preferences. The line under the
     * switch says nine, not ten, so the count the profile reports is the settings it changed
     * rather than the preferences it wrote.
     */
    @Test
    fun theTwoRefreshPreferencesCountAsOneSetting() {
        val plan = plan(facts(memoryGb = 3.7, refresh = 144))

        assertEquals(
            "the switch and its rate are two preferences",
            listOf(Key.HIGH_PERFORMANCE, Key.REFRESH_RATE),
            plan.changes.filter { it.key.setting == MaximumPerformanceRules.Setting.REFRESH }.map { it.key },
        )
        assertEquals(3, plan.changes.size)
        assertEquals(2, plan.count)
        assertEquals(listOf(2), plan.args)
    }

    @Test
    fun theCountIsNeverMoreThanNineHoweverManyPreferencesChange() {
        val phones = listOf(
            facts(memoryGb = 1.9),
            facts(memoryGb = 3.7, refresh = 144),
            facts(memoryGb = 0.0),
        )

        phones.forEach { phone ->
            val plan = plan(phone, liquidGlassOn = true)
            assertTrue("${plan.count} settings on a ${plan.device}", plan.count <= 9)
            assertEquals(plan.count, MaximumPerformanceRules.settingsIn(plan.changes).size)
        }
    }

    @Test
    fun theLineCountsWhatWasActuallyWritten() {
        // Four cores, so this is a phone the memory alone holds back rather than the one the
        // memory-limited line is for.
        val plan = plan(facts(memoryGb = 1.9, cores = 4))

        assertEquals(Note.APPLIED, plan.note)
        assertEquals(listOf(plan.count), plan.args)
    }

    @Test
    fun noKeyIsEverWrittenTwice() {
        val phones = listOf(
            facts(memoryGb = 1.9),
            facts(memoryGb = 3.7),
            facts(memoryGb = 0.0),
            facts(memoryGb = 8.0, heapMb = 512),
        )

        phones.forEach { phone ->
            val written = keys(plan(phone, liquidGlassOn = true))
            assertEquals("$phone wrote a key twice: $written", written.size, written.distinct().size)
        }
    }

    /**
     * The whole permission the switch has, as one list. Everything not named here — the sound,
     * the downloads, the cache, the buffering, the battery exemption, the karaoke stems and the
     * theme — is somebody's decision about money, data, background playback or sound, and no
     * profile has any business rewriting it.
     */
    @Test
    fun theProfileCanOnlyEverTouchTheseTenPreferences() {
        assertEquals(
            setOf(
                "live_background",
                "reduce_dynamic_blur",
                "disable_blend_effects",
                "lyrics_blur",
                "progressive_blur",
                "glass_performance",
                "animated_canvas",
                "automix_performance_mode",
                "high_performance_mode",
                "performance_refresh_rate",
            ),
            Key.entries.map { it.pref }.toSet(),
        )
    }

    @Test
    fun everyKeySaysWhichShapeItsPreferenceHolds() {
        Key.entries.forEach { key ->
            when (key.fallback) {
                is Value.Flag -> assertEquals("${key.pref} is stored as a flag", MaximumPerformanceRules.Kind.FLAG, key.kind)
                is Value.Number -> assertEquals("${key.pref} is stored as a number", MaximumPerformanceRules.Kind.NUMBER, key.kind)
                is Value.Mode -> assertEquals("${key.pref} is stored as a mode name", MaximumPerformanceRules.Kind.MODE, key.kind)
            }
        }
    }
}
