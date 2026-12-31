package khaled.hassan.tune13

import android.util.Log

/**
 * Runs the store initialisations that happen at start-up one at a time, so one
 * failing does not take the rest with it.
 *
 * The eleven stores opened on the startup thread ran as one plain block. A throw
 * anywhere in it ended the thread silently — `join()` returns normally — and
 * every store after the failing one stayed uninitialised. The app then started,
 * and crashed at the first search or the first play with
 * `UninitializedPropertyAccessException`, far from the line that caused it.
 * That is the same family as 1.18.12's launch crash, in the opposite direction:
 * that one threw on the main thread and closed the app, this one does not throw
 * at all and leaves the failure for later.
 *
 * A store that fails is still a broken feature and is logged as one. What it
 * must not be is ten other features' failure.
 */
internal object StartupSteps {

    private const val TAG = "Tune 13"

    /** Replaced by tests; logs otherwise. */
    internal var onFailure: (String, Throwable) -> Unit = { name, error ->
        Log.e(TAG, "startup step \"$name\" failed; carrying on with the rest", error)
        // Logged and carried on, and also reported: a store that fails here
        // leaves a feature broken without crashing anything, which is exactly the
        // fault nobody would ever report by hand. The report is held until the
        // saved settings say whether reports are wanted.
        runCatching {
            khaled.hassan.tune13.data.crash.CrashReporter.startupFailure(name, error)
        }
    }

    /**
     * Runs [block], logging and swallowing an [Exception] so the next step runs.
     *
     * Deliberately not `Throwable`: an [Error] (out of memory, a broken verifier)
     * leaves the process in a state no later step should paper over.
     */
    fun run(name: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Exception) {
            runCatching { onFailure(name, error) }
        }
    }
}
