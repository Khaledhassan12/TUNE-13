package khaled.hassan.tune13

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What must never leave this phone inside a backup.
 *
 * Three kinds, and each is here for its own reason:
 *
 * - **credentials** — an encrypted store is Keystore-bound and unreadable
 *   anywhere else, and its plain fallback is a credential in the clear. Either
 *   one restored onto another phone is at best useless and at worst a leak.
 * - **device identity and session state** — a download record is a list of
 *   files on *this* phone, and a restored queue starts fetching by itself.
 * - **what somebody searched for and subscribed to** — the backup exists to
 *   restore settings and the listening record, not a search history, and a
 *   private feed URL is a credential for that feed.
 *
 * The list is the contract: a store that is renamed has to be renamed here too,
 * or it silently starts travelling.
 */
class CredentialBackupPolicyTest {

    private fun rules(path: String): String = File("src/main/res/xml/$path").readText()

    private val rulesFiles = listOf("backup_rules.xml", "data_extraction_rules.xml")

    /** Stores holding a credential, encrypted or as the plain fallback beside it. */
    private val credentialStores = listOf(
        "tune13_auth.xml",
        "tune13_auth_plain.xml",
        "tune13_sources.xml",
        "tune13_sources_plain.xml",
        "tune13_tester.xml",
        "tune13_tester_secure.xml",
        "tune13_addon_auth.xml",
        "tune13_addon_auth_secure.xml",
        "tune13_listen_together.xml",
        "tune13_party_secret.xml",
        "tune13_party_secret_plain.xml",
        "tune13_drive_backup.xml",
    )

    /** This phone's own identity and session state, wrong on any other phone. */
    private val deviceLocalStores = listOf(
        "tune13_downloads.xml",
        "tune13_download_identity.xml",
        "tune13_last_played.xml",
        "tune13_bounded_context.xml",
        "tune13_party_queue_stash.xml",
    )

    /** Personal, and none of it part of restoring settings onto a new phone. */
    private val personalStores = listOf(
        "tune13_search_history.xml",
        "tune13_feeds.xml",
        "tune13_scrobble_outbox.xml",
    )

    private fun assertExcluded(vararg paths: String) {
        rulesFiles.forEach { file ->
            val text = rules(file)
            paths.forEach { path ->
                assertTrue("$path is missing from $file", text.contains(path))
            }
        }
    }

    @Test
    fun `credential stores are excluded from backups`() {
        assertExcluded(*credentialStores.toTypedArray())
    }

    @Test
    fun `device-local state is excluded from backups`() {
        assertExcluded(*deviceLocalStores.toTypedArray())
    }

    @Test
    fun `search history, subscriptions and the scrobble outbox stay out of backups`() {
        assertExcluded(*personalStores.toTypedArray())
    }

    @Test
    fun `crash reports are not restored onto another phone`() {
        assertExcluded("crash-reports/")
    }

    @Test
    fun `settings stay in backup now that their credentials live in AuthStore`() {
        // AppSettings moves every credential into the encrypted AuthStore
        // (moveSecretsOutOfSettings), so the settings file itself is safe to
        // back up — excluding it would cost every user their settings on a
        // device transfer. What is personal rather than a setting lives in its
        // own file now (see personalStores above).
        rulesFiles.forEach { file ->
            assertFalse("tune13_settings.xml must stay in $file", rules(file).contains("tune13_settings.xml"))
        }
    }
}
