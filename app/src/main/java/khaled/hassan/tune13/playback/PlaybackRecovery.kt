package khaled.hassan.tune13.playback

import android.content.Context
import android.content.SharedPreferences

/**
 * Whether music was playing when this process last stopped, and what the app does about it the
 * next time it is opened.
 *
 * A phone that kills the app mid-song takes the audio with it: the decoder lives in this
 * process, so the music simply stops and the notification goes with it. Android's own answer is
 * to restart the service, not the music, and restarting playback from the background is both
 * refused on Android 12 and the kind of timer that wakes a phone for nothing. What the app can
 * do is notice, on the next launch, that it was playing when it went away, and pick the song up
 * where it stopped — which is what somebody in the middle of a song actually wants.
 *
 * So the service writes this while it plays and clears it the moment playback pauses or stops on
 * purpose, and the screen reads it once, when it opens. Both live in a small preference file of
 * their own, and a clear is committed rather than applied: a lost clear is exactly the unwanted
 * resume this exists to prevent, while a lost set costs one missed resume.
 *
 * It expires. A phone that killed the app a week ago has not been "in the middle of a song" for a
 * week, and opening the app to music nobody asked for is the opposite of picking up where
 * somebody left off — so the moment it was last playing is written with the flag, and a queue is
 * only picked up within [RESUME_WITHIN_MS] of it. The moment is rewritten once an hour while
 * playing, which keeps it honest through an album left on all evening without writing on every
 * frame.
 */
object PlaybackRecovery {

    private var prefs: SharedPreferences? = null

    /**
     * Whether anything has played in this process yet.
     *
     * A restarted service restores its queue paused and says so immediately, which would clear
     * the flag before the app ever read it. A process that has not played anything cannot clear
     * it; once something has, a pause counts again.
     */
    private var played = false

    /** The one line about the phone closing the app is owed at most once, ever. */
    private var told = false

    /** The clock, replaced by tests so an expiry can be checked without waiting for one. */
    internal var clock: () -> Long = { System.currentTimeMillis() }

    fun install(context: Context) {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = stored
        told = stored.getBoolean(KEY_TOLD, false)
        // A process that has just started has played nothing in it yet.
        played = false
    }

    /**
     * The player is playing, or has stopped on purpose. Called by
     * [PlaybackService][khaled.hassan.tune13.playback.PlaybackService] as the player's own state
     * changes, which is why it says nothing about a restored queue that was never playing.
     */
    fun notePlaying(playing: Boolean) {
        val stored = prefs ?: return
        if (playing) {
            played = true
        } else if (!played) {
            return
        }
        val now = clock()
        val wasPlaying = stored.getBoolean(KEY_PLAYING, false)
        // While playing, the moment is kept fresh so an evening of music is not mistaken for an
        // old one; a pause is written once and kept.
        if (playing == wasPlaying &&
            (!playing || now - stored.getLong(KEY_PLAYING_AT, 0L) < KEEP_FRESH_MS)
        ) {
            return
        }
        val editor = stored.edit().putBoolean(KEY_PLAYING, playing)
        if (playing) editor.putLong(KEY_PLAYING_AT, now)
        if (playing) editor.apply() else editor.commit()
    }

    /**
     * Whether this launch should pick up where the phone killed it. True once per kill: the flag
     * is cleared as it is read, so a second screen opening does not start the song again, and
     * false once the last playing moment is older than [RESUME_WITHIN_MS] — a phone left playing
     * last week should not start music when the app is opened.
     */
    fun takeResume(): Boolean {
        val stored = prefs ?: return false
        if (!stored.getBoolean(KEY_PLAYING, false)) return false
        val lastPlaying = stored.getLong(KEY_PLAYING_AT, 0L)
        stored.edit().putBoolean(KEY_PLAYING, false).commit()
        return clock() - lastPlaying <= RESUME_WITHIN_MS
    }

    /** Whether the app still owes its one line about the phone closing it; false once it has. */
    fun takeNotice(): Boolean {
        val stored = prefs ?: return false
        if (told) return false
        told = true
        stored.edit().putBoolean(KEY_TOLD, true).apply()
        return true
    }

    /** How long after the last playing moment a killed queue may still pick itself back up. */
    const val RESUME_WITHIN_MS = 12L * 60 * 60 * 1000

    /** How stale the stored moment may get before it is written again while the music plays. */
    private const val KEEP_FRESH_MS = 60L * 60 * 1000

    private const val PREFS = "playback_recovery"
    private const val KEY_PLAYING = "playing"
    private const val KEY_PLAYING_AT = "playing_at"
    private const val KEY_TOLD = "told"
}
