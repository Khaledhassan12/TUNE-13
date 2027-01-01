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

    private fun sibling(albumId: String, title: String) = TransitionTrackInfo(
        id = title,
        durationMs = 200_000,
        title = title,
        artist = "The Album Artist",
        album = "One Album",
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
        val plan = plan(sibling("album-1", "One"), sibling("album-1", "Two"), albumSequential = true)

        assertEquals(TransitionStyle.GAPLESS, plan.transitionStyle)
        // A near-instant handoff, not a mix: the same 0.12s the planner's album
        // rule has always used.
        assertEquals(0.12, plan.fadeSeconds, 1e-9)
    }

    @Test
    fun theSameTwoTracksBlendWhenTheSwitchIsOff() {
        val plan = plan(sibling("album-1", "One"), sibling("album-1", "Two"), albumSequential = false)

        assertNotEquals(TransitionStyle.GAPLESS, plan.transitionStyle)
    }

    @Test
    fun twoDifferentAlbumsAreNeverGapless() {
        val plan = plan(sibling("album-1", "One"), sibling("album-2", "Two"), albumSequential = true)

        assertNotEquals(TransitionStyle.GAPLESS, plan.transitionStyle)
    }
}
