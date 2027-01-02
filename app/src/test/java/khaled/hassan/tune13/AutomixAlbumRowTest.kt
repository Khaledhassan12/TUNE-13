package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.download.FakePrefs
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/**
 * Settings' "Mix album tracks" switch, at the settings layer: it starts off, so an
 * album runs gapless the way it was mastered, and its one key is written and read
 * the way every other switch's is.
 *
 * The rule the switch feeds is proved next to the planner
 * ([khaled.hassan.tune13.playback.smart.AlbumSequentialTest]); this is the
 * preference side, on the in-memory file the other settings tests use.
 *
 * Ordered by name because the first test reads the default, which the second
 * moves: the object is a singleton and its flow outlives a single test.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AutomixAlbumRowTest {

    private lateinit var prefs: FakePrefs

    @Before
    fun setUp() {
        prefs = FakePrefs()
        val field = AppSettings::class.java.getDeclaredField("prefs")
        field.isAccessible = true
        field.set(AppSettings, prefs)
    }

    @Test
    fun aItStartsOff() {
        // Off, as upstream has it: two tracks in a row from one album are one
        // piece, and the gap in the middle of it is the thing nobody wants.
        assertEquals(false, AppSettings.automixSameAlbum.value)
    }

    @Test
    fun bTurningItOffWritesItsKey() {
        AppSettings.setAutomixSameAlbum(false)

        assertEquals(false, prefs.getBoolean("automix_same_album", false))
        assertEquals(false, AppSettings.automixSameAlbum.value)
    }

    @Test
    fun cTurningItBackOnWritesTheSameKey() {
        AppSettings.setAutomixSameAlbum(false)
        AppSettings.setAutomixSameAlbum(true)

        assertEquals(true, prefs.getBoolean("automix_same_album", false))
        assertEquals(true, AppSettings.automixSameAlbum.value)
    }
}
