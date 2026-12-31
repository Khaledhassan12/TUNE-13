package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.SearchHistory
import khaled.hassan.tune13.download.FakePrefs
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search history leaving the settings file.
 *
 * The settings file is in Android's Auto Backup, so a build that kept the two
 * histories there copied every search to the listener's Google backup and
 * brought them back on a restore. They have a file of their own now, and this
 * is the move: once, on the first start, and again after any restore that puts
 * the old keys back.
 */
class SearchHistoryMigrationTest {

    private val query = """[{"id":"dQw4w9WgXcQ","title":"Never Gonna Give You Up","type":"SONG","timestamp":1700000000000}]"""

    @Test
    fun `both lists move into the new file and leave the old one`() {
        val settings = FakePrefs()
        settings.edit()
            .putString(SearchHistory.KEY_HISTORY, query)
            .putString(SearchHistory.KEY_ADDON_HISTORY, """["lofi"]""")
            .apply()
        val history = FakePrefs()

        SearchHistory.migrate(settings, history)

        assertEquals(query, history.getString(SearchHistory.KEY_HISTORY, null))
        assertEquals("""["lofi"]""", history.getString(SearchHistory.KEY_ADDON_HISTORY, null))
        assertFalse("a search left in the settings file is a search in the backup", settings.contains(SearchHistory.KEY_HISTORY))
        assertFalse(settings.contains(SearchHistory.KEY_ADDON_HISTORY))
    }

    @Test
    fun `settings that are not history are left alone`() {
        val settings = FakePrefs()
        settings.edit().putString(SearchHistory.KEY_HISTORY, query).putBoolean("eq_enabled", true).apply()
        val history = FakePrefs()

        SearchHistory.migrate(settings, history)

        assertTrue(settings.getBoolean("eq_enabled", false))
    }

    @Test
    fun `a value written since the move wins over the old one`() {
        // The old file can come back after a restore; what has been written
        // since is the current list, and the restored copy must not replace it.
        val settings = FakePrefs()
        settings.edit().putString(SearchHistory.KEY_HISTORY, query).apply()
        val history = FakePrefs()
        history.edit().putString(SearchHistory.KEY_HISTORY, "[]").apply()

        SearchHistory.migrate(settings, history)

        assertEquals("[]", history.getString(SearchHistory.KEY_HISTORY, null))
        assertFalse("the old copy still goes, or it would be restored again", settings.contains(SearchHistory.KEY_HISTORY))
    }

    @Test
    fun `a failed write leaves the history where it was`() {
        // Losing the history to a failed move would be worse than leaving it in
        // a file it should not be in: the next start tries the move again.
        val settings = FakePrefs()
        settings.edit().putString(SearchHistory.KEY_HISTORY, query).apply()
        val history = RefusingPrefs(FakePrefs())

        SearchHistory.migrate(settings, history)

        assertEquals(query, settings.getString(SearchHistory.KEY_HISTORY, null))
        assertNull(history.getString(SearchHistory.KEY_HISTORY, null))
    }

    @Test
    fun `nothing to move is not a write`() {
        val settings = FakePrefs()
        settings.edit().putString(SearchHistory.KEY_HISTORY, query).apply()
        val history = FakePrefs()

        SearchHistory.migrate(settings, history)
        val writesAfterFirstMove = history.writes
        SearchHistory.migrate(settings, history)

        assertEquals("a second start has nothing left to move", writesAfterFirstMove, history.writes)
    }

    /** A store whose commit never lands, so the failure path can be walked. */
    private class RefusingPrefs(private val delegate: SharedPreferences) : SharedPreferences by delegate {
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor by delegate.edit() {
            override fun commit(): Boolean = false
        }
    }
}
