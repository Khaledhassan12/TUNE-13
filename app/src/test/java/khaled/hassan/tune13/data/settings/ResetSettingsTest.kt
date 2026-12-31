package khaled.hassan.tune13.data.settings

import khaled.hassan.tune13.download.Downloads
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
 *
 * The literals below are deliberate. The keep list reads the keys from
 * [Downloads] so it cannot drift from it, and these assertions pin the strings
 * those constants hold, so renaming a key fails here instead of quietly leaving
 * the records unprotected.
 *
 * The search history used to be on the keep list because it shared this file.
 * It has a file of its own since 1.22.0 (see [SearchHistory.PREFS]) and a reset
 * never opens that file, so the keys are asserted to be *off* the keep list: a
 * keep that no longer keeps anything hides the day somebody moves the history
 * back.
 */
class ResetSettingsTest {

    @Test
    fun `the kept set names the keys Downloads writes`() {
        assertTrue(Downloads.KEY_SAVED in RESET_KEEPS)
        assertTrue(Downloads.KEY_SAVED_METADATA in RESET_KEEPS)
        assertTrue(Downloads.KEY_SAVED_COLLECTIONS in RESET_KEEPS)
        assertTrue(Downloads.KEY_PENDING_JOBS in RESET_KEEPS)
    }

    @Test
    fun `the search history is not in the file a reset clears`() {
        assertTrue(
            "the history shares the settings file again, so a reset takes it",
            SearchHistory.PREFS != "tune13_settings",
        )
        assertFalse(SearchHistory.KEY_HISTORY in RESET_KEEPS)
        assertFalse(SearchHistory.KEY_ADDON_HISTORY in RESET_KEEPS)
    }

    @Test
    fun `the download keys are still the strings already on every phone`() {
        assertEquals("downloaded_tracks", Downloads.KEY_SAVED)
        assertEquals("downloaded_tracks_metadata", Downloads.KEY_SAVED_METADATA)
        assertEquals("downloaded_collections", Downloads.KEY_SAVED_COLLECTIONS)
        assertEquals("pending_download_jobs_v1", Downloads.KEY_PENDING_JOBS)
    }

    @Test
    fun `the search history keys are still the strings already on every phone`() {
        assertEquals("search_history", SearchHistory.KEY_HISTORY)
        assertEquals("addon_search_history", SearchHistory.KEY_ADDON_HISTORY)
    }

    @Test
    fun `the download records survive a reset`() {
        val all = setOf(
            Downloads.KEY_SAVED,
            Downloads.KEY_SAVED_METADATA,
            Downloads.KEY_SAVED_COLLECTIONS,
            Downloads.KEY_PENDING_JOBS,
            "theme_mode",
            "equalizer_enabled",
        )

        val kept = keysKeptByReset(all)

        listOf(
            Downloads.KEY_SAVED,
            Downloads.KEY_SAVED_METADATA,
            Downloads.KEY_SAVED_COLLECTIONS,
            Downloads.KEY_PENDING_JOBS,
        ).forEach { assertTrue("$it must survive a reset", it in kept) }
    }

    @Test
    fun `the replay chapters survive a reset`() {
        val kept = keysKeptByReset(setOf("replay_chapters_2026", "replay_chapters_2025", "theme_mode"))

        assertTrue("replay_chapters_2026" in kept)
        assertTrue("replay_chapters_2025" in kept)
    }

    @Test
    fun `an ordinary setting is not kept`() {
        val kept = keysKeptByReset(setOf("theme_mode", "equalizer_enabled", Downloads.KEY_SAVED))

        assertFalse("theme_mode" in kept)
        assertFalse("equalizer_enabled" in kept)
    }

    @Test
    fun `nothing outside the kept set comes back`() {
        val all = setOf("theme_mode", Downloads.KEY_SAVED, "replay_chapters_2026")

        val kept = keysKeptByReset(all)

        assertEquals(RESET_KEEPS + setOf("replay_chapters_2026"), kept)
    }

    @Test
    fun `the onboarding flag survives a reset`() {
        val kept = keysKeptByReset(setOf(AppSettings.KEY_ONBOARDING_COMPLETE, "theme_mode"))

        assertTrue("the first-run flow is not a setting", AppSettings.KEY_ONBOARDING_COMPLETE in RESET_KEEPS)
        assertTrue("onboarding_complete" in kept)
        assertFalse("theme_mode" in kept)
    }
}
