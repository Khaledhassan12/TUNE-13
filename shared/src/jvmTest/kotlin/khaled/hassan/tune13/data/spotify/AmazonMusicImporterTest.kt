package khaled.hassan.tune13.data.spotify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AmazonMusicImporterTest {

    @Test
    fun recognisesAmazonMusicLinks() {
        val playlist = AmazonMusicImporter.parseLink("https://music.amazon.com/playlists/ABC123defGHI")
        assertEquals(AmazonMusicImporter.LinkKind.PLAYLIST, playlist?.kind)
        assertEquals("ABC123defGHI", playlist?.id)

        assertEquals(
            AmazonMusicImporter.LinkKind.USER_PLAYLIST,
            AmazonMusicImporter.parseLink("https://music.amazon.co.uk/user-playlists/abc123DEF456")?.kind,
        )
        assertEquals(
            AmazonMusicImporter.LinkKind.ALBUM,
            AmazonMusicImporter.parseLink("https://music.amazon.de/albums/B00XYZ1234")?.kind,
        )
        // The older amazon.com/music/player form of the same page.
        assertEquals(
            AmazonMusicImporter.LinkKind.PLAYLIST,
            AmazonMusicImporter.parseLink("https://www.amazon.com/music/player/playlists/ABC123defGHI")?.kind,
        )

        assertNull(AmazonMusicImporter.parseLink("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(AmazonMusicImporter.parseLink("not a link"))
        assertTrue(AmazonMusicImporter.isAmazonMusicLink("https://music.amazon.com/playlists/ABC123defGHI"))
        assertFalse(AmazonMusicImporter.isAmazonMusicLink("https://music.apple.com/us/playlist/x/pl.abc"))
    }

    /** Rows copied off the playlist page: title, artist, album, duration, one block per song. */
    @Test
    fun readsATrackListCopiedOffThePage() {
        val copied = """
            1
            Housewife
            Tate McRae
            So Close To What
            3:21
            Northern Lights
            Paper Kites
            On the Corner Where You Live
            4:05
            3
            Slow Tide [Explicit]
            Marlowe
            Tide
            2:58
        """.trimIndent()
        assertEquals(
            listOf(
                SpotifyImportTrack("Housewife", "Tate McRae"),
                SpotifyImportTrack("Northern Lights", "Paper Kites"),
                SpotifyImportTrack("Slow Tide", "Marlowe"),
            ),
            AmazonMusicImporter.parseTracklist(copied),
        )
    }

    @Test
    fun readsSimpleLines() {
        val text = """
            Housewife - Tate McRae
            Northern Lights by Paper Kites
            Slow Tide	Marlowe
            Just A Title
        """.trimIndent()
        assertEquals(
            listOf(
                SpotifyImportTrack("Housewife", "Tate McRae"),
                SpotifyImportTrack("Northern Lights", "Paper Kites"),
                SpotifyImportTrack("Slow Tide", "Marlowe"),
                SpotifyImportTrack("Just A Title", ""),
            ),
            AmazonMusicImporter.parseTracklist(text),
        )
    }

    @Test
    fun readsACsvExport() {
        val csv = """
            Track Name,Artist Name,Album
            "Housewife","Tate McRae","So Close To What"
            "Northern Lights","Paper Kites","On the Corner"
        """.trimIndent()
        assertEquals(
            listOf(
                SpotifyImportTrack("Housewife", "Tate McRae"),
                SpotifyImportTrack("Northern Lights", "Paper Kites"),
            ),
            AmazonMusicImporter.parseTracklist(csv),
        )
    }

    /** A link on its own is not a track list, and repeats inside one are dropped. */
    @Test
    fun ignoresLinksAndRepeats() {
        assertTrue(AmazonMusicImporter.parseTracklist("https://music.amazon.com/playlists/ABC123defGHI").isEmpty())
        assertEquals(
            listOf(SpotifyImportTrack("Housewife", "Tate McRae")),
            AmazonMusicImporter.parseTracklist("Housewife - Tate McRae\nHousewife - Tate McRae"),
        )
        assertTrue(AmazonMusicImporter.parseTracklist("   \n\n  ").isEmpty())
    }

    @Test
    fun cleansTitlesAmazonTags() {
        assertEquals("Slow Tide", AmazonMusicImporter.cleanTitle("Slow Tide [Explicit]"))
        assertEquals("Slow Tide", AmazonMusicImporter.cleanTitle("Slow Tide [clean]"))
        assertEquals("Slow Tide", AmazonMusicImporter.cleanTitle("12. Slow Tide"))
        assertEquals("Slow Tide", AmazonMusicImporter.cleanTitle("  Slow Tide  "))
    }
}
