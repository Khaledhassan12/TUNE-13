package khaled.hassan.tune13.data.spotify

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleMusicImporterTest {

    @Test
    fun extractsPlaylistLinks() {
        assertEquals(
            "https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb",
            AppleMusicImporter.extractPlaylistUrl(
                "https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb?l=en",
            ),
        )
        assertEquals(
            "https://music.apple.com/in/playlist/road-trip/pl.u-AkAmPlyUxXxx12",
            AppleMusicImporter.extractPlaylistUrl(
                "Listen to Road Trip on Apple Music. https://music.apple.com/in/playlist/road-trip/pl.u-AkAmPlyUxXxx12",
            ),
        )
        assertNull(AppleMusicImporter.extractPlaylistUrl("https://music.apple.com/us/album/housewife/6822497770"))
        assertNull(AppleMusicImporter.extractPlaylistUrl("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(AppleMusicImporter.extractPlaylistUrl(""))
    }

    @Test
    fun readsServerDataTrackList() {
        val html = """
            <html><head><script type="application/json" id="serialized-server-data">
            {"data":[{"intent":{},"data":{"sections":[
              {"itemKind":"containerDetailHeaderLockup","items":[{"title":"Road Trip","trackCount":3,
                "artwork":{"dictionary":{"url":"https://is1-ssl.mzstatic.com/image/thumb/x/{w}x{h}bb.{f}"}}}]},
              {"itemKind":"trackLockup","items":[
                {"title":"Housewife","artistName":"Tate McRae","duration":208810,
                 "tertiaryLinks":[{"title":"So Close To What"}]},
                {"title":"Northern Lights","subtitleLinks":[{"title":"Paper Kites"}]}
              ]}
            ]}}]}
            </script></head></html>
        """.trimIndent()
        val playlist = assertNotNull(AppleMusicImporter.parsePage(html))
        assertEquals("Road Trip", playlist.title)
        assertEquals(3, playlist.declaredCount)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/x/600x600bb.jpg", playlist.artworkUrl)
        assertEquals(
            listOf(
                // The row's runtime and album travel with the song, so the matcher can tell
                // the album cut from the live take; a row without them keeps the defaults.
                SpotifyImportTrack(
                    title = "Housewife",
                    artist = "Tate McRae",
                    durationMs = 208810,
                    album = "So Close To What",
                ),
                SpotifyImportTrack("Northern Lights", "Paper Kites"),
            ),
            playlist.tracks,
        )
    }

    @Test
    fun fallsBackToSchemaOrgPlaylist() {
        val html = """<script type="application/ld+json">{"@type":"MusicPlaylist","name":"Chill","numTracks":1,
            "track":[{"@type":"MusicRecording","name":"Slow Tide","byArtist":[{"@type":"MusicGroup","name":"Marlowe"}]}]}</script>"""
        val playlist = assertNotNull(AppleMusicImporter.parsePage(html))
        assertEquals("Chill", playlist.title)
        assertEquals(listOf(SpotifyImportTrack("Slow Tide", "Marlowe")), playlist.tracks)
    }

    @Test
    fun aPageWithoutSongsIsNotAPlaylist() {
        assertNull(AppleMusicImporter.parsePage("<html><body>Sign in</body></html>"))
        assertNull(AppleMusicImporter.parsePage("""<script id="serialized-server-data">{"data":[]}</script>"""))
    }

    /**
     * Apple prints 300 songs at most and no link to the rest, so the page is the playlist
     * only when it came back short of that.
     */
    @Test
    fun aFullPageIsNotTheWholePlaylist() {
        assertTrue(AppleMusicImporter.pageHoldsWholePlaylist(297))
        assertTrue(AppleMusicImporter.pageHoldsWholePlaylist(0))
        assertFalse(AppleMusicImporter.pageHoldsWholePlaylist(300))
    }

    /**
     * The check the fix stands on: a playlist whose page holds 300 songs reads the other 376
     * from the catalog API, 676 in all, where the app used to stop at 300 and call it complete.
     */
    @Test
    fun readsPastThePagesThreeHundredSongs() = runBlocking {
        val page = (1..300).map { SpotifyImportTrack("Song $it", "Artist") }
        val second = (301..600).map { SpotifyImportTrack("Song $it", "Artist") }
        val last = (601..676).map { SpotifyImportTrack("Song $it", "Artist") }
        val rest = PagedTracks(
            pageAll(start = page.size) { offset ->
                when (offset) {
                    300 -> ImportPage(second, total = null, next = "/next?offset=600", rows = second.size) to second.size
                    else -> ImportPage(last, total = null, next = null, rows = last.size) to last.size
                }
            },
        )
        assertNull(rest.stoppedBy)
        assertEquals(376, rest.tracks.size)
        assertEquals(676, page.size + rest.tracks.size)
    }

    @Test
    fun readsACatalogTracksPage() {
        val page = assertNotNull(
            ImportPages.appleTracks(
                """
                {"next":"/v1/catalog/us/playlists/pl.abc/tracks?offset=2",
                 "data":[
                   {"attributes":{"name":"Housewife","artistName":"Tate McRae"}},
                   {"attributes":{"name":"Northern Lights","artistName":"Paper Kites"}},
                   {"attributes":{"artistName":"No Title"}}
                 ]}
                """.trimIndent(),
            ),
        )
        assertEquals(
            listOf(
                SpotifyImportTrack("Housewife", "Tate McRae"),
                SpotifyImportTrack("Northern Lights", "Paper Kites"),
            ),
            page.tracks,
        )
        assertEquals("/v1/catalog/us/playlists/pl.abc/tracks?offset=2", page.next)
        assertNull(page.total)
        // Three rows came back even though only two carried a title, so the offset moves by three.
        assertEquals(3, page.rows)
    }

    /** The bundle holds several Apple tokens; the web player's is the one the catalog API takes. */
    @Test
    fun prefersTheWebPlayerToken() {
        val webPlay = jwt("""{"iss":"AMPWebPlay"}""")
        val other = jwt("""{"iss":"5IKPP2IECQ"}""")
        val script = """var a="$other",b="$webPlay";"""
        assertEquals(webPlay, ImportPages.appleDeveloperToken(script))
        assertEquals(other, ImportPages.appleDeveloperToken("""var a="$other";"""))
        assertNull(ImportPages.appleDeveloperToken("no tokens here"))
    }

    /**
     * Paging stops where a page fails and keeps the songs read before it, instead of losing the
     * whole playlist; and a service that keeps answering without moving the offset stops too.
     */
    @Test
    fun pagingKeepsWhatItReadAndStopsOnFailure() = runBlocking {
        val first = PagedTracks(
            pageAll(start = 0) { offset ->
                if (offset == 0) {
                    ImportPage(listOf(SpotifyImportTrack("One", "A")), total = 4, next = "/next") to 1
                } else {
                    throw ImportHttpException(404)
                }
            },
        )
        assertEquals(listOf("One"), first.tracks.map { it.title })
        assertTrue(first.stoppedBy is ImportHttpException)

        var calls = 0
        val stalled = PagedTracks(
            pageAll(start = 0) {
                calls++
                ImportPage(emptyList(), total = null, next = null) to 0
            },
        )
        assertEquals(1, calls)
        assertTrue(stalled.tracks.isEmpty())
        assertNull(stalled.stoppedBy)
    }

    private fun jwt(payload: String): String {
        val enc = java.util.Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"ES256","kid":"WebPlayKid"}""".toByteArray())
        val body = enc.encodeToString(payload.toByteArray())
        return "$header.$body.${enc.encodeToString("signature".toByteArray())}"
    }
}
