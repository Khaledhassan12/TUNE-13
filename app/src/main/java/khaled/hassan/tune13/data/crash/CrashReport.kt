package khaled.hassan.tune13.data.crash

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a crash report is allowed to carry.
 *
 * The list is an allow-list, and it is the whole contract: anything not named
 * here never leaves the phone, whatever a caller passes in. A deny-list would
 * fail open the moment someone adds a field upstream, which is exactly the kind
 * of quiet leak this feature must not have.
 *
 * The rule the fields follow: enough to find a root cause, nothing about what he
 * was listening to. No song titles, no file names, no addresses.
 */
internal object CrashFields {
    const val STACK = "stack"
    const val BREADCRUMBS = "breadcrumbs"
    const val SCREEN = "screen"
    const val APP_VERSION = "appVersion"
    const val VERSION_CODE = "versionCode"
    const val DEVICE = "device"
    const val OS_VERSION = "osVersion"
    const val LOCALE = "locale"
    const val OCCURRED_AT = "occurredAt"

    /**
     * What kind of report this is, and what the phone was doing when it happened.
     *
     * These are the fields that make a cause attributable without asking the
     * listener anything: a crash that only ever happens on a low-memory phone is
     * a different bug from one that happens everywhere, and a report that cannot
     * say which it is cannot be fixed, only guessed at.
     */
    const val KIND = "kind"
    const val DEVICE_CLASS = "deviceClass"
    const val MEMORY_CLASS_MB = "memoryClassMb"
    const val FREE_MEMORY_MB = "freeMemoryMb"
    const val HEAP_USED_MB = "heapUsedMb"
    const val FOREGROUND = "foreground"
    const val SESSION_AGE_MS = "sessionAgeMs"

    /**
     * The process that died, when Android kept the record and we did not.
     *
     * A crash goes through our own handler and can be described from the inside.
     * A process the system killed for room, one that died on a native signal and
     * one that stopped answering cannot: it is gone before any of our code runs,
     * and the only record is Android's. These three fields are that record's own
     * numbers about the process that died, and they are what makes an eviction
     * explainable at all - how much the app was holding when it was taken, and
     * whether it was in front at the time.
     *
     * They are not [HEAP_USED_MB] and [FREE_MEMORY_MB], which describe the
     * process writing the report. Reading the new process's heap as the dead
     * one's is the mistake that made every eviction until now read `unknown`.
     */
    const val EXIT_PSS_MB = "exitPssMb"
    const val EXIT_RSS_MB = "exitRssMb"
    const val EXIT_IMPORTANCE = "exitImportance"

    val all = listOf(
        STACK, BREADCRUMBS, SCREEN, APP_VERSION,
        VERSION_CODE, DEVICE, OS_VERSION, LOCALE, OCCURRED_AT,
        KIND, DEVICE_CLASS, MEMORY_CLASS_MB, FREE_MEMORY_MB,
        HEAP_USED_MB, FOREGROUND, SESSION_AGE_MS,
        EXIT_PSS_MB, EXIT_RSS_MB, EXIT_IMPORTANCE,
    )
}

/**
 * The patterns that must never survive into a report.
 *
 * A stack trace is the one field that carries text the app did not write: an
 * exception message can quote a file path, an address, or the header of the
 * request that failed. The frames themselves are ours and are kept.
 *
 * The order matters. A header goes before the bare scheme inside it, a query
 * parameter before the path it hangs off, and both before the address and path
 * rules, which are wide enough to swallow the rest of a URL.
 */
internal object CrashScrubber {
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val filePath = Regex("""(?:file|content|smb|webdav)://\S+""")
    private val absolutePath = Regex("""/(?:[\w.-]+/)+[\w.-]*""")

    /** A whole header line: `Authorization: Bearer …`, `Cookie: …`. */
    private val header = Regex(
        """(?i)\b(authorization|proxy-authorization|cookie|set-cookie|x-api-key|x-auth-token)\s*:[^\r\n]*""",
    )

    /** The same value when only the scheme and what it carried were quoted. */
    private val scheme = Regex("""(?i)\b(bearer|basic|digest)\s+[A-Za-z0-9._~+/=-]{8,}""")

    /** `?access_token=…`, `&key=…`: the value goes, the name stays readable. */
    private val queryValue = Regex(
        """(?i)([?&;](?:access_?token|refresh_?token|id_?token|auth_?token|token|api_?key|apikey|key|secret|client_?secret|password|passwd|pwd|auth|signature|sig|code|x-amz-[a-z-]+|x-goog-[a-z-]+)=)[^&\s"']+""",
    )

    /** Keys and tokens with a shape of their own, wherever they sit in the text. */
    private val apiKey = Regex(
        """\b(?:AKIA[0-9A-Z]{16}|ASIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{35}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|xox[abposr]-[A-Za-z0-9-]{10,}|sk_(?:live|test)_[A-Za-z0-9]{10,}|eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{4,})""",
    )

    /** A key pasted whole: the body between the markers is the secret. */
    private val privateKey = Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z ]*PRIVATE KEY-----""")

    /** Credentials carried in a URL: `https://user:pass@host`. */
    private val urlCredentials = Regex("""([A-Za-z][A-Za-z0-9+.-]*://)[^/\s:@]+:[^/\s@]+@""")

    fun scrub(text: String): String = text
        .replace(privateKey, "[key]")
        .replace(header, "\$1: [redacted]")
        .replace(scheme, "\$1 [redacted]")
        .replace(queryValue, "\$1[redacted]")
        .replace(apiKey, "[key]")
        .replace(urlCredentials, "\$1[credentials]@")
        .replace(email, "[address]")
        .replace(filePath, "[path]")
        .replace(absolutePath, "[path]")
}

