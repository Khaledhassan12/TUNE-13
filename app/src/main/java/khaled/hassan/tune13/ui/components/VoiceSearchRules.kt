package khaled.hassan.tune13.ui.components

/**
 * What a voice search can come back with that is not words, in the four cases
 * the app says something different about.
 *
 * Kept apart from the recogniser itself so the rules can be read and tested on
 * a plain JVM: the Android class that reports the errors cannot be built
 * outside a device, and these two rules are the whole of the decision.
 */
enum class VoiceSearchProblem {
    /** The take ended with nothing in it — silence, or words too far away. */
    NoSpeech,

    /** The microphone was refused, so there was nothing to listen with. */
    Permission,

    /** This phone has no recogniser installed to ask. */
    Unavailable,

    /** The recogniser was there and did not answer: no network, busy, an error. */
    Failed,
}

/**
 * What a tap on the microphone does, out of what the phone has and what the
 * field is already doing.
 *
 * Kept here with the other two rules so it can be read and tested on a plain
 * JVM: the tap is the whole of the field's behaviour, and each of the four
 * answers is a different thing to do with the microphone.
 */
enum class VoiceSearchAction {
    /** A take is running: the same tap ends it. */
    Stop,

    /** Nothing has been granted yet, so ask - the tap is the moment it makes sense. */
    AskForMicrophone,

    /** This phone has no recogniser to give the microphone to. */
    Unavailable,

    /** Listen. */
    Start,
}

fun voiceSearchActionFor(
    listening: Boolean,
    recogniserAvailable: Boolean,
    microphoneGranted: Boolean,
): VoiceSearchAction = when {
    listening -> VoiceSearchAction.Stop
    !recogniserAvailable -> VoiceSearchAction.Unavailable
    !microphoneGranted -> VoiceSearchAction.AskForMicrophone
    else -> VoiceSearchAction.Start
}

/**
 * The problem a [android.speech.SpeechRecognizer] error code means.
 *
 * The codes are written as numbers rather than read from the framework, so this
 * can be exercised in a unit test — and each one is named here against the
 * constant it stands for, which is the only place that mapping is written down.
 */
fun voiceSearchProblemFor(errorCode: Int): VoiceSearchProblem = when (errorCode) {
    // ERROR_SPEECH_TIMEOUT, ERROR_NO_MATCH: it listened and heard no words.
    6, 7 -> VoiceSearchProblem.NoSpeech
    // ERROR_INSUFFICIENT_PERMISSIONS: the grant went away under the take.
    9 -> VoiceSearchProblem.Permission
    // Everything else — network, server, client, audio, busy, too many
    // requests — is the same sentence to the listener: it did not work.
    else -> VoiceSearchProblem.Failed
}

/**
 * The words to put in the field, out of what the recogniser heard.
 *
 * The first non-blank candidate, trimmed: the recogniser's own best guess is
 * first in the list, and a take that produced only blanks is the same as one
 * that produced nothing.
 */
fun voiceSearchQuery(candidates: List<String>?): String? =
    candidates
        ?.firstOrNull { it.isNotBlank() }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
