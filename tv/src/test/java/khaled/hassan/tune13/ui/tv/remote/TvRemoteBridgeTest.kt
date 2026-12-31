package khaled.hassan.tune13.ui.tv.remote

import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.ui.tv.auth.TvAuthServer
import khaled.hassan.tune13.ui.tv.auth.TvRemoteStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The phone's remote, from the server's side: every action the page can send has to reach the
 * TV's own playback, and nothing may be left pointing at a controller after the screen goes.
 *
 * Plain JVM: the bridge is the whole mapping, so a fake playback is enough to prove it, and the
 * gate runs this without a device or an emulator.
 */
class TvRemoteBridgeTest {

    /** What the bridge asked the TV to do, in order. */
    private class FakePlayback : TvRemotePlayback {
        val calls = mutableListOf<String>()
        var seekedTo = -1L
        var played: Song? = null

        override fun status() = TvRemoteStatus(true, "Song", "Artist", null, 1_000, 2_000)
        override fun playPause() { calls += "playPause" }
        override fun next() { calls += "next" }
        override fun previous() { calls += "previous" }
        override fun seekTo(positionMs: Long) { calls += "seek"; seekedTo = positionMs }
        override fun play(song: Song) { calls += "play"; played = song }
        override fun key(key: TvRemoteKey) { calls += "key:${key.name}" }
    }

    private lateinit var playback: FakePlayback
    private lateinit var bridge: TvRemoteBridge

    @Before
    fun setUp() {
        playback = FakePlayback()
        bridge = TvRemoteBridge(playback)
        bridge.attach()
    }

    @After
    fun tearDown() {
        bridge.detach()
    }

    @Test
    fun thePagesActionsReachThePlayback() {
        TvAuthServer.onPlayPauseAction?.invoke()
        TvAuthServer.onNextAction?.invoke()
        TvAuthServer.onPreviousAction?.invoke()
        TvAuthServer.onSeekAction?.invoke(42_000L)
        TvAuthServer.onPlaySongAction?.invoke(
            Song(videoId = "v1", title = "Title", artist = "Artist", thumbnailUrl = null),
        )
        assertEquals(listOf("playPause", "next", "previous", "seek", "play"), playback.calls)
        assertEquals(42_000L, playback.seekedTo)
        assertEquals("v1", playback.played?.videoId)
    }

    @Test
    fun everyDpadKeyReachesThePlaybackAsItsOwnKey() {
        listOf("key_up", "key_down", "key_left", "key_right", "key_select", "key_back").forEach {
            TvAuthServer.onKeyAction?.invoke(it)
        }
        assertEquals(
            listOf("key:Up", "key:Down", "key:Left", "key:Right", "key:Select", "key:Back"),
            playback.calls,
        )
    }

    @Test
    fun anActionThatIsNotAKeyDoesNothing() {
        TvAuthServer.onKeyAction?.invoke("key_teleport")
        assertTrue("an unknown action must not reach the TV: ${playback.calls}", playback.calls.isEmpty())
    }

    @Test
    fun theStatusThePageShowsIsThePlaybacksOwn() {
        val status = TvAuthServer.statusProvider?.invoke()
        assertEquals("Song", status?.title)
        assertEquals("Artist", status?.artist)
        assertEquals(2_000L, status?.durationMs)
    }

    @Test
    fun detachLeavesNoCallbackBehind() {
        bridge.detach()
        assertNull(TvAuthServer.statusProvider)
        assertNull(TvAuthServer.onPlayPauseAction)
        assertNull(TvAuthServer.onNextAction)
        assertNull(TvAuthServer.onPreviousAction)
        assertNull(TvAuthServer.onSeekAction)
        assertNull(TvAuthServer.onPlaySongAction)
        assertNull(TvAuthServer.onKeyAction)
    }
}
