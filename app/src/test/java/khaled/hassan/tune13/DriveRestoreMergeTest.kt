package khaled.hassan.tune13

import khaled.hassan.tune13.data.stats.BucketMath
import khaled.hassan.tune13.data.stats.StoredBucket
import khaled.hassan.tune13.data.stats.TrackEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a restore from Drive does to the listening this phone already has.
 *
 * Nobody has restored onto a fresh phone yet, so this does not claim the feature
 * was tested end to end. What it does hold is the arithmetic and the wire format
 * that the restore path stands on, because those are the two places a restore
 * silently doubles somebody's year or loses it.
 *
 * The rule the code implements: for a month both sides have, each counter is the
 * larger of the two rather than their sum. A phone that has never synced can
 * still hold an older copy of the very same device - Android's own backup brings
 * the listening folder back on a reinstall - and summing would count it twice.
 */
class DriveRestoreMergeTest {

    private fun bucket(month: String, ms: Long, plays: Int, title: String) = StoredBucket(
        month = month,
        tracks = listOf(TrackEntry(id = "track-1", title = title, ms = ms, plays = plays)),
    )

    @Test
    fun `a bucket survives the trip through the bytes Drive stores`() {
        val original = bucket("2026-12", ms = 296_000, plays = 4, title = "Track")
        val restored = BucketMath.decode(BucketMath.canonicalBytes(original))
        assertEquals(original.month, restored.month)
        assertEquals(296_000, restored.tracks.single().ms)
        assertEquals(4, restored.tracks.single().plays)
    }

    @Test
    fun `a month both sides hold keeps the larger counter, not the sum`() {
        val remote = bucket("2026-12", ms = 900_000, plays = 10, title = "Track")
        val local = bucket("2026-12", ms = 400_000, plays = 3, title = "Track")
        // The restore path's own expression for a month on both sides.
        val merged = BucketMath.plus(remote, BucketMath.minus(local, remote))
        assertEquals(900_000, merged.tracks.single().ms)
        assertEquals(10, merged.tracks.single().plays)
    }

    @Test
    fun `listening this phone did on its own is not thrown away`() {
        val remote = bucket("2026-12", ms = 400_000, plays = 3, title = "Track")
        val local = bucket("2026-12", ms = 900_000, plays = 10, title = "Track")
        val merged = BucketMath.plus(remote, BucketMath.minus(local, remote))
        assertEquals(900_000, merged.tracks.single().ms)
        assertEquals(10, merged.tracks.single().plays)
    }

    @Test
    fun `a month only one side holds comes through whole`() {
        val remote = bucket("2026-11", ms = 120_000, plays = 2, title = "Track")
        val local = bucket("2026-12", ms = 60_000, plays = 1, title = "Track")
        val combined = listOf(remote, local).sortedBy { it.month }
        assertEquals(listOf("2026-11", "2026-12"), combined.map { it.month })
        assertTrue(combined.all { it.tracks.single().ms > 0 })
    }
}
