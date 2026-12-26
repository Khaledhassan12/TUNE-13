package khaled.hassan.tune13

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The two string mistakes aapt2 actually fails the resource merge on.
 *
 * - An apostrophe that is neither escaped nor inside a quoted value: "Invalid
 *   unicode escape sequence in string", and nothing compiles after it. That is
 *   what took CI down once, in lock_screen_footer.
 * - A percent that is not a specifier, in a string that IS a format string —
 *   one carrying a real `%1$d`-style specifier elsewhere — and is not marked
 *   `formatted="false"`.
 *
 * A lone percent in a plain string is deliberately tolerated, because aapt2
 * tolerates it and the app ships several: shelf_100_on_repeat is "100% on
 * repeat" in English, "100% en bucle" in Spanish, "100% no repeat" in
 * Portuguese, "100 % på repeat" in Swedish and a Thai variant. Do not tighten
 * this into a failure on those: changing shipped text is the owner's call, and
 * a test that goes red on strings main is green with gets deleted by the next
 * person who trips over it.
 *
 * Whitespace is not checked either: a handful of Replay strings end in a space
 * on purpose, because a number follows them.
 */
class StringEscapesTest {

    companion object {
        private val resDir: File by lazy {
            val projectRoot = File(".").canonicalFile
            if (File(projectRoot, "app/src/main/res").exists()) {
                File(projectRoot, "app/src/main/res")
            } else {
                File(projectRoot, "src/main/res")
            }
        }

        /**
         * A real format specifier: `%s`, `%1$d`, `%.2f`, `%-5s`. No space flag,
         * which is what once made "100% no repeat" look like one, and only the
         * conversions that exist.
         */
        private val formatSpec = Regex("""%(?:\d+\$)?[-#+,(0]*\d*(?:\.\d+)?[sdfxXoegcba]""")
    }

    @Test
    fun everyStringEscapesItsApostrophesAndPercents() {
        val offenders = mutableListOf<String>()

        resDir.listFiles { file -> file.isDirectory && file.name.startsWith("values") }
            ?.sortedBy { it.name }
            ?.forEach { dir ->
                val file = File(dir, "strings.xml")
                if (!file.exists()) return@forEach
                val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                val nodes = doc.getElementsByTagName("string")
                for (index in 0 until nodes.length) {
                    val element = nodes.item(index) as Element
                    val name = element.getAttribute("name")
                    val value = element.textContent
                    val quoted = value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")
                    if (!quoted && hasUnescapedApostrophe(value)) {
                        offenders += "${dir.name}/strings.xml: $name has an unescaped apostrophe"
                    }
                    val formatted = element.getAttribute("formatted") == "false"
                    if (!formatted && hasBarePercentInFormatString(value)) {
                        offenders += "${dir.name}/strings.xml: $name has a bare percent in a format string"
                    }
                }
            }

        assertTrue(
            "aapt2 fails the merge on these:\n${offenders.joinToString("\n")}",
            offenders.isEmpty(),
        )
    }

    /** An apostrophe that is not preceded by a backslash. */
    private fun hasUnescapedApostrophe(value: String): Boolean =
        value.indices.any { i -> value[i] == '\'' && (i == 0 || value[i - 1] != '\\') }

    /**
     * A percent left over once the real specifiers and `%%` are taken out, in a
     * string that carries at least one real specifier — the only case aapt2
     * refuses. A plain string that merely says "100%" is not one of them.
     */
    private fun hasBarePercentInFormatString(value: String): Boolean {
        if (!formatSpec.containsMatchIn(value)) return false
        return '%' in formatSpec.replace(value, "").replace("%%", "")
    }
}
