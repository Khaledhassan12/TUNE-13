package khaled.hassan.tune13.playback

/**
 * What opening the app does, decided from the two switches in Settings.
 *
 * The queued resume is spent on every open, whichever way the decision goes. It is a flag a
 * killed process leaves behind, so leaving it unread while the switches say "nothing" would
 * only mean it fires later: the listener turns a switch back on, and a song they did not ask
 * for starts on an open that had nothing to do with the one that died.
 *
 * Read once per process. A rotation, a return from the background and a second activity do not
 * open the app, and only the first one should start anything.
 */
object ResumeOnOpen {
    enum class Decision {
        /** Nothing starts; the app opens exactly as it was left, waiting to be asked. */
        NOTHING,

        /** Start the song the app came back to. */
        LAST_SONG,

        /** Start a song out of the listener's own history. */
        RANDOM_PICK,
    }

    private var spent = false

    /**
     * [masterOn] is the "start playing when the app opens" switch, [lastSongOn] the
     * "start with the last song" one under it. Called by the one place that knows the app has
     * just been opened — see MainActivity.
     */
    fun decide(masterOn: Boolean, lastSongOn: Boolean): Decision {
        if (spent) return Decision.NOTHING
        spent = true
        val queued = PlaybackRecovery.takeResume()
        if (!masterOn) return Decision.NOTHING
        if (!lastSongOn) return Decision.RANDOM_PICK
        return if (queued) Decision.LAST_SONG else Decision.NOTHING
    }

    /** A fresh process, for tests. */
    internal fun resetForTests() {
        spent = false
    }
}
