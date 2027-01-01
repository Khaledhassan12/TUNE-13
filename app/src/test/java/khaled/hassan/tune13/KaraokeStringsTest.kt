package khaled.hassan.tune13

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * What Settings says when Karaoke runs the vocals alone: the line that says so, and the
 * six reasons it can give under it, in every language the app ships.
 *
 * The words cannot be resolved without a phone (they are Android resources), so this reads
 * the files the way [LocaleStringsTest] does. Each reason has to be there, read as plain
 * text with no markup, and keep the figures its sentence quotes: a missing or mistranslated
 * one is not a build failure, it just shows up wrong on someone's phone.
 */
class KaraokeStringsTest {

    /** The line, then the six reasons the shortfall bullets are built from. */
    private val keys = listOf(
        "karaoke_setting_vocals_only",
        "karaoke_reason_low_ram",
        "karaoke_reason_memory",
        "karaoke_reason_cores",
        "karaoke_reason_32bit",
        "karaoke_reason_too_slow",
        "karaoke_reason_too_slow_untimed",
        // The line for the one reason that is not the phone's: the stem model is not here.
        "karaoke_setting_stem_model_missing",
    )

    private val reasons = keys.drop(1)

    @Test
    fun everyLanguageSaysWhyKaraokeHasTheVocalsAlone() {
        val locales = localeFiles()
        assertTrue("expected every locale the app ships, found ${locales.size}", locales.size >= 21)
        for (file in locales) {
            val strings = stringsIn(file)
            for (key in keys) {
                val value = strings[key]
                assertTrue("${file.parentFile.name} is missing $key", value != null)
                assertTrue("${file.parentFile.name} has a blank $key", !value.isNullOrBlank())
                val text = value.orEmpty()
                assertTrue("${file.parentFile.name} $key carries markup: $text", !text.contains("<") && !text.contains("&"))
            }
        }
    }

    @Test
    fun everyReasonQuotesTheSameFiguresAsTheEnglish() {
        val english = stringsIn(File(resDir(), "values/strings.xml"))
        for (file in localeFiles()) {
            val strings = stringsIn(file)
            for (key in reasons) {
                assertEquals(
                    "${file.parentFile.name} $key quotes different figures than the English",
                    placeholders(english.getValue(key)),
                    placeholders(strings.getValue(key)),
                )
            }
        }
    }

    @Test
    fun noLanguageCarriesAReasonTwice() {
        for (file in localeFiles()) {
            val text = file.readText()
            for (key in keys) {
                val occurrences = Regex("name=\"$key\"").findAll(text).count()
                assertEquals("${file.parentFile.name} declares $key $occurrences times", 1, occurrences)
            }
        }
    }

    /** Every strings.xml under the app's res directory, the default catalogue included. */
    private fun localeFiles(): List<File> {
        val root = resDir()
        val locales = root.listFiles { file -> file.isDirectory && file.name.startsWith("values") }
            ?.mapNotNull { dir -> File(dir, "strings.xml").takeIf { it.isFile } }
            ?.sortedBy { it.parentFile.name }
            .orEmpty()
        return locales
    }

    private fun resDir(): File {
        val projectRoot = File(".").canonicalFile
        return listOf(File(projectRoot, "app/src/main/res"), File(projectRoot, "src/main/res"))
            .firstOrNull { it.isDirectory }
            ?: error("app resources not found from $projectRoot")
    }

    private fun stringsIn(file: File): Map<String, String> {
        val document: Document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        val out = mutableMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as Element
            val name = element.getAttribute("name")
            if (name.isNotEmpty()) out[name] = element.textContent
        }
        return out
    }

    /** The figures a sentence quotes, as `%1$s` / `%2$d` positions. */
    private fun placeholders(text: String): List<String> =
        Regex("%(\\d+)\\$[sd]").findAll(text).map { it.groupValues[1] }.distinct().sorted().toList()
}
