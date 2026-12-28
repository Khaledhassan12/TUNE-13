package khaled.hassan.tune13

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every locale folder on disk translates every key, not only the languages the
 * picker offers.
 *
 * [LocaleStringsTest] walks `SUPPORTED_LANGUAGES`, so a folder that exists but
 * is not in the picker is never checked — `values-zh-rHK` and
 * `values-b+zh+Hant` sat 37 keys short for exactly that reason. A folder on
 * disk is a folder Android can hand to a user whose phone is set to that
 * language, so it is a folder that has to be complete.
 *
 * A `values-*` folder is a locale folder when it holds a `strings.xml`:
 * `values-night` and `values-v31` hold themes and dimens, and are not languages.
 */
class LocaleFolderCoverageTest {

    private val resDir: File by lazy {
        val projectRoot = File(".").canonicalFile
        if (File(projectRoot, "app/src/main/res").exists()) {
            File(projectRoot, "app/src/main/res")
        } else {
            File(projectRoot, "src/main/res")
        }
    }

    private fun parse(file: File): Document =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)

    private fun keysIn(doc: Document): Set<String> {
        val keys = mutableSetOf<String>()
        for (tagName in listOf("string", "plurals", "string-array")) {
            val nodes = doc.getElementsByTagName(tagName)
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                if (element.getAttribute("translatable") == "false") continue
                val name = element.getAttribute("name")
                if (name.isNotEmpty()) keys.add(name)
            }
        }
        return keys
    }

    @Test
    fun `every locale folder on disk carries every base key`() {
        val baseKeys = keysIn(parse(File(resDir, "values/strings.xml")))
        assertTrue("values/strings.xml has no keys", baseKeys.isNotEmpty())

        val localeDirs = resDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("values-") }
            ?.filter { File(it, "strings.xml").exists() }
            ?.sortedBy { it.name }
            .orEmpty()

        assertTrue("no locale folders found under $resDir", localeDirs.isNotEmpty())

        val incomplete = localeDirs.mapNotNull { dir ->
            val missing = baseKeys - keysIn(parse(File(dir, "strings.xml")))
            if (missing.isEmpty()) null else "${dir.name} is missing ${missing.size}: ${missing.sorted()}"
        }

        assertTrue(incomplete.joinToString("\n"), incomplete.isEmpty())
    }
}
