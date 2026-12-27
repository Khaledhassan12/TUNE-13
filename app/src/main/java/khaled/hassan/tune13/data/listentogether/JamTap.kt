package khaled.hassan.tune13.data.listentogether

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What one phone hands another when two phones are tapped together.
 *
 * Deliberately a *link* rather than a private wire format. The payload that
 * crosses the air is the same `tune13://party/<CODE>` the app already answers
 * from an intent filter, with two extra query parameters the existing parser
 * ignores — so a tap lands on the join path that a shared link already uses,
 * and nothing about that path has to be told that this invite arrived over NFC
 * instead of a chat.
 *
 * [code] is null when the sending phone is not in a party. That is a real
 * answer, not a missing one: a phone with nothing to share still answers a tap,
 * so the other side can say "they aren't in a party" rather than sitting there
 * as if the tap had not landed at all.
 *
 * [issuedAtMs] is when the sending phone built the payload, or 0 when it did
 * not say (an invite link from anywhere else). It exists so a payload that is
 * no longer the phone's current answer can be told apart from a live one — see
 * [JamTap.verdict].
 */
data class TapInvite(
    val code: String?,
    val serverUrl: String? = null,
    val issuedAtMs: Long = 0L,
)

/** Whether a tapped payload can be joined, and if not, why not. */
sealed interface TapVerdict {
    /** A code from a live payload: look it up and put its faces on screen. */
    data object Join : TapVerdict

    /** The sending phone is not in a party, and said so. */
    data object NotInParty : TapVerdict

    /** A payload older than the window a tap is good for. */
    data object Stale : TapVerdict

    /** Not a TUNE 13 party at all — another app's tag, or a scrambled one. */
    data object NotAnInvite : TapVerdict
}

/**
 * The tap payload: how it is written, how it is read back, and how old is too
 * old.
 *
 * Kept free of Android types on purpose. Everything here is a string in and a
 * string out, which is what makes the interesting cases — an expired tap, a
 * phone that is not in a party, a payload that is not ours — testable without
 * two devices, a radio, or a screen.
 */
object JamTap {

    /** The same custom scheme [JamInviteLink] reads. */
    const val SCHEME = "tune13"
    const val HOST = "party"

    /**
     * How long a payload stays worth acting on.
     *
     * The sending phone rebuilds its answer for every tap, so in the ordinary
     * case this is measuring nothing. What it does catch is the payload that is
     * not the phone's current answer any more: a URI replayed from a screenshot
     * or a link preview, or a tap whose session hung long enough for the party
     * behind it to end. Two minutes is longer than any real tap takes and short
     * enough that a stale payload is still recognisably stale.
     */
    const val STALE_AFTER_MS = 2 * 60_000L

    private const val QUERY_ISSUED_AT = "t"
    private const val QUERY_SERVER = "server"
    private const val QUERY_CODE = "code"

    /**
     * The payload for [code], naming [serverUrl] when the party lives somewhere
     * other than the built-in server.
     *
     * A blank [code] writes the "not in a party" form. Both forms carry the
     * issue time, so the reader can tell a fresh tap from an old one without
     * trusting the network to tell it.
     */
    fun uri(code: String?, serverUrl: String? = null, issuedAtMs: Long): String {
        val normalizedCode = code?.filter(Char::isLetterOrDigit)?.uppercase()?.takeIf { it.isNotBlank() }
        val server = serverUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        val base = when {
            normalizedCode == null -> "$SCHEME://$HOST"
            server == null -> "$SCHEME://$HOST/$normalizedCode"
            else -> "$SCHEME://$HOST/$normalizedCode?$QUERY_SERVER=${encode(server)}"
        }
        val separator = if (base.contains('?')) '&' else '?'
        return "$base$separator$QUERY_ISSUED_AT=${issuedAtMs.coerceAtLeast(0L) / 1_000L}"
    }

    /**
     * Reads a payload back, or null when it is not one of ours.
     *
     * Two different refusals, and the difference matters: a URI that is not the
     * party scheme at all, or that carries a code the right length and still
     * unusable, is [TapVerdict.NotAnInvite]. A URI of ours with no code at all
     * is a phone saying it has no party — [TapVerdict.NotInParty].
     */
    fun parse(value: String?): TapInvite? {
        val uri = runCatching { URI(value?.trim() ?: return null) }.getOrNull() ?: return null
        if (!SCHEME.equals(uri.scheme, ignoreCase = true)) return null
        if (!HOST.equals(uri.host, ignoreCase = true)) return null

        val params = params(uri.rawQuery)
        val issuedAtMs = params[QUERY_ISSUED_AT]?.toLongOrNull()?.let { it * 1_000L } ?: 0L
        val rawCode = uri.path.orEmpty().trim('/').takeIf { it.isNotBlank() } ?: params[QUERY_CODE]

        if (rawCode == null) return TapInvite(code = null, serverUrl = null, issuedAtMs = issuedAtMs)

        val code = rawCode.filter(Char::isLetterOrDigit).uppercase()
        if (code.length != JamInvite.CODE_LENGTH) return null
        return TapInvite(
            code = code,
            serverUrl = params[QUERY_SERVER]?.let(::normalizeServer),
            issuedAtMs = issuedAtMs,
        )
    }

    /**
     * Whether a tapped payload should be acted on.
     *
     * The future-dated half is not paranoia: two phones do not share a clock,
     * and a payload a few seconds ahead of this device is a skewed clock rather
     * than an old tap. Only a payload that is behind by more than [staleAfterMs]
     * counts as stale, and a payload that never said when it was made is never
     * called stale — the server's own answer is the better judge there.
     */
    fun verdict(
        tap: TapInvite?,
        nowMs: Long,
        staleAfterMs: Long = STALE_AFTER_MS,
    ): TapVerdict {
        if (tap == null) return TapVerdict.NotAnInvite
        if (tap.code == null) return TapVerdict.NotInParty
        if (tap.issuedAtMs > 0L && nowMs > tap.issuedAtMs && nowMs - tap.issuedAtMs > staleAfterMs) {
            return TapVerdict.Stale
        }
        return TapVerdict.Join
    }

    private fun encode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)

    private fun params(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val parts = pair.split('=', limit = 2)
            val key = parts[0].lowercase()
            if (key.isBlank()) return@mapNotNull null
            val value = parts.getOrNull(1)
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                .orEmpty()
            key to value
        }.toMap()
    }

    /**
     * A server address as the join path wants it: absolute, no trailing slash.
     *
     * A payload is only ever written by this app, so this is less a parser than
     * a refusal — anything that does not come back out as a host is dropped,
     * and the invite then points at whichever server this device already uses.
     */
    private fun normalizeServer(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        val withScheme = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank()) return null
        return withScheme
    }
}
