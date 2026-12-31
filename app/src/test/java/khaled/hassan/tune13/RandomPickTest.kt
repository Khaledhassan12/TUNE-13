package khaled.hassan.tune13

import khaled.hassan.tune13.data.luck.LuckCandidate
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckLibrary
import khaled.hassan.tune13.playback.RandomPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What "start with the last song" off starts instead.
 *
 * The draw is the luck card's own picker, so most of its behaviour is that class's tests. What is
 * checked here is the two things this use takes away from it: only songs, and only history.
 */
class RandomPickTest {

    private fun song(id: String, plays: Int = 3) = LuckCandidate(
        kind = LuckKind.SONG,
        id = id,
        title = "Song $id",
        plays = plays,
        listenedMs = plays * 200_000L,
        lastPlayedMs = 900_000L,
    )

    private fun library(vararg candidates: LuckCandidate, feed: List<LuckCandidate> = emptyList()) =
        LuckLibrary(candidates = candidates.toList(), feed = feed, nowMs = 1_000_000L)

    @Test
    fun aSongOutOfTheHistoryIsWhatStarts() {
        val pick = RandomPick.choose(library(song("a"), song("b")), seed = 7)
        assertEquals(LuckKind.SONG, pick?.kind)
    }

    /**
     * An album with more history than any song must not win the draw and leave nothing to play:
     * the filter runs before the pick, not after it.
     */
    @Test
    fun anAlbumInTheHistoryIsNeverThePick() {
        val album = LuckCandidate(
            kind = LuckKind.ALBUM,
            id = "album",
            title = "Album",
            plays = 90,
            listenedMs = 90_000_000L,
            lastPlayedMs = 990_000L,
        )
        val pick = RandomPick.choose(library(album, song("only-song")), seed = 3)
        assertEquals("only-song", pick?.id)
    }

    @Test
    fun nothingButAlbumsInTheHistoryStartsNothing() {
        val album = LuckCandidate(
            kind = LuckKind.ALBUM,
            id = "album",
            title = "Album",
            plays = 90,
            listenedMs = 90_000_000L,
            lastPlayedMs = 990_000L,
        )
        assertNull(RandomPick.choose(library(album), seed = 3))
    }

    /** A fresh install: the card would offer Home's feed, this starts nothing. */
    @Test
    fun anEmptyHistoryStartsNothingEvenWithAFeed() {
        assertNull(RandomPick.choose(library(feed = listOf(song("home"))), seed = 3))
    }

    @Test
    fun theSameSeedDrawsTheSameSong() {
        val pool = library(song("a"), song("b"), song("c"), song("d"))
        assertEquals(RandomPick.choose(pool, seed = 11)?.id, RandomPick.choose(pool, seed = 11)?.id)
    }
}
