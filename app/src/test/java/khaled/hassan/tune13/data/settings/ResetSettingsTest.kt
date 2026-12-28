package khaled.hassan.tune13.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a settings reset must not take.
 *
 * The download records are the sharp edge here: they live in the same
 * preference file as the theme, they are what points at the packages on disk,
 * and the next start deletes every package nothing points at. So a reset that
 * took them reads as "my downloads disappeared overnight", and it is a reset
 * that has to be caught in a test because no screen shows it.
 */
class ResetSettingsTest {

    private val downloadRecords = listOf(
        "downloaded_tracks",
        "downloaded_tracks_metadata",
        "downloaded_collections",
        "pending_download_jobs_v1",
    )

    private val searchHistories = listOf(
        "search_history",
        "addon_search_history",
    )

    @Test
    fun `the download records survive a reset`() {
        val all = downloadRecords.toSet() + setOf("theme_mode", "equalizer_enabled")

        val kept = keysKeptByReset(all)

        downloadRecords.forEach { assertTrue("$it must survive a reset", it in kept) }
    }

    @Test
    fun `the search histories survive a reset`() {
        val all = searchHistories.toSet() + setOf("theme_mode")

        val kept = keysKeptByReset(all)

        searchHistories.forEach { assertTrue("$it must survive a reset", it in kept) }
    }

    @Test
    fun `the replay chapters survive a reset`() {
        val kept = keysKeptByReset(setOf("replay_chapters_2026", "replay_chapters_2025", "theme_mode"))

        assertTrue("replay_chapters_2026" in kept)
        assertTrue("replay_chapters_2025" in kept)
    }

    @Test
    fun `an ordinary setting is not kept`() {
        val kept = keysKeptByReset(setOf("theme_mode", "equalizer_enabled", "downloaded_tracks"))

        assertFalse("theme_mode" in kept)
        assertFalse("equalizer_enabled" in kept)
    }

    @Test
    fun `nothing outside the kept set comes back`() {
        val all = setOf("theme_mode", "downloaded_tracks", "replay_chapters_2026")

        val kept = keysKeptByReset(all)

        assertEquals(RESET_KEEPS + setOf("replay_chapters_2026"), kept)
    }
}
