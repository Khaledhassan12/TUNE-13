package khaled.hassan.tune13.auth

/**
 * What the sign-in bar says about the page the in-app browser is on.
 *
 * A sign-in that happens inside the app is only as honest as its address bar:
 * the listener has to be able to see for themselves that the page asking for a
 * password is Google's, and not something that merely looks like it. Deciding
 * which hosts are Google's happens here, in one place, so the chip in the bar
 * and the line under the page can never disagree about it.
 */
data class SignInHost(val host: String, val google: Boolean) {
    /**
     * Whether this is Google's login page rather than the page it hands the
     * session back to. The two want different things said about them: a
     * password field deserves the line under the page, and YouTube Music —
     * Google's too, but not a page anything is typed into — does not.
     */
    val accountsPage: Boolean get() = google && host != YOUTUBE && !host.endsWith(".$YOUTUBE")

    private companion object {
        const val YOUTUBE = "youtube.com"
    }
}

/**
 * The host of [url], or null when there is no address to read one from.
 *
 * Plain string work rather than `android.net.Uri`: this is read on every page
 * the browser loads and answered by a test, and neither wants a framework
 * class behind it. Null covers `about:blank`, the `data:` pages a redirect
 * passes through, and anything else without a scheme.
 */
fun signInHostOf(url: String?): SignInHost? {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val afterScheme = raw.substringAfter("://", missingDelimiterValue = "")
    if (afterScheme.isEmpty()) return null
    val authority = afterScheme
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
    val host = authority
        // A URL may carry credentials in front of the host; the host is what
        // follows the last @, not what precedes it.
        .substringAfterLast('@')
        // The port is not part of the name being shown.
        .substringBefore(':')
        // `accounts.google.com.` is the same host as without the dot, and
        // would otherwise read as a different one.
        .trimEnd('.')
        .lowercase()
    if (host.isEmpty()) return null
    return SignInHost(host = host, google = isGoogleHost(host))
}

/**
 * Whether [host] is one of Google's own, by domain rather than by prefix:
 * `google.com.evil.example` ends in a Google-looking string and is not Google,
 * and a comparison against the label boundary is what tells the two apart.
 *
 * youtube.com counts because the login ends on it: Google hands the session
 * back through accounts.youtube.com and music.youtube.com, and a chip that
 * went amber on the page it had just sent the listener to would teach them to
 * ignore it.
 */
private fun isGoogleHost(host: String): Boolean =
    GOOGLE_DOMAINS.any { domain -> host == domain || host.endsWith(".$domain") }

private val GOOGLE_DOMAINS = listOf("google.com", "youtube.com")
