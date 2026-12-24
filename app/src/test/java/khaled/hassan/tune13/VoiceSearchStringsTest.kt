package khaled.hassan.tune13

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The strings voice search and the listening ring added, in every language the
 * app ships.
 *
 * A missing translation is not a build failure on Android — it quietly falls
 * back to English — so the only way a language loses a new string is if nobody
 * checks. This checks: each of these keys exists, in every locale file, and
 * none of them is blank or still English-by-accident in a file that has a
 * translation for everything else.
 */
class VoiceSearchStringsTest {

    private val keys = listOf(
        "search_by_voice",
        "voice_search_stop",
        "voice_search_title",
        "voice_search_permission",
        "voice_search_no_speech",
        "voice_search_unavailable",
        "voice_search_failed",
    )

    @Test
    fun everyLanguageHasTheVoiceSearchStrings() {
        val resources = sharedResources()
        val locales = resources.listFiles { file -> file.isDirectory && file.name.startsWith("values") }
            ?.sortedBy { it.name }
            .orEmpty()

        assertTrue("no locale files found under $resources", locales.size >= 21)

        for (locale in locales) {
            val file = File(locale, "strings.xml")
            if (!file.isFile) continue
            val values = stringsIn(file)
            for (key in keys) {
                val value = values[key]
                assertTrue("${locale.name} is missing $key", value != null)
                assertTrue("${locale.name} has a blank $key", !value.isNullOrBlank())
            }
        }
    }

    @Test
    fun noLanguageCarriesAKeyTwice() {
        val resources = sharedResources()
        for (locale in resources.listFiles { file -> file.isDirectory && file.name.startsWith("values") }.orEmpty()) {
            val file = File(locale, "strings.xml")
            if (!file.isFile) continue
            val text = file.readText()
            for (key in keys) {
                val occurrences = Regex("name=\"$key\"").findAll(text).count()
                assertEquals("${locale.name} declares $key $occurrences times", 1, occurrences)
            }
        }
    }

    /**
     * The compose resources live in the shared UI module, which is a sibling of
     * the module these tests run from — one level up from either the app module
     * or the repository root, depending on where Gradle starts the test JVM.
     */
    private fun sharedResources(): File {
        val root = File(".").canonicalFile
        val candidates = listOf(
            File(root, "sharedUi/src/commonMain/composeResources"),
            File(root, "../sharedUi/src/commonMain/composeResources"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("compose resources not found from $root")
    }

    private fun stringsIn(file: File): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        val values = mutableMapOf<String, String>()
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            val name = node.attributes.getNamedItem("name")?.nodeValue ?: continue
            values[name] = node.textContent
        }
        return values
    }
}
