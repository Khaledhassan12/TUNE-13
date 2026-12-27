package khaled.hassan.tune13.data.spotify

import kotlin.test.Test
import kotlin.test.assertEquals

/** A song an imported playlist lists twice comes in once. */
class ImportTracksTest {

    @Test
    fun aRepeatedSongIsKeptOnce() {
        assertEquals(
            listOf(
                SpotifyImportTrack("Housewife", "Tate McRae"),
                SpotifyImportTrack("Northern Lights", "Paper Kites"),
            ),
            distinctTracks(
                listOf(
                    SpotifyImportTrack("Housewife", "Tate McRae"),
                    SpotifyImportTrack("Northern Lights", "Paper Kites"),
                    SpotifyImportTrack("Housewife", "Tate McRae"),
                ),
            ),
        )
    }

    /** The same song spelled with other case or spacing is still the same song. */
    @Test
    fun theSameSongSpelledDifferentlyIsStillTheSameSong() {
        assertEquals(
            listOf(SpotifyImportTrack("Housewife", "Tate McRae")),
            distinctTracks(
                listOf(
                    SpotifyImportTrack("Housewife", "Tate McRae"),
                    SpotifyImportTrack(" housewife ", "TATE MCRAE"),
                ),
            ),
        )
    }

    /** Two artists with a song of the same name are two different songs. */
    @Test
    fun differentArtistsKeepTheirOwnCopy() {
        val tracks = listOf(
            SpotifyImportTrack("Housewife", "Tate McRae"),
            SpotifyImportTrack("Housewife", "Marlowe"),
        )
        assertEquals(tracks, distinctTracks(tracks))
    }
}
