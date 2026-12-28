package khaled.hassan.tune13.download

import android.content.SharedPreferences

/**
 * A [SharedPreferences] that lives in a map.
 *
 * Enough for the download record, which only ever reads and writes strings, and
 * safe to use from several threads as long as the callers serialise themselves
 * — which is exactly what [Downloads.record] now does.
 */
internal class FakePrefs : SharedPreferences {
    private val data = mutableMapOf<String, Any?>()

    /** How many times the whole map has been written, by either call. */
    @Volatile
    var writes: Int = 0
        private set

    /** How many of those writes were synchronous. */
    @Volatile
    var commits: Int = 0
        private set

    /**
     * The thread each synchronous write ran on, newest last.
     *
     * Kept so a test can prove work moved off a caller's thread rather than
     * only that it happened.
     */
    val commitThreads: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    override fun getAll(): Map<String, *> = HashMap(data)
    override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: Set<String>?): Set<String>? = data[key] as? Set<String> ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Number)?.toInt() ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Number)?.toLong() ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Number)?.toFloat() ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = data.containsKey(key)
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    private inner class Editor : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private val removed = mutableSetOf<String>()
        private var clearAll = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor { if (key != null) pending[key] = value; return this }
        override fun putStringSet(key: String?, values: Set<String>?): SharedPreferences.Editor { if (key != null) pending[key] = values; return this }
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor { if (key != null) pending[key] = value; return this }
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor { if (key != null) pending[key] = value; return this }
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor { if (key != null) pending[key] = value; return this }
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor { if (key != null) pending[key] = value; return this }
        override fun remove(key: String?): SharedPreferences.Editor { if (key != null) removed += key; return this }
        override fun clear(): SharedPreferences.Editor { clearAll = true; return this }
        override fun commit(): Boolean {
        commits++
        commitThreads += Thread.currentThread().name
        apply()
        return true
    }
        override fun apply() {
            writes++
            if (clearAll) data.clear()
            removed.forEach(data::remove)
            pending.forEach { (key, value) -> if (value == null) data.remove(key) else data[key] = value }
        }
    }
}
