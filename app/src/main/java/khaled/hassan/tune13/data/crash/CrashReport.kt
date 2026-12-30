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

    val all = listOf(
        STACK, BREADCRUMBS, SCREEN, APP_VERSION,
        VERSION_CODE, DEVICE, OS_VERSION, LOCALE, OCCURRED_AT,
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
