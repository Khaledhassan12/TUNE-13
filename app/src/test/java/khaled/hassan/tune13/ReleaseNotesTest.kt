package khaled.hassan.tune13

import khaled.hassan.tune13.data.ReleaseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The update sheet shows one language, not every section of the release body. */
class ReleaseNotesTest {

    private val body = """
        # TUNE 13

        ## English

        **New icon** 🎨
        Twelve versions to pick from.

        ## العربية

        **أيقونة جديدة** 🎨
        فيه ١٢ شكل تختار منهم.

        ---

        Thankfully The Developers: Kha Led Hassan / TAJ AI ASSISTANT
    """.trimIndent()

    @Test
    fun englishAppSeesOnlyEnglish() {
        val shown = ReleaseNotes.forLanguage(body, "en")!!
        assertTrue(shown.contains("Twelve versions"))
        assertFalse("Arabic must not be shown to an English app", shown.contains("أيقونة"))
    }

    @Test
    fun arabicAppSeesOnlyArabic() {
        val shown = ReleaseNotes.forLanguage(body, "ar")!!
        assertTrue(shown.contains("١٢ شكل"))
        assertFalse("English must not be shown to an Arabic app", shown.contains("Twelve versions"))
    }

    @Test
    fun regionalArabicStillMatches() {
        val shown = ReleaseNotes.forLanguage(body, "ar-EG")!!
        assertTrue(shown.contains("١٢ شكل"))
        assertFalse(shown.contains("Twelve versions"))
    }

    @Test
    fun unmatchedLanguageFallsBackToEnglish() {
        val shown = ReleaseNotes.forLanguage(body, "fr")!!
        assertTrue(shown.contains("Twelve versions"))
        assertFalse(shown.contains("أيقونة"))
    }

    @Test
    fun creditsSurviveInEveryLanguage() {
        for (language in listOf("en", "ar", "fr")) {
            val shown = ReleaseNotes.forLanguage(body, language)!!
            assertTrue("credits must always be kept", shown.contains("Thankfully The Developers"))
        }
    }

    @Test
    fun bodyWithoutSectionsIsReturnedWhole() {
        val plain = "Short note, no headings."
        assertEquals(plain, ReleaseNotes.forLanguage(plain, "ar"))
    }

    @Test
    fun blankBodyGivesNothing() {
        assertEquals(null, ReleaseNotes.forLanguage(null, "en"))
        assertEquals(null, ReleaseNotes.forLanguage("   ", "en"))
    }
}
