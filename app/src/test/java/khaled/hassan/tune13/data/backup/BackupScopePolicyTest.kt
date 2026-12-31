package khaled.hassan.tune13.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the Drive backup is allowed to ask Google for, and what it may keep.
 *
 * The whole point of the hidden `appDataFolder` is that the grant reaches one
 * folder this app made and nothing else in the listener's Drive: no file names,
 * no photos, no mail, no other app's data. A later change that widened the
 * scope would still compile, still pass every other test, and quietly turn a
 * "your listening, in your own Drive" promise into a request to read the whole
 * Drive. So the request is written down here, where widening it fails.
 */
class BackupScopePolicyTest {

    private fun source(path: String): String =
        File("src/main/java/khaled/hassan/tune13/data/backup/$path").readText()

    /** Every OAuth scope the backup code names, as written. */
    private fun scopes(text: String): Set<String> =
        Regex("""https://www\.googleapis\.com/auth/[A-Za-z0-9._-]+""")
            .findAll(text)
            .map { it.value }
            .toSet()

    @Test
    fun `the only scope the backup asks for is the app data folder`() {
        assertEquals(
            setOf("https://www.googleapis.com/auth/drive.appdata"),
            scopes(source("DriveAuth.kt")),
        )
    }

    @Test
    fun `no other file in the backup package names a Drive scope`() {
        // A scope requested anywhere else would be one this test never saw.
        listOf("DriveApi.kt", "DriveBackup.kt", "ReplaySync.kt").forEach { file ->
            assertEquals("$file names a Google scope", emptySet<String>(), scopes(source(file)))
        }
    }

    @Test
    fun `no access token is kept on the phone`() {
        // Tokens are minted per run by Play services and never written down:
        // nothing here may grow a preference, a file or a work input holding
        // one, because the whole grant is revocable and a stored copy is not.
        val keys = Regex("""private const val (KEY_[A-Z_]+)""")
            .findAll(source("DriveBackup.kt"))
            .map { it.groupValues[1] }
            .toList()
        assertTrue("no preference keys found", keys.isNotEmpty())
        keys.forEach { key ->
            assertFalse("$key looks like it stores a token", key.contains("TOKEN"))
        }
        assertFalse("DriveApi writes a preference", source("DriveApi.kt").contains("putString"))
    }

    @Test
    fun `the drive client never carries the webdav credential`() {
        // Http.client adds the configured WebDAV server's Basic credential to
        // any request whose host matches. Google is not that server, and the
        // backup must not depend on a hostname check to keep them apart.
        val api = source("DriveApi.kt")
        assertTrue(api.contains("Http.transportClient"))
        assertFalse(api.contains("Http.client"))
    }
}
