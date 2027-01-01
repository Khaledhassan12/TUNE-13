package khaled.hassan.tune13.playback

import khaled.hassan.tune13.data.model.Song

/**
 * Whether the queue playing right now is an album being played through, which is
 * the only case AutoMix hands two tracks of one album back gapless.
 *
 * The planner's own rule says a playlist, a manual queue or a shuffle that lands
 * two album siblings back to back is a mix, and that the caller decides which of
 * those it is. This is that decision, kept here rather than in the middle of the
 * service so it can be read and tested on its own.
 */
internal fun isAlbumQueue(songs: List<Song>, shuffle: Boolean): Boolean {
    // A shuffled album is a mix by definition: the order is the point.
    if (shuffle || songs.size < 2) return false
    val albums = songs.map { it.albumId?.takeIf { id -> id.isNotBlank() } }
    // A row that names no album cannot prove the queue is one album, and guessing
    // from the title would join two different albums that share a name.
    if (albums.any { it == null }) return false
    return albums.distinct().size == 1
}

/**
 * What the planner is told about the pair in front of it: an album played through
 * runs gapless, unless the listener asked AutoMix to blend its tracks as well.
 */
internal fun albumSequential(queueIsAlbum: Boolean, mixAlbumTracks: Boolean): Boolean =
    queueIsAlbum && !mixAlbumTracks
