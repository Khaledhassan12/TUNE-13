package khaled.hassan.tune13.data.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import khaled.hassan.tune13.data.model.SearchHistoryEntity
import khaled.hassan.tune13.data.model.withCorrectedType

/**
 * What's been searched for lately, kept on this device only.
 *
 * YouTube Music has an account-level search history, but reading it back needs
 * a separate signed-in call on every keystroke's worth of empty query — and it
 * would be wrong for a signed-out user. A local list is instant, works either
 * way, and is what Spotify and Apple Music show in the same spot.
 *
 * Stored as JSON rather than a delimited string: a query can contain any
 * character, separators included.
 *
 * It has a preference file of its own ([PREFS]) rather than a corner of the
 * settings file, because the settings file is in Android's Auto Backup and
 * these two lists are not settings: what somebody typed into the search box is
 * theirs, and restoring it onto another phone — or copying it into their Google
 * backup — is a surprise nobody asked for. The copy an older build left in the
 * settings file is moved out on the first start; see [migrate].
 */
object SearchHistory {

    /** Deep enough to be useful, shallow enough that the list stays scannable. */
    private const val MAX_ENTRIES = 20

    /** This history's own file, excluded from backups in both rules files. */
    internal const val PREFS = "tune13_search_history"

    /** Where builds before 1.22.0 kept the same two lists. Read once, then emptied. */
    internal const val LEGACY_PREFS = "tune13_settings"

    private lateinit var prefs: SharedPreferences
    private val json = Json
    private val serializer = ListSerializer(SearchHistoryEntity.serializer())
    private val addonSerializer = ListSerializer(String.serializer())

    private val _recent = MutableStateFlow<List<SearchHistoryEntity>>(emptyList())

    /** Most recent first. */
    val recent: StateFlow<List<SearchHistoryEntity>> = _recent.asStateFlow()

    private val _addonRecent = MutableStateFlow<List<String>>(emptyList())

    /**
     * What was typed into the Addons search, most recent first. Text only: an
     * addon search has no entity worth remembering, and re-running the words
     * is what a tap on it should do.
     */
    val addonRecent: StateFlow<List<String>> = _addonRecent.asStateFlow()

    fun recordAddonQuery(query: String) {
        val text = query.trim()
        if (text.isEmpty()) return
        saveAddon((listOf(text) + _addonRecent.value.filterNot { it.equals(text, ignoreCase = true) }).take(MAX_ENTRIES))
    }

    fun removeAddonQuery(query: String) = saveAddon(_addonRecent.value.filterNot { it == query })

    fun clearAddonQueries() = saveAddon(emptyList())

    private fun saveAddon(value: List<String>) {
        _addonRecent.value = value
        prefs.edit().putString(KEY_ADDON_HISTORY, json.encodeToString(addonSerializer, value)).apply()
    }

    fun init(context: Context) {
        val app = context.applicationContext
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        migrate(app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE), prefs)
        reload()
    }

    /**
     * Takes the two lists out of the settings file.
     *
     * The settings file is backed up, so a build that kept them there copied
     * every search to the listener's Google backup and brought them back on a
     * restore. This runs on every start rather than once behind a flag: a
     * restore from an older backup puts the keys back, and the next start has
     * to take them out again.
     *
     * A value already in the new file wins — it is the one written since — and
     * the old keys are removed only once the new file has them, so a failed
     * write leaves the history where it was instead of losing it.
     */
    internal fun migrate(legacy: SharedPreferences, target: SharedPreferences) {
        val stale = HISTORY_KEYS.filter { legacy.contains(it) }
        if (stale.isEmpty()) return
        val copy = stale.mapNotNull { key -> legacy.getString(key, null)?.let { key to it } }
        val edit = target.edit()
        copy.forEach { (key, value) -> if (!target.contains(key)) edit.putString(key, value) }
        if (!edit.commit()) return
        if (copy.any { (key, _) -> !target.contains(key) }) return
        legacy.edit().apply { stale.forEach { remove(it) } }.apply()
    }

    /**
     * Re-reads the list off disk.
     *
     * A restore or a sync can replace the file under the flow above without
     * ever calling [record], and the flow would otherwise go on serving the
     * list the old device had.
     */
    fun reload() {
        if (!this::prefs.isInitialized) return
        _recent.value = runCatching {
            json.decodeFromString(serializer, prefs.getString(KEY_HISTORY, null) ?: "[]")
                .map { it.withCorrectedType() }
        }.getOrDefault(emptyList())
        _addonRecent.value = runCatching {
            json.decodeFromString(addonSerializer, prefs.getString(KEY_ADDON_HISTORY, null) ?: "[]")
        }.getOrDefault(emptyList())
    }

    /**
     * Records [entity], or moves it back to the top if it's already there.
     * Matching is by id so re-tapping an existing entity updates its timestamp.
     */
    fun record(entity: SearchHistoryEntity) {
        val deduped = _recent.value.filterNot { it.id.equals(entity.id, ignoreCase = true) }
        save((listOf(entity) + deduped).take(MAX_ENTRIES))
    }

    fun remove(id: String) {
        save(_recent.value.filterNot { it.id.equals(id, ignoreCase = true) })
    }

    fun clear() = save(emptyList())

    private fun save(value: List<SearchHistoryEntity>) {
        _recent.value = value
        prefs.edit().putString(KEY_HISTORY, json.encodeToString(serializer, value)).apply()
    }

    internal const val KEY_HISTORY = "search_history"
    internal const val KEY_ADDON_HISTORY = "addon_search_history"

    /** Both lists, in one place: the migration and the reset keep name the same pair. */
    internal val HISTORY_KEYS = listOf(KEY_HISTORY, KEY_ADDON_HISTORY)
}
