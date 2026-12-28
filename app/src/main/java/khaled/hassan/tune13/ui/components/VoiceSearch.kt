package khaled.hassan.tune13.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.chrisbanes.haze.HazeState
import khaled.hassan.tune13.R
import khaled.hassan.tune13.sharedui.resources.Res as SharedRes
import khaled.hassan.tune13.sharedui.resources.voice_search_failed
import khaled.hassan.tune13.sharedui.resources.voice_search_no_speech
import khaled.hassan.tune13.sharedui.resources.voice_search_permission
import khaled.hassan.tune13.sharedui.resources.voice_search_title
import khaled.hassan.tune13.sharedui.resources.voice_search_unavailable
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

/**
 * The search field's microphone, as the app runs it.
 *
 * [listening] is true between the tap and the answer, which is what the field's
 * own icon follows; [problem] is set when a take ended without words and stays
 * set until the listener has read it, which is what [VoiceSearchAlert] draws.
 * [toggle] starts a take or stops the one running — the same tap both ways,
 * because the microphone in the field is the only control there is.
 */
class VoiceSearchHandle internal constructor(
    val listening: Boolean,
    val problem: VoiceSearchProblem?,
    val toggle: () -> Unit,
    val dismissProblem: () -> Unit,
)

/**
 * Listening for words rather than for a song.
 *
 * Android's own recogniser does the listening, so there is nothing to add and
 * nothing to download: [SpeechRecognizer] is in the platform. What this owns is
 * the three things the platform leaves to the app — the microphone grant, a
 * phone with no recogniser at all, and a take that hears nothing — each of
 * which ends in a sentence on screen rather than a crash or a tap that does
 * nothing at all.
 *
 * A take is cancelled when the app leaves the foreground: a microphone that
 * keeps listening behind the home screen is not something anyone asked for.
 */
