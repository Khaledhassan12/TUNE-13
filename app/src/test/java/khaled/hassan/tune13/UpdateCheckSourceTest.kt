package khaled.hassan.tune13

import khaled.hassan.tune13.data.AppUpdateChecker
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the update check gets its answer, and what it says when it cannot get
 * one.
 *
 * The check used to be answered by GitHub's API alone, and that is what broke
 * it on his phone: 60 unauthenticated API requests an hour per address, shared
 * with everyone else on the same carrier address, so the answer was a refusal
 * and the app told an online listener to check their connection. The version
 * now comes off the release asset, the API is only asked for the notes, and a
 * refusal is reported as a refusal.
 *
 * Each of those is checked here rather than hoped for, against recorded answers
 * instead of GitHub.
 */
class UpdateCheckSourceTest {

    private val current = "1.21.4"
    private val phone = "TUNE-13-"
    private val abis = listOf("arm64-v8a")

    private val releaseWithoutNotes: JsonObject = Json.parseToJsonElement(
        """
        {
          "tag_name": "release-latest",
          "name": "TUNE 13 — latest release",
          "html_url": "https://github.com/Khaledhassan12/TUNE-13/releases/tag/release-latest",
          "assets": []
        }
        """.trimIndent(),
    ).jsonObject

    private fun refused(reason: AppUpdateChecker.Failure): Nothing =
        throw AppUpdateChecker.CheckFailure(reason)

    @Test
    fun `the check succeeds when the api refuses but the version asset answers`(): Unit = runBlocking {
        val look = AppUpdateChecker.look(
            fetchVersion = { """{"versionName":"1.21.5"}""" },
            fetchRelease = { refused(AppUpdateChecker.Failure.RATE_LIMITED) },
            currentVersion = current,
            prefix = phone,
            supportedAbis = abis,
        )

        assertTrue("a refused API call is not a failed check", look is AppUpdateChecker.Look.Newer)
        look as AppUpdateChecker.Look.Newer
        assertEquals("1.21.5", look.version)
        assertNull("the notes are the part the API would have added", look.notes)
        assertEquals(
            "the APK's own published address, without asking the API for it",
            "https://github.com/Khaledhassan12/TUNE-13/releases/download/release-latest/TUNE-13-release.apk",
            look.apkUrl,
        )
    }

    @Test
    fun `a check that could not ask is failed, never up to date`(): Unit = runBlocking {
        val look = AppUpdateChecker.look(
            fetchVersion = { refused(AppUpdateChecker.Failure.RATE_LIMITED) },
            fetchRelease = { refused(AppUpdateChecker.Failure.RATE_LIMITED) },
            currentVersion = current,
            prefix = phone,
            supportedAbis = abis,
        )

        assertEquals(AppUpdateChecker.Look.Failed(AppUpdateChecker.Failure.RATE_LIMITED), look)

        // The same answer has to reach the screens: a rate-limited check is
        // Failed, and the row can then say why instead of blaming a connection
        // that was never the problem.
        assertEquals(AppUpdateChecker.Outcome.FAILED, AppUpdateChecker.recordLook(look))
        assertEquals(
            AppUpdateChecker.Status.Failed(AppUpdateChecker.Failure.RATE_LIMITED),
            AppUpdateChecker.status.value,
        )
    }

    @Test
    fun `a failed look keeps the answer it already had`(): Unit = runBlocking {
        AppUpdateChecker.recordLook(
            AppUpdateChecker.Look.Newer(
                version = "1.21.5",
                releaseUrl = "https://github.com/Khaledhassan12/TUNE-13/releases",
                notes = null,
                apkUrl = null,
                apkSha256 = null,
                apkSize = null,
            ),
        )
        AppUpdateChecker.recordLook(AppUpdateChecker.Look.Failed(AppUpdateChecker.Failure.REFUSED))

        assertEquals(
            "a refusal is no reason to forget the newest version the app knows about",
            "1.21.5",
            AppUpdateChecker.available.value?.version,
        )
        assertEquals(
            AppUpdateChecker.Status.Failed(AppUpdateChecker.Failure.REFUSED),
            AppUpdateChecker.status.value,
        )

        // Leave the object as the other tests expect to find it.
        AppUpdateChecker.recordLook(AppUpdateChecker.Look.UpToDate)
    }

    @Test
    fun `notes the api could not supply do not suppress the update`(): Unit = runBlocking {
        val look = AppUpdateChecker.look(
            fetchVersion = { """{"versionName":"1.21.5"}""" },
            fetchRelease = { releaseWithoutNotes },
            currentVersion = current,
            prefix = phone,
            supportedAbis = abis,
        )

        look as AppUpdateChecker.Look.Newer
        assertEquals("1.21.5", look.version)
        assertNull("a release with no body is an offer with no notes", look.notes)
        assertEquals(
            "https://github.com/Khaledhassan12/TUNE-13/releases/tag/release-latest",
            look.releaseUrl,
        )
        assertEquals(AppUpdateChecker.Outcome.NEWER, AppUpdateChecker.recordLook(look))
        assertEquals("1.21.5", AppUpdateChecker.available.value?.version)

        AppUpdateChecker.recordLook(AppUpdateChecker.Look.UpToDate)
    }

    @Test
    fun `the newest version already installed is up to date, not an offer`(): Unit = runBlocking {
        val look = AppUpdateChecker.look(
            fetchVersion = { """{"versionName":"1.21.4"}""" },
            fetchRelease = { error("the API must not be asked when the asset already answered") },
            currentVersion = current,
            prefix = phone,
            supportedAbis = abis,
        )

        assertEquals(AppUpdateChecker.Look.UpToDate, look)
    }
}
