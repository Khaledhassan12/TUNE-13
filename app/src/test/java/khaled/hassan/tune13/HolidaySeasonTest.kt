package khaled.hassan.tune13

import khaled.hassan.tune13.ui.components.isHolidaySeason
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The window Home wears the Santa cap and snows for.
 *
 * The decoration is the one thing in the app that turns itself on, so the two
 * edges of its season are the whole of what can go wrong quietly: a day early
 * and it is a costume in November, a day late and it is one in the middle of
 * January. Pinned either side of each edge, and once in the middle of a month
 * that has nothing to do with it.
 */
class HolidaySeasonTest {

    @Test
    fun `the cap is worn from the first of December`() {
        assertFalse(isHolidaySeason(LocalDate.of(2026, 11, 30)))
        assertTrue(isHolidaySeason(LocalDate.of(2026, 12, 1)))
        assertTrue(isHolidaySeason(LocalDate.of(2026, 12, 25)))
        assertTrue(isHolidaySeason(LocalDate.of(2026, 12, 31)))
    }

    @Test
    fun `and comes off after the sixth of January`() {
        assertTrue(isHolidaySeason(LocalDate.of(2027, 1, 1)))
        assertTrue(isHolidaySeason(LocalDate.of(2027, 1, 6)))
        assertFalse(isHolidaySeason(LocalDate.of(2027, 1, 7)))
    }

    @Test
    fun `the rest of the year is a plain mark`() {
        assertFalse(isHolidaySeason(LocalDate.of(2027, 2, 1)))
        assertFalse(isHolidaySeason(LocalDate.of(2027, 7, 15)))
        assertFalse(isHolidaySeason(LocalDate.of(2027, 11, 1)))
    }
}
