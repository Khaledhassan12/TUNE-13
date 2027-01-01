package khaled.hassan.tune13.playback.smart

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * The same-album rule behind Settings' "Mix album tracks" switch.
 *
 * [planTransition]'s `albumSequential` is that switch, inverted: set, two tracks
 * in a row from one album are handed back gapless, which is what an album played
 * through wants; cleared, they blend like any other pair. Two tracks from
 * different albums are never gapless either way, so a playlist stays a mix.
 */
class AlbumSequentialTest {

    /**
     * One track of an album. The album's own name and artist are part of the
     * identity the planner reads, not just its id: two tracks that share a name
     * and an artist but not an id are still the same album, which is exactly why
     * the different-album case below changes all three.
     */
    private fun track(albumId: String, album: String, title: String) = TransitionTrackInfo(
        id = title,
        durationMs = 200_000,
        title = title,
        artist = "The Album Artist",
        album = album,
        albumId = albumId,
    )

    private fun plan(
        current: TransitionTrackInfo,
        next: TransitionTrackInfo,
        albumSequential: Boolean,
    ): TransitionPlan = planTransition(
        currentTrack = current,
        nextTrack = next,
        currentTime = 10.0,
        duration = 200.0,
        mode = CrossfadeMode.SMART,
        albumSequential = albumSequential,
    )

    @Test
    fun anAlbumPlayedThroughIsGapless() {
        val plan = plan(track("album-1", "One Album", "One"), track("album-1", "One Album", "Two"), albumSequential = true)

        assertEquals(TransitionStyle.GAPLESS, plan.transitionStyle)
        // A near-instant handoff, not a mix: the same 0.12s the planner's album
        // rule has always used.
        assertEquals(0.12, plan.fadeSeconds, 1e-9)
    }

    @Test
    fun theSameTwoTracksBlendWhenTheSwitchIsOff() {
        val plan = plan(track("album-1", "One Album", "One"), track("album-1", "One Album", "Two"), albumSequential = false)

        assertNotEquals(TransitionStyle.GAPLESS, plan.transitionStyle)
    }

    @Test
    fun twoDifferentAlbumsAreNeverGapless() {
        val plan = plan(track("album-1", "One Album", "One"), track("album-2", "Another Album", "Two"), albumSequential = true)

        assertNotEquals(TransitionStyle.GAPLESS, plan.transitionStyle)
    }
}
