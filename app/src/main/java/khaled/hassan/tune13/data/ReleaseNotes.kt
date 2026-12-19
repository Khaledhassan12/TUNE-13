package khaled.hassan.tune13.data

import java.util.Locale

/**
 * A GitHub release body carries one section per language, each under a
 * `## <Language>` heading, and the app used to render all of them at once —
 * English above Arabic, whichever language the app was in. Only the section that
 * matches the language the app is running in is shown now; English is the
 * fallback when there is no section for that language.
 *
 * The body keeps every section so the release page stays readable to anyone.
 * Anything before the first heading (the title) and anything after the closing
 * `---` (credits, licence) is always kept: those are not language sections.
 */
object ReleaseNotes {

    private val SECTION = Regex("""^##\s+(.+?)\s*$""")

    /** Language tag a heading stands for, or null when it is not a language we know. */
    private fun languageOf(heading: String): String? = when (heading.trim().lowercase(Locale.ROOT)) {
        "english", "en" -> "en"
        "arabic", "العربية", "عربي", "العربي", "ar" -> "ar"
        else -> null
    }

    fun forLanguage(body: String?, language: String): String? {
        if (body.isNullOrBlank()) return null
        val lines = body.lines()

        val preamble = mutableListOf<String>()
        val sections = mutableListOf<Triple<String?, MutableList<String>, String>>() // lang, lines, heading
        val tail = mutableListOf<String>()

        var current: Triple<String?, MutableList<String>, String>? = null
        var inTail = false
        for (line in lines) {
            if (inTail) {
                tail += line
                continue
            }
            if (line.trim() == "---") {
                inTail = true
                tail += line
                continue
            }
            val heading = SECTION.matchEntire(line)
            if (heading != null) {
                val title = heading.groupValues[1]
                val section = Triple(languageOf(title), mutableListOf<String>(), title)
                sections += section
                current = section
                continue
            }
            if (current == null) preamble += line else current.second += line
        }

        if (sections.isEmpty()) return body.trim()

        val wanted = language.trim().lowercase(Locale.ROOT).substringBefore('-')
        val chosen = sections.firstOrNull { it.first == wanted }
            ?: sections.firstOrNull { it.first == "en" }
            ?: sections.first()

        val out = StringBuilder()
        preamble.joinToString("\n").trim().takeIf { it.isNotEmpty() }?.let { out.append(it).append("\n\n") }
        out.append(chosen.second.joinToString("\n").trim())
        val rest = tail.joinToString("\n").trim()
        if (rest.isNotEmpty()) out.append("\n\n").append(rest)
        return out.toString().trim()
    }
}