@Composable
fun rememberVoiceSearch(onHeard: (String) -> Unit): VoiceSearchHandle {
    val context = LocalContext.current
    // The field's query changes with every keystroke; the callback a take
    // answers must be the newest one, not the one this composable started with.
    val heard = rememberUpdatedState(onHeard)
    var listening by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<VoiceSearchProblem?>(null) }
    // The disclosure that has to come before the system prompt, the same shape
    // the recognition sheet uses: explain the microphone, take an affirmative
    // tap, then ask Android.
    var askDisclosure by remember { mutableStateOf(false) }
    // Made once and kept: building a recogniser per tap costs a connection to
    // the recognition service, and the first take of a fresh one is clipped.
    // Not Compose state — nothing draws from it.
    val slot = remember { SpeechRecognizerSlot() }

    val listener = remember {
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onEndOfSpeech() = Unit

            override fun onResults(results: Bundle?) {
                listening = false
                val words = voiceSearchQuery(
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION),
                )
                if (words == null) {
                    problem = VoiceSearchProblem.NoSpeech
                } else {
                    heard.value(words)
                }
            }

            override fun onError(error: Int) {
                listening = false
                problem = voiceSearchProblemFor(error)
            }
        }
    }

    fun stop() {
        slot.recognizer?.cancel()
        listening = false
    }

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            problem = VoiceSearchProblem.Unavailable
            return
        }
        // Lit before the take begins, not after: the first frame following the
        // tap is the one that has to say the tap was heard, and a recogniser
        // that takes a moment to come up would otherwise leave the field
        // looking untouched until it did.
        listening = true
        // A recogniser that is busy, has gone away, or refuses the intent
        // throws out of these two calls. That is the same sentence to the
        // listener as any other take that failed, and it is not a reason to
        // bring the app down.
        val started = runCatching {
            val recognizer = slot.recognizer
                ?: SpeechRecognizer.createSpeechRecognizer(context).also { slot.recognizer = it }
            recognizer.setRecognitionListener(listener)
            recognizer.startListening(recognitionIntent())
        }
        if (started.isFailure) {
            listening = false
            problem = VoiceSearchProblem.Failed
        }
    }

    // The grant is asked for at the tap, the way the listening sheet asks for
    // it: that is the moment a microphone makes sense, and the only moment the
    // request reads as an answer to something the listener did.
    val askForMicrophone = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) start() else problem = VoiceSearchProblem.Permission
    }

    val toggle = {
        // What the tap does is a rule of its own, and it is tested there: four
        // answers, and only one of them is "listen".
        when (
            voiceSearchActionFor(
                listening = listening,
                recogniserAvailable = SpeechRecognizer.isRecognitionAvailable(context),
                microphoneGranted = context.hasMicrophone(),
            )
        ) {
            VoiceSearchAction.Stop -> stop()
            VoiceSearchAction.Unavailable -> problem = VoiceSearchProblem.Unavailable
            VoiceSearchAction.AskForMicrophone -> {
                problem = null
                askDisclosure = true
            }
            VoiceSearchAction.Start -> {
                problem = null
                start()
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (listening) stop()
    }

    DisposableEffect(Unit) {
        onDispose {
            slot.recognizer?.destroy()
            slot.recognizer = null
        }
    }

    if (askDisclosure) {
        AlertDialog(
            onDismissRequest = { askDisclosure = false },
            title = { Text(androidx.compose.ui.res.stringResource(R.string.voice_search_disclosure_title)) },
            text = { Text(androidx.compose.ui.res.stringResource(R.string.voice_search_disclosure_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askDisclosure = false
                        askForMicrophone.launch(Manifest.permission.RECORD_AUDIO)
                    },
                ) {
                    Text(androidx.compose.ui.res.stringResource(R.string.voice_search_disclosure_allow))
                }
            },
            dismissButton = {
                TextButton(onClick = { askDisclosure = false }) {
                    Text(androidx.compose.ui.res.stringResource(R.string.cancel))
                }
            },
        )
    }

    return VoiceSearchHandle(
        listening = listening,
        problem = problem,
        toggle = toggle,
        dismissProblem = { problem = null },
    )
}

/**
 * Says why a take came back empty, in the app's own alert rather than a toast:
 * "allow the microphone" is an instruction, and it is gone before it is read if
 * it flashes at the bottom of the screen for two seconds.
 */
@Composable
fun VoiceSearchAlert(hazeState: HazeState, handle: VoiceSearchHandle) {
    val problem = handle.problem ?: return
    InfoAlert(
        hazeState = hazeState,
        // In a window of its own, because this alert is raised from inside the
        // search field's own pill: the field's slot in the top bar is a clipped
        // 44 dp box, so an alert drawn there is a scrim and a card squeezed
        // into the field - the box over the search box he reported - and its
        // scrim swallows the field's own taps. In its own window the scrim
        // covers the page, a tap outside dismisses it, and the field is usable
        // again the moment it closes, with no second tap.
        inOwnWindow = true,
        title = stringResource(SharedRes.string.voice_search_title),
        description = when (problem) {
            VoiceSearchProblem.NoSpeech -> stringResource(SharedRes.string.voice_search_no_speech)
            VoiceSearchProblem.Permission -> stringResource(SharedRes.string.voice_search_permission)
            VoiceSearchProblem.Unavailable -> stringResource(SharedRes.string.voice_search_unavailable)
            VoiceSearchProblem.Failed -> stringResource(SharedRes.string.voice_search_failed)
        },
        onDismiss = handle.dismissProblem,
    )
}

/** The one recogniser this field talks to, held outside Compose's own state. */
private class SpeechRecognizerSlot {
    var recognizer: SpeechRecognizer? = null
}

/**
 * What the recogniser is asked for: free-form words in the language the app is
 * being read in, and one answer, which is all a search field needs.
 */
private fun recognitionIntent(): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
    }

private fun Context.hasMicrophone(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
