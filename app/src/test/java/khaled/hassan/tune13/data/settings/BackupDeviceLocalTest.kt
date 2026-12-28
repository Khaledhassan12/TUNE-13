package khaled.hassan.tune13.data.settings

import khaled.hassan.tune13.download.Downloads
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a backup may carry.
 *
 * Everything in the settings file goes into an export except the credentials
 * and the keys that describe *this phone*. The download records are the obvious
 * ones — a backup must not claim a folder of tracks the other phone has not got
 * — and the journal of queued work is the same kind of fact: restore a backup
 * taken mid-queue and the app would start fetching another phone's downloads,
 * while the queue this phone was actually running was cleared with the rest of
 * the file.
 */
class BackupDeviceLocalTest {

    @Test
    fun `the download record is device-local`() {
        assertTrue(Downloads.KEY_SAVED in AppSettings.DEVICE_LOCAL)
        assertTrue(Downloads.KEY_SAVED_METADATA in AppSettings.DEVICE_LOCAL)
        assertTrue(Downloads.KEY_SAVED_COLLECTIONS in AppSettings.DEVICE_LOCAL)
    }

    @Test
    fun `the journal of queued downloads is device-local`() {
        assertTrue(
            "a restore must not bring another phone's queued downloads with it",
            Downloads.KEY_PENDING_JOBS in AppSettings.DEVICE_LOCAL,
        )
    }

    @Test
    fun `the keys are the strings already on every phone`() {
        assertTrue("downloaded_tracks" in AppSettings.DEVICE_LOCAL)
        assertTrue("pending_download_jobs_v1" in AppSettings.DEVICE_LOCAL)
    }

    @Test
    fun `an ordinary setting is not device-local`() {
        assertFalse("theme_mode" in AppSettings.DEVICE_LOCAL)
        assertFalse("equalizer_enabled" in AppSettings.DEVICE_LOCAL)
    }
}
