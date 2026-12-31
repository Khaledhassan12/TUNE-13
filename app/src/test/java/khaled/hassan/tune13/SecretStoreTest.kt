package khaled.hassan.tune13

import khaled.hassan.tune13.auth.AuthStore
import khaled.hassan.tune13.auth.MemorySecretStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Credentials never reach a plaintext file.
 *
 * When this device's Keystore cannot be used, [AuthStore] keeps them in memory
 * for the session instead. It used to fall back to an ordinary preferences
 * file, which held the YouTube Music cookie, the Discord bearer token and the
 * WebDAV and SMB passwords in cleartext — writing them down, in other words,
 * and telling nobody.
 *
 * [MemorySecretStore] is the store that path gets, and it needs no Context, so
 * these run as plain JVM tests.
 */
class SecretStoreTest {

    private fun sessionStore() = AuthStore(MemorySecretStore())

    @Test
    fun `credentials stay readable for the session when nothing can be encrypted`() {
        val auth = sessionStore()

        auth.cookie = "SAPISID=abc"
        auth.discordToken = "discord-bearer"
        auth.webdavPassword = "webdav-secret"
        auth.smbPassword = "smb-secret"

        assertEquals("SAPISID=abc", auth.cookie)
        assertEquals("discord-bearer", auth.discordToken)
        assertEquals("webdav-secret", auth.webdavPassword)
        assertEquals("smb-secret", auth.smbPassword)
    }

    @Test
    fun `the session store says it does not persist`() {
        assertFalse(
            "a store that keeps nothing on disk must not claim it does",
            sessionStore().secretsPersist,
        )
    }

    @Test
    fun `a cleared credential is cleared`() {
        val auth = sessionStore()
        auth.cookie = "SAPISID=abc"

        auth.cookie = null

        assertNull(auth.cookie)
    }

    @Test
    fun `a credential that belongs to a setting is stored and removed`() {
        val auth = sessionStore()

        auth.setSettingSecret("lastfm.session", "session-key")
        assertTrue(auth.hasSettingSecret("lastfm.session"))
        assertEquals("session-key", auth.settingSecret("lastfm.session"))

        auth.setSettingSecret("lastfm.session", null)
        assertFalse(auth.hasSettingSecret("lastfm.session"))
    }

    @Test
    fun `AuthStore opens the guarded store, never the plaintext fallback`() {
        val source = File("src/main/java/khaled/hassan/tune13/auth/AuthStore.kt").readText()

        assertFalse(
            "AuthStore still opens EncryptedPrefs, whose fallback is a plaintext file",
            source.contains("EncryptedPrefs.open("),
        )
        assertTrue(
            "AuthStore does not go through SecretStore",
            source.contains("SecretStore.open("),
        )
    }

    /**
     * The sources store holds addon addresses, and this protocol can put a
     * user's per-addon token in one, so it is a credential store by another
     * name and gets the same rule.
     */
    @Test
    fun `the sources store opens the guarded store, never the plaintext fallback`() {
        val source = File("src/main/java/khaled/hassan/tune13/data/sources/SourceRegistry.kt").readText()

        assertFalse(
            "SourceRegistry still opens EncryptedPrefs, whose fallback is a plaintext file",
            source.contains("EncryptedPrefs.open("),
        )
        assertTrue(
            "SourceRegistry does not go through SecretStore",
            source.contains("SecretStore.open("),
        )
    }

    /** The sources store keeps a boolean migration marker; the session store must round-trip it. */
    @Test
    fun `a boolean survives the session store like the other values`() {
        val store = MemorySecretStore()
        assertFalse(store.getBoolean("opt_in", false))

        store.edit().putBoolean("opt_in", true).apply()
        assertTrue(store.getBoolean("opt_in", false))

        store.edit().remove("opt_in").apply()
        assertTrue(store.getBoolean("opt_in", true))
    }
}
