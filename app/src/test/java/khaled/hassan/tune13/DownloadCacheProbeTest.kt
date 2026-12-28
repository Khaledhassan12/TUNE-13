package khaled.hassan.tune13

import khaled.hassan.tune13.download.batchNeedsSources
import khaled.hassan.tune13.download.downloadBlockedByWifiRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The batch-download decision is answered off the main thread, once.
 *
 * The click handler used to ask `Downloads.servableFromCache` per track twice —
 * once for the Wi-Fi rule and again for the addon notice — and each answer opens
 * the song cache's index and the head of a file. A 300-track playlist was up to
 * 600 file opens on the UI thread before the first row appeared. The probe is
 * one `withContext(Dispatchers.IO)` now, and both questions read its result.
 *
 * The rule itself is a function so it can be tested; where it runs is a property
 * of the source, and is checked here the way `StartupThreadAffinityTest` checks
 * the startup thread.
 */
class DownloadCacheProbeTest {

    private val mainActivity: String by lazy {
        val projectRoot = File(".").canonicalFile
        val path = "app/src/main/java/khaled/hassan/tune13/MainActivity.kt"
        val inApp = File(projectRoot, path)
        (if (inApp.exists()) inApp else File(projectRoot, path.removePrefix("app/"))).readText()
    }

    /** The body of the `startDownload` lambda. */
    private fun startDownloadBody(): String {
        val start = mainActivity.indexOf("val startDownload: (List<Song>, DownloadTarget?) -> Unit")
        assertTrue("startDownload is gone; update this test", start >= 0)
        val end = mainActivity.indexOf("// The Cached songs folder's download buttons.", start)
        assertTrue("the end of startDownload moved; update this test", end > start)
        return mainActivity.substring(start, end)
    }

    @Test
    fun `the cache is probed once for the whole batch`() {
        val body = startDownloadBody()

        assertTrue("the batch is no longer probed at all", body.contains("servableFromCache("))
        assertTrue(
            "one pass answers both questions; two passes is twice the file opens",
            body.split("servableFromCache(").size - 1 == 1,
        )
    }

    @Test
    fun `the cache probe runs off the main thread`() {
        val body = startDownloadBody()
        val probe = body.indexOf("servableFromCache(")
        val offMain = body.indexOf("withContext(Dispatchers.IO)")

        assertTrue("the probe is no longer wrapped in a dispatcher hop", offMain >= 0)
        assertTrue(
            "the probe must sit inside the IO block, not before it",
            offMain < probe,
        )
    }

    @Test
    fun `a batch the cache can serve is not refused by the Wi-Fi rule`() {
        assertFalse(downloadBlockedByWifiRule(songCount = 3, allowedNow = false, servableCount = 3))
        assertTrue(downloadBlockedByWifiRule(songCount = 3, allowedNow = false, servableCount = 0))
        assertFalse("allowed now means the rule has nothing to say", downloadBlockedByWifiRule(3, true, 0))
        assertFalse("an empty batch is not a refusal", downloadBlockedByWifiRule(0, false, 0))
    }

    @Test
    fun `the addon notice is only worked out when something still has to be fetched`() {
        assertFalse(batchNeedsSources(songCount = 4, servableCount = 4))
        assertTrue(batchNeedsSources(songCount = 4, servableCount = 3))
        assertTrue(batchNeedsSources(songCount = 4, servableCount = 0))
    }
}
