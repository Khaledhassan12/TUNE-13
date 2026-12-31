package khaled.hassan.tune13

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import khaled.hassan.tune13.playback.PlaybackRecovery
import khaled.hassan.tune13.playback.ResumeOnOpen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the app remembers about music the phone killed, and what it does with it.
 *
 * Two things have to be true and they pull in opposite directions: a queue that was playing when
 * the process died comes back on the next launch, and a queue somebody paused stays paused. Both
 * live in one flag, so these are the cases that decide which of the two a given sequence of
 * events lands on. Robolectric because the flag is a preference file, and the whole point is that
 * it survives the process that wrote it.
 */
@RunWith(RobolectricTestRunner::class)
// Pinned like the rest of the Robolectric tests here: without it the runner
// picks the app's target SDK, which this Robolectric cannot provide, and every
// test in the class fails before it runs.
@Config(sdk = [34])
class PlaybackRecoveryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A clock the tests can move, so an expiry can be checked without waiting for one. */
    private var now = 1_000_000L

    @Before
    fun clearTheFile() {
        context.getSharedPreferences("playback_recovery", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        now = 1_000_000L
        PlaybackRecovery.clock = { now }
        PlaybackRecovery.install(context)
    }

    /** A fresh process, reading the file the last one left behind. */
    private fun restart() = PlaybackRecovery.install(context)

    @Test
    fun aFreshInstallHasNothingToResume() {
        assertFalse(PlaybackRecovery.takeResume())
    }

    @Test
    fun aKillMidSongResumesOnTheNextLaunchOnce() {
        PlaybackRecovery.notePlaying(true)
        restart()
        assertTrue(PlaybackRecovery.takeResume())
        assertFalse("a second screen opening must not start the song again", PlaybackRecovery.takeResume())
    }

    @Test
    fun aDeliberatePauseDoesNotComeBackToLife() {
        PlaybackRecovery.notePlaying(true)
        PlaybackRecovery.notePlaying(false)
        restart()
        assertFalse(PlaybackRecovery.takeResume())
    }

    /**
     * The case that would quietly break the whole thing: the killed process's replacement
     * restores its queue paused and reports that before the app has opened, which is not
     * somebody stopping the music.
     */
    @Test
    fun aRestoredQueueReportingPausedKeepsTheFlag() {
        PlaybackRecovery.notePlaying(true)
        restart()
        PlaybackRecovery.notePlaying(false)
        assertTrue(PlaybackRecovery.takeResume())
    }

    @Test
    fun aPauseAfterPlayingInTheSameProcessClearsIt() {
        PlaybackRecovery.notePlaying(true)
        PlaybackRecovery.notePlaying(false)
        restart()
        assertFalse(PlaybackRecovery.takeResume())
    }

    @Test
    fun aKillFromLastWeekDoesNotStartTheMusic() {
        PlaybackRecovery.notePlaying(true)
        now += 13 * 60 * 60 * 1000L
        restart()
        assertFalse(PlaybackRecovery.takeResume())
    }

    @Test
    fun aKillEarlierTheSameDayStillDoes() {
        PlaybackRecovery.notePlaying(true)
        now += 11 * 60 * 60 * 1000L
        restart()
        assertTrue(PlaybackRecovery.takeResume())
    }

    /** Music left on all evening is not an old queue: the moment is kept fresh while it plays. */
    @Test
    fun anEveningOfMusicIsNotMistakenForAnOldOne() {
        PlaybackRecovery.notePlaying(true)
        now += 11 * 60 * 60 * 1000L
        PlaybackRecovery.notePlaying(true)
        now += 2 * 60 * 60 * 1000L
        restart()
        assertTrue(PlaybackRecovery.takeResume())
    }

    /**
     * The switch governs the starting and nothing else, and it does not leave a resume behind
     * for later: somebody who turns it off, opens the app, and turns it back on has decided twice
     * that the app should not start by itself, and neither decision may be undone by the other.
     */
    @Test
    fun theSwitchDecidesTheStartAndSpendsTheResumeEitherWay() {
        PlaybackRecovery.notePlaying(true)
        restart()
        assertFalse("off must not start the song", ResumeOnOpen.shouldStart(switchOn = false))
        assertFalse(
            "the resume queued while the switch was off must not fire when it is turned back on",
            ResumeOnOpen.shouldStart(switchOn = true),
        )

        PlaybackRecovery.notePlaying(true)
        restart()
        assertTrue("on starts the song the app came back to", ResumeOnOpen.shouldStart(switchOn = true))
    }

    @Test
    fun theLineAboutThePhoneClosingTheAppIsOwedOnceEver() {
        assertTrue(PlaybackRecovery.takeNotice())
        assertFalse(PlaybackRecovery.takeNotice())
        restart()
        assertFalse("not again after a restart", PlaybackRecovery.takeNotice())
    }
}
