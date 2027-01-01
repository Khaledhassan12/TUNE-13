package khaled.hassan.tune13

import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.playback.albumSequential
import khaled.hassan.tune13.playback.isAlbumQueue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which queue AutoMix may join gapless, and what it tells the planner.
 *
 * The planner's rule is that an album played through runs gapless and a playlist,
 * a manual queue or a shuffle that lands two album siblings back to back is a mix.
 * These are the two decisions that rule was always waiting for: whether this queue
 * is an album at all, and what the pair in front of the planner is called.
 */
class AlbumQueueTest {

    private fun song(albumId: String?, title: String = "A song") = Song(
        videoId = "video-$title",
        title = title,
        artist = "The Album Artist",
        thumbnailUrl = null,
        albumId = albumId,
    )

    @Test
    fun anAlbumsOwnSongsAreAnAlbumQueue() {
        val album = listOf(song("album-1", "One"), song("album-1", "Two"), song("album-1", "Three"))

        assertTrue(isAlbumQueue(album, shuffle = false))
    }

    @Test
    fun aShuffledAlbumIsNot() {
        // The order is the point: a shuffled album is a mix, whatever its songs are.
        val album = listOf(song("album-1", "One"), song("album-1", "Two"))

        assertFalse(isAlbumQueue(album, shuffle = true))
    }

    @Test
    fun aPlaylistIsNot() {
        val playlist = listOf(song("album-1", "One"), song("album-2", "Two"))

        assertFalse(isAlbumQueue(playlist, shuffle = false))
    }

    @Test
    fun aRowWithNoAlbumCannotProveAnything() {
        // Two different albums can share a title; without ids there is nothing to
        // tell them apart, so it is treated as a mix rather than guessed at.
        val rows = listOf(song("album-1", "One"), song(null, "Two"))

        assertFalse(isAlbumQueue(rows, shuffle = false))
    }

    @Test
    fun oneSongIsNotAnAlbumPlayingThrough() {
        assertFalse(isAlbumQueue(listOf(song("album-1")), shuffle = false))
    }

    @Test
    fun anAlbumRunsGaplessUntilTheListenerAsksOtherwise() {
        assertTrue(albumSequential(queueIsAlbum = true, mixAlbumTracks = false))
        assertFalse(albumSequential(queueIsAlbum = true, mixAlbumTracks = true))
    }

    @Test
    fun aMixIsNeverGapless() {
        assertFalse(albumSequential(queueIsAlbum = false, mixAlbumTracks = false))
        assertFalse(albumSequential(queueIsAlbum = false, mixAlbumTracks = true))
    }
}