/** The one kind every report is until another capture path fills in its own. */
internal const val KIND_CRASH = "crash"

/** A screen that stuttered rather than a process that died. */
internal const val KIND_JANK = "jank"

/** A store that failed while the app was starting, without crashing it. */
internal const val KIND_STARTUP = "startup"

/** One crash, ready to be written or sent. */
internal data class CrashReport(
    val stack: String,
    val breadcrumbs: List<String>,
    val screen: String?,
    val appVersion: String,
    val versionCode: Int,
    val device: String,
    val osVersion: String,
    val locale: String,
    val occurredAt: String,
    /** "crash" today; "anr", "stop" and "jank" join it as those are captured. */
    val kind: String = KIND_CRASH,
    /** low, mid or high, from the phone's own low-RAM flag and memory class. */
    val deviceClass: String = "unknown",
    val memoryClassMb: Int = -1,
    val freeMemoryMb: Int = -1,
    val heapUsedMb: Int = -1,
    /** Whether an activity was in front of the listener when this was recorded. */
    val foreground: Boolean = false,
    val sessionAgeMs: Long = -1,
    /** The dead process's own PSS, RSS and importance. -1 when nothing died. */
    val exitPssMb: Int = -1,
    val exitRssMb: Int = -1,
    val exitImportance: Int = -1,
) {
    /**
     * The JSON that leaves the phone, built from [CrashFields.all] and nothing
     * else, so an extra field on the data class can never leak by accident.
     */
    fun toJson(): JSONObject {
        val values = mapOf(
            CrashFields.STACK to CrashScrubber.scrub(stack),
            CrashFields.BREADCRUMBS to JSONArray(breadcrumbs.takeLast(20).map(CrashScrubber::scrub)),
            CrashFields.SCREEN to (screen ?: "unknown"),
            CrashFields.APP_VERSION to appVersion,
            CrashFields.VERSION_CODE to versionCode,
            CrashFields.DEVICE to device,
            CrashFields.OS_VERSION to osVersion,
            CrashFields.LOCALE to locale,
            CrashFields.OCCURRED_AT to occurredAt,
            CrashFields.KIND to kind,
            CrashFields.DEVICE_CLASS to deviceClass,
            CrashFields.MEMORY_CLASS_MB to memoryClassMb,
            CrashFields.FREE_MEMORY_MB to freeMemoryMb,
            CrashFields.HEAP_USED_MB to heapUsedMb,
            CrashFields.FOREGROUND to foreground,
            CrashFields.SESSION_AGE_MS to sessionAgeMs,
            CrashFields.EXIT_PSS_MB to exitPssMb,
            CrashFields.EXIT_RSS_MB to exitRssMb,
            CrashFields.EXIT_IMPORTANCE to exitImportance,
        )
        return JSONObject().apply {
            CrashFields.all.forEach { field ->
                values[field]?.let { put(field, it) }
            }
        }
    }

    companion object {
        fun fromJson(text: String): CrashReport? = runCatching {
            val json = JSONObject(text)
            val crumbs = json.optJSONArray(CrashFields.BREADCRUMBS)
            CrashReport(
                stack = json.getString(CrashFields.STACK),
                breadcrumbs = buildList {
                    for (index in 0 until (crumbs?.length() ?: 0)) add(crumbs!!.getString(index))
                },
                screen = json.optString(CrashFields.SCREEN).takeIf { it.isNotEmpty() && it != "unknown" },
                appVersion = json.optString(CrashFields.APP_VERSION),
                versionCode = json.optInt(CrashFields.VERSION_CODE),
                device = json.optString(CrashFields.DEVICE),
                osVersion = json.optString(CrashFields.OS_VERSION),
                locale = json.optString(CrashFields.LOCALE),
                occurredAt = json.optString(CrashFields.OCCURRED_AT),
                // Absent on a report written by a build before these fields
                // existed: read as unknown rather than as a wrong value.
                kind = json.optString(CrashFields.KIND).takeIf { it.isNotEmpty() } ?: KIND_CRASH,
                deviceClass = json.optString(CrashFields.DEVICE_CLASS).takeIf { it.isNotEmpty() } ?: "unknown",
                memoryClassMb = json.optInt(CrashFields.MEMORY_CLASS_MB, -1),
                freeMemoryMb = json.optInt(CrashFields.FREE_MEMORY_MB, -1),
                heapUsedMb = json.optInt(CrashFields.HEAP_USED_MB, -1),
                foreground = json.optBoolean(CrashFields.FOREGROUND, false),
                sessionAgeMs = json.optLong(CrashFields.SESSION_AGE_MS, -1),
                exitPssMb = json.optInt(CrashFields.EXIT_PSS_MB, -1),
                exitRssMb = json.optInt(CrashFields.EXIT_RSS_MB, -1),
                exitImportance = json.optInt(CrashFields.EXIT_IMPORTANCE, -1),
            )
        }.getOrNull()
    }
}

/**
 * The last few things that happened, kept in memory only.
 *
 * These are the app's own words - "opened settings", "started playback" - never
 * a title, a path or a search. The ring is small on purpose: enough to see the
 * shape of what led to the crash, not a transcript of the session.
 */
internal class Breadcrumbs(private val capacity: Int = 20) {
    private val items = ArrayDeque<String>(capacity)

    fun add(text: String) {
        synchronized(items) {
            if (items.size == capacity) items.removeFirst()
            items.addLast(text)
        }
    }

    fun snapshot(): List<String> = synchronized(items) { items.toList() }
}
