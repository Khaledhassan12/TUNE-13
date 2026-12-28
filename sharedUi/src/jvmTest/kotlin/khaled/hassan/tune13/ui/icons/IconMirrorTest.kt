package khaled.hassan.tune13.ui.icons

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row and card chevron has to point into the page in Arabic, not out of
 * it. Nothing in [Tune13Icons] mirrored before this, so the flag is the fix
 * and this is what holds it in place.
 */
class IconMirrorTest {

    @Test
    fun `the disclosure chevron mirrors in right-to-left layouts`() {
        assertTrue(Tune13Icons.ChevronRight.autoMirror)
    }
}
