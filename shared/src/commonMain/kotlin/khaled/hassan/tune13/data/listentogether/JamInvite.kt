package khaled.hassan.tune13.data.listentogether

/**
 * The public invite URL for a party, and the only shape that is accepted back.
 *
 * Shared because both applications have to agree on it exactly: a link built on one and opened on
 * the other must resolve to the same code, and a link that is not this shape must be refused on
 * both rather than half-parsed into a join attempt.
 */
object JamInvite {

    const val ORIGIN = "https://khaledhassan12.github.io"

    /** How many characters a party code carries. */
    const val CODE_LENGTH = 6

    /**
     * The normalized party code, for the public invite URL shape only.
     *
     * Two shapes are read. `?c=<CODE>` is the current one: the code rides in the
     * query of a real file, so a static host answers it with the page and a 200
     * instead of its not-found page. `<CODE>` in the path is the shape shared
     * before that change, and those links keep working.
     */
    fun parse(value: String?): String? {
        val text = value?.trim() ?: return null
        val prefix = "$ORIGIN/invite/"
        if (!text.startsWith(prefix, ignoreCase = true)) return null
        // Not removePrefix: it is case-sensitive, and the check above is not.
        val rest = text.substring(prefix.length)
        val code = if (rest.startsWith("?")) {
            queryCode(rest.substringBefore('#'))
        } else {
            rest.substringBefore('?').substringBefore('#')
        } ?: return null
        if (code.length != CODE_LENGTH || !code.all(Char::isLetterOrDigit)) return null
        return code.uppercase()
    }

    private fun queryCode(query: String): String? = query.removePrefix("?")
        .split('&')
        .map { it.split('=', limit = 2) }
        .firstOrNull { it.size == 2 && it[0].equals("c", ignoreCase = true) }
        ?.get(1)

    fun url(code: String): String = "$ORIGIN/invite/?c=${code.uppercase()}"
}
