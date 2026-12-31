package khaled.hassan.tune13.auth

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.DebugLog as Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Where [AuthStore] keeps its credentials: encrypted on disk, or in memory for
 * this process and nowhere else.
 *
 * There used to be a third. When the Keystore could not be used, the store fell
 * back to an ordinary preferences file, and that file held the YouTube Music
 * cookie, the Discord bearer token and the WebDAV and SMB passwords in
 * cleartext — each of which grants an account, and none of which the listener
 * was told was no longer encrypted.
 *
 * A phone with an unusable Keystore still has to work, so a refused write is
 * not a lost one: the value lives in memory until the process ends, which is
 * the session the listener is in the middle of, and the app says so once
 * instead of failing quietly at the next launch. A fallback file an older build
 * left behind is read into memory and deleted, so an update neither signs
 * anyone out nor leaves the old cleartext on disk.
 */
internal interface SecretStore {

    /** False when values live in memory only and will not survive the process. */
    val persistent: Boolean

    fun getString(key: String, fallback: String? = null): String?

    fun getLong(key: String, fallback: Long): Long

    fun getBoolean(key: String, fallback: Boolean = false): Boolean

    fun contains(key: String): Boolean

    fun edit(): Editor

    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putLong(key: String, value: Long): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun remove(key: String): Editor
        fun apply()
        fun commit(): Boolean
    }

    companion object {
        private const val TAG = "Tune 13"

        /** One notice per process, whichever store notices first. */
        private val told = AtomicBoolean(false)

        /**
         * One store per file per process, as [EncryptedPrefs.open] keeps: a
         * second instance over the same file would keep its own copy of it in
         * memory, and the service and the UI both build an AuthStore.
         */
        private val opened = HashMap<String, SecretStore>()

        /**
         * [name] is the encrypted file; [plainName] is the fallback an older
         * build may have written. Nothing writes to [plainName] any more.
         */
        @Synchronized
        fun open(context: Context, name: String, plainName: String): SecretStore =
            opened.getOrPut(name) { resolve(context.applicationContext, name, plainName) }

        private fun resolve(context: Context, name: String, plainName: String): SecretStore {
            val app = context.applicationContext
            val encrypted = EncryptedPrefs.openSecure(app, name)
            if (encrypted != null) {
                // Whatever an older build collected in the fallback moves in and
                // the file goes; see EncryptedPrefs.moveIn.
                EncryptedPrefs.moveIn(app, plainName, encrypted, name)
                return EncryptedSecretStore(encrypted)
            }
            val memory = MemorySecretStore()
            adoptPlaintext(app, plainName, memory)
            Log.w(TAG, "no usable Keystore for $name; credentials are kept in memory for this session")
            tellOnce(app)
            return memory
        }

        /**
         * Takes over a fallback file: into memory first, deleted only once every
         * value has read back out of it.
         *
         * AuthStore writes strings and one long and the sources store adds a
         * boolean, so those are the types carried across; anything else in the
         * file predates them and is left for the file to keep rather than
         * silently dropped.
         */
        private fun adoptPlaintext(context: Context, plainName: String, into: MemorySecretStore) {
            val plain = context.getSharedPreferences(plainName, Context.MODE_PRIVATE)
            val entries = plain.all
            if (entries.isEmpty()) {
                context.deleteSharedPreferences(plainName)
                return
            }
            into.seed(entries)
            val unmatched = entries.filter { (key, value) ->
                when (value) {
                    is String -> into.getString(key) != value
                    is Long -> into.getLong(key, Long.MIN_VALUE) != value
                    is Int -> into.getLong(key, Long.MIN_VALUE) != value.toLong()
                    is Boolean -> into.getBoolean(key, !value) != value
                    else -> true
                }
            }
            if (unmatched.isNotEmpty()) {
                Log.w(TAG, "${unmatched.size} of ${entries.size} entries from $plainName could not be taken over; keeping the file")
                return
            }
            context.deleteSharedPreferences(plainName)
            Log.d(TAG, "took ${entries.size} entries over from $plainName into memory")
        }

        /**
         * Says it once, where the listener can see it. A Keystore that cannot be
         * used is a property of the phone rather than of anything they did, so
         * the message says what it means for them: sign in again next time.
         */
        private fun tellOnce(context: Context) {
            if (!told.compareAndSet(false, true)) return
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, R.string.secrets_not_persisted, Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** Encrypted preferences, which is the store whenever the device can provide one. */
private class EncryptedSecretStore(private val prefs: SharedPreferences) : SecretStore {

    override val persistent = true

    override fun getString(key: String, fallback: String?): String? = prefs.getString(key, fallback)

    override fun getLong(key: String, fallback: Long): Long = prefs.getLong(key, fallback)

    override fun getBoolean(key: String, fallback: Boolean): Boolean = prefs.getBoolean(key, fallback)

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun edit(): SecretStore.Editor = Editor(prefs.edit())

    private class Editor(private val editor: SharedPreferences.Editor) : SecretStore.Editor {
        // A null value is how a SharedPreferences editor clears a key; passing it
        // through keeps every caller's put-or-remove in one call.
        override fun putString(key: String, value: String?): SecretStore.Editor = apply {
            if (value == null) editor.remove(key) else editor.putString(key, value)
        }

        override fun putLong(key: String, value: Long): SecretStore.Editor = apply { editor.putLong(key, value) }

        override fun putBoolean(key: String, value: Boolean): SecretStore.Editor = apply { editor.putBoolean(key, value) }

        override fun remove(key: String): SecretStore.Editor = apply { editor.remove(key) }

        override fun apply() = editor.apply()

        override fun commit(): Boolean = editor.commit()
    }
}

/**
 * The session-only store: values live in a map and go with the process.
 *
 * Reads and writes behave like the encrypted one so nothing above has to know
 * which it is holding. It is the store a test drives, too, since it needs no
 * Context and no Keystore.
 */
internal class MemorySecretStore : SecretStore {

    private val values = HashMap<String, Any>()
    private val lock = Any()

    override val persistent = false

    override fun getString(key: String, fallback: String?): String? =
        synchronized(lock) { values[key] as? String ?: fallback }

    override fun getLong(key: String, fallback: Long): Long =
        synchronized(lock) { values[key] as? Long ?: fallback }

    override fun getBoolean(key: String, fallback: Boolean): Boolean =
        synchronized(lock) { values[key] as? Boolean ?: fallback }

    override fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }

    override fun edit(): SecretStore.Editor = Editor()

    /** Takes over what a plaintext fallback file held; see [SecretStore.open]. */
    internal fun seed(entries: Map<String, *>) {
        synchronized(lock) {
            for ((key, value) in entries) {
                when (value) {
                    is String -> values[key] = value
                    is Long -> values[key] = value
                    is Boolean -> values[key] = value
                    is Int -> values[key] = value.toLong()
                }
            }
        }
    }

    private inner class Editor : SecretStore.Editor {
        private val written = LinkedHashMap<String, Any>()
        private val cleared = HashSet<String>()

        override fun putString(key: String, value: String?): SecretStore.Editor = apply {
            if (value == null) {
                written.remove(key)
                cleared.add(key)
            } else {
                cleared.remove(key)
                written[key] = value
            }
        }

        override fun putLong(key: String, value: Long): SecretStore.Editor = apply {
            cleared.remove(key)
            written[key] = value
        }

        override fun putBoolean(key: String, value: Boolean): SecretStore.Editor = apply {
            cleared.remove(key)
            written[key] = value
        }

        override fun remove(key: String): SecretStore.Editor = apply {
            written.remove(key)
            cleared.add(key)
        }

        override fun apply() {
            commit()
        }

        override fun commit(): Boolean {
            synchronized(lock) {
                for (key in cleared) values.remove(key)
                values.putAll(written)
            }
            written.clear()
            cleared.clear()
            return true
        }
    }
}
