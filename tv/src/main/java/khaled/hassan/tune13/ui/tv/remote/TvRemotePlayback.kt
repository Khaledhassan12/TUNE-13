package khaled.hassan.tune13.ui.tv.remote

import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.ui.tv.auth.TvAuthServer
import khaled.hassan.tune13.ui.tv.auth.TvRemoteStatus

/** The D-pad keys the phone's remote page sends. */
enum class TvRemoteKey { Up, Down, Left, Right, Select, Back }

/**
 * What the phone's remote can do to the TV, as one interface rather than a handful of lambdas,
 * so the mapping from an HTTP action to a call can be tested without a socket or a player.
 */
interface TvRemotePlayback {
    fun status(): TvRemoteStatus
    fun playPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun play(song: Song)
    fun key(key: TvRemoteKey)
}

/**
 * Wires [TvAuthServer]'s callbacks to the TV's own playback - the media controller the TV screen
 * and the phone's media controls already drive - so the remote is not a second path with its own
 * state. [detach] clears every callback, so a screen that goes away leaves no lambda pointing at a
 * released controller.
 */
class TvRemoteBridge(private val playback: TvRemotePlayback) {

    fun attach() {
        TvAuthServer.statusProvider = { playback.status() }
        TvAuthServer.onPlayPauseAction = { playback.playPause() }
        TvAuthServer.onNextAction = { playback.next() }
        TvAuthServer.onPreviousAction = { playback.previous() }
        TvAuthServer.onSeekAction = { positionMs -> playback.seekTo(positionMs) }
        TvAuthServer.onPlaySongAction = { song -> playback.play(song) }
        TvAuthServer.onKeyAction = { action -> action.toRemoteKey()?.let(playback::key) }
    }

    fun detach() {
        TvAuthServer.statusProvider = null
        TvAuthServer.onPlayPauseAction = null
        TvAuthServer.onNextAction = null
        TvAuthServer.onPreviousAction = null
        TvAuthServer.onSeekAction = null
        TvAuthServer.onPlaySongAction = null
        TvAuthServer.onKeyAction = null
    }
}

/**
 * The remote page's action names, mapped to the keys they mean. Anything else is not a key and
 * does nothing, rather than being passed on as a guess.
 */
internal fun String.toRemoteKey(): TvRemoteKey? = when (this) {
    "key_up" -> TvRemoteKey.Up
    "key_down" -> TvRemoteKey.Down
    "key_left" -> TvRemoteKey.Left
    "key_right" -> TvRemoteKey.Right
    "key_select" -> TvRemoteKey.Select
    "key_back" -> TvRemoteKey.Back
    else -> null
}
