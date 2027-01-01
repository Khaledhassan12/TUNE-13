package khaled.hassan.tune13.ui.tv.remote

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.session.MediaController
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.playback.PlayerState
import khaled.hassan.tune13.playback.toMediaItem
import khaled.hassan.tune13.ui.tv.auth.TvRemoteStatus

/**
 * [TvRemotePlayback] over the TV's media session: the same [MediaController] the TV screen
 * presses and the phone's own media controls drive, so there is one playback state and not two.
 *
 * The remote's requests arrive on the server's own thread, and a [MediaController] is used from
 * the main thread only, so every call is posted there. The status snapshot is read as it is,
 * because [PlayerState] is a plain value the player already publishes.
 */
class MediaSessionPlayback(
    private val controller: () -> MediaController?,
    private val state: () -> PlayerState,
    /** Hands a D-pad key to the TV's own input path, so focus and navigation stay the TV's. */
    private val sendKey: (Int) -> Unit,
) : TvRemotePlayback {

    private val main = Handler(Looper.getMainLooper())

    override fun status(): TvRemoteStatus {
        val current = state()
        val song = current.song
        return TvRemoteStatus(
            isPlaying = current.isPlaying,
            title = song?.title ?: "No Song Playing",
            artist = song?.artist ?: "TUNE 13 TV",
            artworkUrl = song?.thumbnailUrl,
            currentPositionMs = current.position.positionMs,
            durationMs = current.durationMs,
        )
    }

    override fun playPause() {
        main.post {
            val player = controller() ?: return@post
            if (player.isPlaying) player.pause() else player.play()
        }
    }

    override fun next() {
        main.post { controller()?.seekToNextMediaItem() }
    }

    override fun previous() {
        main.post { controller()?.seekToPreviousMediaItem() }
    }

    override fun seekTo(positionMs: Long) {
        main.post { controller()?.seekTo(positionMs.coerceAtLeast(0L)) }
    }

    override fun play(song: Song) {
        main.post {
            val player = controller() ?: return@post
            player.setMediaItem(song.toMediaItem())
            player.prepare()
            player.play()
        }
    }

    override fun key(key: TvRemoteKey) {
        main.post { sendKey(key.keyCode) }
    }

    private val TvRemoteKey.keyCode: Int
        get() = when (this) {
            TvRemoteKey.Up -> KeyEvent.KEYCODE_DPAD_UP
            TvRemoteKey.Down -> KeyEvent.KEYCODE_DPAD_DOWN
            TvRemoteKey.Left -> KeyEvent.KEYCODE_DPAD_LEFT
            TvRemoteKey.Right -> KeyEvent.KEYCODE_DPAD_RIGHT
            TvRemoteKey.Select -> KeyEvent.KEYCODE_DPAD_CENTER
            TvRemoteKey.Back -> KeyEvent.KEYCODE_BACK
        }
}
