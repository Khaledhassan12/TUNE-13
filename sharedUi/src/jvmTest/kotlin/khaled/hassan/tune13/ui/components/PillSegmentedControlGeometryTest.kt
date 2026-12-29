package khaled.hassan.tune13.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The segmented control places every segment and the pill at an absolute
 * position, so its geometry is the one thing that can silently put a label on
 * the wrong segment - which is exactly what happened in Arabic: the row was
 * mirrored once by [segmentStartX] and then again by the Box the labels sit in,
 * and every label except the last landed past the track and was clipped away.
 *
 * These are the positions, not a description of them.
 */
class PillSegmentedControlGeometryTest {

    private val inset = 4f
    private val viewport = 600f
    private val segments = 3
    private val width = (viewport - inset * 2f) / segments

    private fun starts() = List(segments) { index -> inset + width * index }

    @Test
    fun `a right-to-left row is the mirror of a left-to-right one`() {
        val ltr = starts().map { segmentStartX(it, width, viewport, rtl = false) }
        val rtl = starts().map { segmentStartX(it, width, viewport, rtl = true) }
        assertEquals(listOf(4f, 201.333f, 398.666f), ltr.map { (it * 1000).toInt() / 1000f })
        rtl.forEachIndexed { index, x ->
            assertEquals(ltr[segments - 1 - index], x, 0.001f)
            assertTrue("segment $index starts inside the track: $x", x >= 0f && x + width <= viewport + 0.001f)
        }
    }

    @Test
    fun `every segment is inside the track in both directions`() {
        for (rtl in listOf(false, true)) {
            starts().forEach { start ->
                val x = segmentStartX(start, width, viewport, rtl)
                assertTrue("x=$x rtl=$rtl", x >= -0.001f)
                assertTrue("x=$x rtl=$rtl", x + width <= viewport + 0.001f)
            }
        }
    }

    @Test
    fun `a scrolled row mirrors against its own content width, not the viewport`() {
        val contentWidth = 900f
        val first = segmentStartX(inset, 240f, contentWidth, rtl = true)
        assertEquals(900f - inset - 240f, first, 0.001f)
        val last = segmentStartX(inset + 240f * 2, 240f, contentWidth, rtl = true)
        assertEquals(900f - inset - 240f * 3, last, 0.001f)
    }
}
