package khaled.hassan.tune13.playback

/**
 * Whether opening the app starts the song it came back to.
 *
 * Two different things bring a song back when the app is opened, and the switch
 * in Settings governs only one of them. [LastPlayed] restores the queue and the
 * position, which happens either way - the app opens on the song he stopped,
 * paused, whether or not this is on. [PlaybackRecovery] is the half that starts
 * it, and that is the half the switch turns off.
 *
 * The queued resume is spent here, before the switch is read, and on purpose:
 * a flag written by a session that was playing must not sit there waiting for
 * somebody to turn the switch back on hours later and then start the song by
 * itself. Off means off, including for whatever was already queued.
 */
object ResumeOnOpen {

    /**
     * @param switchOn whether Settings has "start playing when the app opens" on.
     * @return whether the song should start now. Consumes the queued resume
     *   whether or not it answers true.
     */
    fun shouldStart(switchOn: Boolean): Boolean {
        val queued = PlaybackRecovery.takeResume()
        return switchOn && queued
    }
}
