package khaled.hassan.tune13.data.listentogether

import khaled.hassan.tune13.data.sources.isLocalNetworkHost
import java.net.URI

/**
 * A party server address as the join path wants it: absolute, no trailing
 * slash, and never plain HTTP to somewhere on the internet.
 *
 * An invite is not authenticated. It arrives as a link in a chat or as a tag
 * read by a phone held against another one, and either can name any server it
 * likes, so the address it carries is untrusted input. The confirmation dialog
 * is what stops a hostile invite from moving a party somewhere else without
 * being asked, and it shows the address it is about to use, scheme included.
 *
 * What it could not do is tell the two schemes apart, so a link could ask a
 * listener to move their party to somebody's server over cleartext, where the
 * session (nickname, queue, what is playing) travels in the open. Plain HTTP is
 * therefore accepted only for an address that cannot leave the local network:
 * this phone, a private range, or a `.local` name, which is the self-hosted
 * party the invite path exists for. Anything else has to be HTTPS.
 *
 * Kept in one place because two parsers read invites, the link one and the tag
 * one, and they must not drift apart on what they accept.
 */
internal fun normalizePartyServerUrl(raw: String?): String? {
    val trimmed = raw?.trim()?.trimEnd('/') ?: return null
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
    val host = uri.host
    if (host.isNullOrBlank()) return null
    if (withScheme.startsWith("http://", ignoreCase = true) && !isLocalNetworkHost(host)) return null
    return withScheme
}
