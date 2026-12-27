package khaled.hassan.tune13.data.listentogether

import android.content.Intent
import android.nfc.NfcAdapter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

data class ParsedJamInvite(
    val code: String,
    val serverUrl: String? = null,
)

/**
 * Relays a Tune 13 invite from [khaled.hassan.tune13.MainActivity] to Compose,
 * whether it arrived as a link or as a phone held against another one.
 */
object JamInviteLink {

    const val ORIGIN = "https://khaledhassan12.github.io"

    private const val EXTRA_CONSUMED = "tune13.jamInviteConsumed"
    private const val HOST = "khaledhassan12.github.io"

    /**
     * Where invites were shared before the origin moved. Links already in
     * somebody's chat history still open the app; new links are never built
     * with it, and it is only ever read, never generated.
     */
    private const val LEGACY_HOST = "bitchord.kushagrasingh.in"
    private const val CUSTOM_SCHEME = "tune13"
    private const val CUSTOM_HOST = "party"

    private val _pending = MutableStateFlow<ParsedJamInvite?>(null)
    val pending: StateFlow<ParsedJamInvite?> = _pending.asStateFlow()

    /** Reads an invite from a cold launch or a new intent on the existing task. */
    fun consume(intent: Intent?): Boolean {
        if (intent == null || intent.getBooleanExtra(EXTRA_CONSUMED, false)) return false
        // Two actions carry an invite: a tapped link, and a tag read by a phone
        // held against another one. The second is its own action and is
        // dispatched to its own filters, so the VIEW check this used to be
        // would have dropped every tap that arrived with the app closed.
        if (
            intent.action != Intent.ACTION_VIEW &&
            intent.action != NfcAdapter.ACTION_NDEF_DISCOVERED
        ) return false

        val invite = parseInvite(intent.dataString) ?: return false
        intent.putExtra(EXTRA_CONSUMED, true)
        _pending.value = invite
        return true
    }

    fun handled() {
        _pending.value = null
    }

    /** Returns the normalized party code only for the public invite URL shape. */
    fun parse(value: String?): String? = parseInvite(value)?.code

    /**
     * Parses an incoming invite:
     * 1. tune13://party/<CODE>?server=<SERVER>
     * 2. https://khaledhassan12.github.io/invite/?c=<CODE>&server=<SERVER> (and the older
     *    /invite/<CODE> path form)
     * 3. the same shape on the host invites used before the rename
     */
    fun parseInvite(value: String?): ParsedJamInvite? {
        val uri = runCatching { URI(value ?: return null) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val query = uri.rawQuery
        val server = extractQueryParam(query, "server")?.let { sanitizeServerUrl(it) }

        // 1. Custom scheme: tune13://party/<CODE> or tune13://party?code=<CODE>
        if (scheme == CUSTOM_SCHEME && host == CUSTOM_HOST) {
            val pathPart = uri.path.orEmpty().trim('/').takeIf { it.isNotBlank() }
            val candidate = pathPart ?: extractQueryParam(query, "code") ?: return null
            val code = cleanCode(candidate) ?: return null
            return ParsedJamInvite(code = code, serverUrl = server)
        }

        // 2. Official web domain: https://khaledhassan12.github.io/invite/?c=<CODE>
        //    (and the pre-rename host, for links already shared). The code in the
        //    path, /invite/<CODE>, is the shape shared before the query form and
        //    is still read.
        if (scheme == "https" && (host == HOST || host == LEGACY_HOST)) {
            val path = uri.path.orEmpty()
            val fromPath = INVITE_PATH.matchEntire(path)?.groupValues?.get(1)?.uppercase()
            val fromQuery = if (path == INVITE_FILE || path == INVITE_DIR) {
                extractQueryParam(query, "c")?.let { cleanCode(it) }
            } else {
                null
            }
            val code = fromPath ?: fromQuery ?: return null
            return ParsedJamInvite(code = code, serverUrl = server)
        }

        return null
    }

    fun url(code: String, customServer: String? = null): String {
        val base = customServer?.trim()?.trimEnd('/')
        return if (!base.isNullOrBlank() && !base.equals(ORIGIN, ignoreCase = true)) {
            "$base/invite/${code.uppercase()}"
        } else {
            JamInvite.url(code)
        }
    }

    fun schemeUrl(code: String, customServer: String? = null): String {
        val normalizedCode = code.uppercase()
        val base = customServer?.trim()?.trimEnd('/')
        return if (!base.isNullOrBlank()) {
            val encoded = runCatching { URLEncoder.encode(base, "UTF-8") }.getOrDefault(base)
            "tune13://party/$normalizedCode?server=$encoded"
        } else {
            "tune13://party/$normalizedCode"
        }
    }

    private fun cleanCode(raw: String): String? {
        val cleaned = raw.filter { it.isLetterOrDigit() }.uppercase()
        return if (cleaned.length == ListenTogether.CODE_LENGTH) cleaned else null
    }

    private fun extractQueryParam(query: String?, paramName: String): String? {
        if (query.isNullOrBlank()) return null
        return query.split('&').asSequence()
            .map { it.split('=', limit = 2) }
            .firstOrNull { it.isNotEmpty() && it[0].equals(paramName, ignoreCase = true) }
            ?.getOrNull(1)
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
    }

    private fun sanitizeServerUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.trimEnd('/') ?: return null
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank()) return null
        return withScheme
    }

    private val INVITE_PATH = Regex("""/invite/([A-Za-z0-9]{${ListenTogether.CODE_LENGTH}})""")

    /** The paths that serve the invite page itself, where the code is in the query. */
    private val INVITE_DIR = "/invite/"
    private val INVITE_FILE = "/invite"
}

