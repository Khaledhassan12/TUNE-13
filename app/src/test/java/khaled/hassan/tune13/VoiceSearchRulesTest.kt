package khaled.hassan.tune13

import khaled.hassan.tune13.ui.components.VoiceSearchProblem
import khaled.hassan.tune13.ui.components.voiceSearchProblemFor
import khaled.hassan.tune13.ui.components.voiceSearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The two decisions a voice search makes that are not the recogniser's:
 * what a failed take means, and which words go in the field.
 */
class VoiceSearchRulesTest {

    @Test
    fun aSilentTakeIsNothingHeard() {
        // SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        assertEquals(VoiceSearchProblem.NoSpeech, voiceSearchProblemFor(6))
        // SpeechRecognizer.ERROR_NO_MATCH
        assertEquals(VoiceSearchProblem.NoSpeech, voiceSearchProblemFor(7))
    }

    @Test
    fun aLostGrantIsAPermissionProblem() {
        // SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
        assertEquals(VoiceSearchProblem.Permission, voiceSearchProblemFor(9))
    }

    @Test
    fun everythingElseIsOneFailure() {
        // Network, network timeout, audio, server, client, busy, too many
        // requests, and the language codes: the listener is told the same thing.
        for (code in listOf(1, 2, 3, 4, 5, 8, 10, 11, 12, 13, 14)) {
            assertEquals("error $code", VoiceSearchProblem.Failed, voiceSearchProblemFor(code))
        }
    }

    @Test
    fun anUnknownCodeIsStillAFailure() {
        // A vendor recogniser may report a code the platform does not define.
        assertEquals(VoiceSearchProblem.Failed, voiceSearchProblemFor(99))
    }

    @Test
    fun theFirstWordsAreTheOnesSearched() {
        assertEquals("dancing queen", voiceSearchQuery(listOf("dancing queen", "dancing queens")))
    }

    @Test
    fun wordsAreTrimmed() {
        assertEquals("dancing queen", voiceSearchQuery(listOf("  dancing queen  ")))
    }

    @Test
    fun blankCandidatesAreSkipped() {
        assertEquals("abba", voiceSearchQuery(listOf("", "   ", "abba")))
    }

    @Test
    fun nothingHeardIsNoQueryAtAll() {
        assertNull(voiceSearchQuery(null))
        assertNull(voiceSearchQuery(emptyList()))
        assertNull(voiceSearchQuery(listOf("", "   ")))
    }
}
