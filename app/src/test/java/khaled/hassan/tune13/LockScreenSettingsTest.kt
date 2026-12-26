package khaled.hassan.tune13

import android.content.SharedPreferences
import khaled.hassan.tune13.data.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The lock screen block in [AppSettings]: the seven switches the lock screen
 * player reads, their documented defaults, and that a value written through a
 * setter comes back after the block is read off the preference file again.
 *
 * [AppSettings.readLockScreenSettings] is private and [AppSettings] has no
 * reload of its own that does not also want the credentials store, so the
 * block is invoked the way [AppSettings.readAll] invokes it, by reflection.
 * The preferences behind it are the in-memory [FakePrefs] below rather than a
 * device file: this is a JVM test, and the point is the seven keys, not
 * Android's storage.
 */
class LockScreenSettingsTest {

    private lateinit var prefs: FakePrefs

    @Before
    fun setUp() {
        prefs = FakePrefs()
        val field = AppSettings::class.java.getDeclaredField("prefs")
        field.isAccessible = true
        field.set(AppSettings, prefs)
    }

    @Test
    fun emptyPreferencesGiveTheDocumentedDefaults() {
        reload()

        // The player itself is off: it needs a system permission, so it is
        // never on for someone who has not asked for it.
        assertEquals(false, AppSettings.lockScreenPlayer.value)
        assertEquals(false, AppSettings.lockScreenWhenPaused.value)
        // The rest of the card is on: those are how it was designed to look.
        assertEquals(true, AppSettings.lockScreenLargeClock.value)
        assertEquals(true, AppSettings.lockScreenAnimatedArtwork.value)
        assertEquals(true, AppSettings.lockScreenTallArtwork.value)
        assertEquals(true, AppSettings.lockScreenQuickActions.value)
        // Keeping a lock screen awake costs battery, so it is the one that is off.
        assertEquals(false, AppSettings.lockScreenKeepAwake.value)
    }

    @Test
    fun everySetterWritesItsOwnKey() {
        val writes = listOf<Pair<String, (Boolean) -> Unit>>(
            "lock_screen_player" to AppSettings::setLockScreenPlayer,
            "lock_screen_when_paused" to AppSettings::setLockScreenWhenPaused,
            "lock_screen_large_clock" to AppSettings::setLockScreenLargeClock,
            "lock_screen_animated_artwork" to AppSettings::setLockScreenAnimatedArtwork,
            "lock_screen_tall_artwork" to AppSettings::setLockScreenTallArtwork,
            "lock_screen_quick_actions" to AppSettings::setLockScreenQuickActions,
            "lock_screen_keep_awake" to AppSettings::setLockScreenKeepAwake,
        )
        // The default of each, so every setter is called with the value it is not.
        val defaults = listOf(false, false, true, true, true, true, false)
        writes.forEachIndexed { index, (key, setter) ->
            setter(!defaults[index])
            assertEquals("$key was written", !defaults[index], prefs.getBoolean(key, defaults[index]))
        }
    }

    @Test
    fun everySetterSurvivesAReload() {
        AppSettings.setLockScreenPlayer(true)
        AppSettings.setLockScreenWhenPaused(true)
        AppSettings.setLockScreenLargeClock(false)
        AppSettings.setLockScreenAnimatedArtwork(false)
        AppSettings.setLockScreenTallArtwork(false)
        AppSettings.setLockScreenQuickActions(false)
        AppSettings.setLockScreenKeepAwake(true)

        // Back to the defaults in memory only: what the file says has not moved.
        putFlows(false, false, true, true, true, true, false)

        reload()

        assertEquals(true, AppSettings.lockScreenPlayer.value)
        assertEquals(true, AppSettings.lockScreenWhenPaused.value)
        assertEquals(false, AppSettings.lockScreenLargeClock.value)
        assertEquals(false, AppSettings.lockScreenAnimatedArtwork.value)
        assertEquals(false, AppSettings.lockScreenTallArtwork.value)
        assertEquals(false, AppSettings.lockScreenQuickActions.value)
        assertEquals(true, AppSettings.lockScreenKeepAwake.value)
    }

    private fun putFlows(
        player: Boolean,
        whenPaused: Boolean,
        largeClock: Boolean,
        animatedArtwork: Boolean,
        tallArtwork: Boolean,
        quickActions: Boolean,
        keepAwake: Boolean,
    ) {
        AppSettings.lockScreenPlayer.value = player
        AppSettings.lockScreenWhenPaused.value = whenPaused
        AppSettings.lockScreenLargeClock.value = largeClock
        AppSettings.lockScreenAnimatedArtwork.value = animatedArtwork
        AppSettings.lockScreenTallArtwork.value = tallArtwork
        AppSettings.lockScreenQuickActions.value = quickActions
        AppSettings.lockScreenKeepAwake.value = keepAwake
    }

    /** [AppSettings.readLockScreenSettings], which is private to the object. */
    private fun reload() {
        AppSettings::class.java
            .getDeclaredMethod("readLockScreenSettings")
            .apply { isAccessible = true }
            .invoke(AppSettings)
    }

    /** The preference file, in a map: enough of [SharedPreferences] for booleans. */
    private class FakePrefs : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()

        override fun getString(key: String, defValue: String?): String? =
            values[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            values[key] as? MutableSet<String> ?: defValues

        override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue

        override fun getLong(key: String, defValue: Long): Long = values[key] as? Long ?: defValue

        override fun getFloat(key: String, defValue: Float): Float = values[key] as? Float ?: defValue

        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            values[key] as? Boolean ?: defValue

        override fun contains(key: String): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        private inner class Editor : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clear = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor =
                apply { pending[key] = value }

            override fun putStringSet(
                key: String,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = apply { pending[key] = values }

            override fun putInt(key: String, value: Int): SharedPreferences.Editor =
                apply { pending[key] = value }

            override fun putLong(key: String, value: Long): SharedPreferences.Editor =
                apply { pending[key] = value }

            override fun putFloat(key: String, value: Float): SharedPreferences.Editor =
                apply { pending[key] = value }

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
                apply { pending[key] = value }

            override fun remove(key: String): SharedPreferences.Editor =
                apply { removals += key }

            override fun clear(): SharedPreferences.Editor = apply { clear = true }

            override fun commit(): Boolean {
                write()
                return true
            }

            override fun apply() = write()

            private fun write() {
                if (clear) values.clear()
                removals.forEach(values::remove)
                values.putAll(pending)
            }
        }
    }
}
