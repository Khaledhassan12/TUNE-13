package khaled.hassan.tune13

import khaled.hassan.tune13.data.AppUpdateChecker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the update check gets the version it compares against.
 *
 * TUNE 13 publishes one rolling release, always tagged `release-latest`, so
 * the tag answers nothing on its own: the version travels in a `version.json`
 * asset beside the APK. The tag and the release's title are only for a release
 * put up by hand without that file, and every one of those answers is checked
 * here rather than hoped for — a check that cannot see a version is a button
 * that can only ever say "could not check".
 */
class UpdateVersionTest {

    private fun release(
        tag: String,
        name: String = "TUNE 13 — latest release",
        assets: String = "[]",
    ): JsonObject = Json.parseToJsonElement(
        """{"tag_name":"$tag","name":"$name","assets":$assets}""",
    ).jsonObject

    private fun assets(vararg names: String): String = names.joinToString(
        prefix = "[",
        postfix = "]",
    ) { name ->
        """{"name":"$name","browser_download_url":"https://example.invalid/$name"}"""
    }

    @Test
    fun `the version file beside the apk is what is read`() {
        val version = AppUpdateChecker.versionOf(
            release("release-latest", assets = assets("TUNE-13-release.apk", "version.json")),
        ) { """{"versionName":"1.12.0"}""" }

        assertEquals("1.12.0", version)
    }

    @Test
    fun `a version-shaped tag answers when the release carries no version file`() {
        val version = AppUpdateChecker.versionOf(release("v1.12.0")) { null }

        assertEquals("1.12.0", version)
    }

    @Test
    fun `a version in the title answers when neither of the others does`() {
        val version = AppUpdateChecker.versionOf(
            release("release-latest", name = "TUNE 13 1.12.0"),
        ) { null }

        assertEquals("1.12.0", version)
    }

    @Test
    fun `a rolling tag and a title with no version in them answer nothing`() {
        assertNull(AppUpdateChecker.versionOf(release("release-latest")) { null })
    }

    @Test
    fun `a version file that cannot be read falls through to the tag`() {
        val version = AppUpdateChecker.versionOf(
            release("v1.12.0", assets = assets("version.json")),
        ) { "not json at all" }

        assertEquals("1.12.0", version)
    }

    @Test
    fun `a version file the network could not fetch falls through to the tag`() {
        val version = AppUpdateChecker.versionOf(
            release("v1.12.0", assets = assets("version.json")),
        ) { null }

        assertEquals("1.12.0", version)
    }

    @Test
    fun `a version file with an empty name answers nothing`() {
        val version = AppUpdateChecker.versionOf(
            release("release-latest", assets = assets("version.json")),
        ) { """{"versionName":"  "}""" }

        assertNull(version)
    }

    @Test
    fun `the comparison answers the way a user reads it`() {
        // The newest version already installed.
        assertFalse(AppUpdateChecker.isNewer("1.12.0", "1.12.0"))
        // A release older than what is on the phone.
        assertFalse(AppUpdateChecker.isNewer("1.11.0", "1.12.0"))
        // A newer release.
        assertTrue(AppUpdateChecker.isNewer("1.12.1", "1.12.0"))
        // Numbers compare as numbers: 1.10 is after 1.9, not before it.
        assertTrue(AppUpdateChecker.isNewer("1.10.0", "1.9.0"))
        // A test build gives way to the release with its own numbers.
        assertTrue(AppUpdateChecker.isNewer("1.12.0", "1.12.0-beta2"))
    }

    @Test
    fun `version numbers are read out of text`() {
        assertEquals("1.12.0", AppUpdateChecker.versionFromText("v1.12.0"))
        assertEquals("1.12", AppUpdateChecker.versionFromText("TUNE 13 1.12"))
        assertNull(AppUpdateChecker.versionFromText("release-latest"))
        assertNull(AppUpdateChecker.versionFromText("TUNE 13 — latest release"))
        assertNull(AppUpdateChecker.versionFromText(null))
    }
}
