package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.BottomTabs
import khaled.hassan.tune13.data.settings.HiddenTabRecord
import khaled.hassan.tune13.data.settings.HiddenTabReminder
import khaled.hassan.tune13.data.settings.encodeHiddenTabRecord
import khaled.hassan.tune13.data.settings.hiddenTabReminderDue
import khaled.hassan.tune13.data.settings.nextHiddenTabReminder
import khaled.hassan.tune13.data.settings.parseHiddenTabRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reminder's timing, as the app applies it to a tab somebody took off the
 * bar.
 *
 * The whole point of the feature is that it is quiet, and "quiet" is a schedule
 * rather than a look: a week before the first line, a month before the second,
 * two in total. Those numbers are not something anybody can check by tapping
 * through the app for a month, so they are checked here.
 */
class HiddenTabReminderTest {

    private val now = 1_700_000_000_000L
    private val hidden = setOf(BottomTabs.RADIO)

    @Test
    fun aTabJustSwitchedOffIsNotMentioned() {
        val record = HiddenTabRecord(since = now)
        assertFalse(hiddenTabReminderDue(BottomTabs.RADIO, hidden, record, now))
        assertFalse(hiddenTabReminderDue(BottomTabs.RADIO, hidden, record, now + 6 * DAY))
    }

    @Test
    fun theFirstLineComesOnceTheTabHasBeenGoneAWeek() {
        val record = HiddenTabRecord(since = now)
        assertTrue(hiddenTabReminderDue(BottomTabs.RADIO, hidden, record, now + 7 * DAY))
    }

    @Test
    fun aTabOnTheBarIsNeverMentioned() {
        val record = HiddenTabRecord(since = now - 400 * DAY)
        assertFalse(hiddenTabReminderDue(BottomTabs.RADIO, emptySet(), record, now))
    }

    @Test
    fun aTabNobodySwitchedOffByHandIsNeverMentioned() {
        // The two a fresh install leaves off, and anything hidden before the
        // reminder existed: no record, so nothing to remind anybody of.
        assertFalse(hiddenTabReminderDue(BottomTabs.RADIO, hidden, null, now + 400 * DAY))
    }

    @Test
    fun theSecondLineWaitsAMonth() {
        val mentionedOnce = HiddenTabRecord(since = now, mentionedAt = now + 7 * DAY, mentions = 1)
        assertFalse(hiddenTabReminderDue(BottomTabs.RADIO, hidden, mentionedOnce, now + 20 * DAY))
        assertTrue(hiddenTabReminderDue(BottomTabs.RADIO, hidden, mentionedOnce, now + 37 * DAY))
    }

    @Test
    fun twoLinesIsAllATabGets() {
        val mentionedTwice = HiddenTabRecord(since = now, mentionedAt = now + 37 * DAY, mentions = 2)
        assertEquals(2, HiddenTabReminder.MAX_MENTIONS)
        assertFalse(hiddenTabReminderDue(BottomTabs.RADIO, hidden, mentionedTwice, now + 400 * DAY))
    }

    @Test
    fun oneTabAtATimeAndTheOneWaitingLongest() {
        val hiddenThree = setOf(BottomTabs.RADIO, BottomTabs.LIBRARY, BottomTabs.BOOKS)
        val records = mapOf(
            BottomTabs.RADIO to HiddenTabRecord(
                since = now - 40 * DAY,
                mentionedAt = now - 20 * DAY,
                mentions = 1,
            ),
            BottomTabs.LIBRARY to HiddenTabRecord(since = now - 10 * DAY),
            BottomTabs.BOOKS to HiddenTabRecord(since = now - 9 * DAY),
        )
        // Radio was mentioned a fortnight ago and is not due again yet; of the
        // two never mentioned, Library is the one that has waited longer.
        assertEquals(BottomTabs.LIBRARY, nextHiddenTabReminder(hiddenThree, records, now))
    }

    @Test
    fun nothingIsChosenWhenNothingIsDue() {
        val record = HiddenTabRecord(since = now)
        assertNull(
            nextHiddenTabReminder(setOf(BottomTabs.RADIO), mapOf(BottomTabs.RADIO to record), now),
        )
    }

    @Test
    fun aTieGoesByBarOrder() {
        val records = mapOf(
            BottomTabs.LIBRARY to HiddenTabRecord(since = now - 10 * DAY),
            BottomTabs.BOOKS to HiddenTabRecord(since = now - 10 * DAY),
        )
        assertEquals(
            BottomTabs.LIBRARY,
            nextHiddenTabReminder(setOf(BottomTabs.LIBRARY, BottomTabs.BOOKS), records, now),
        )
    }

    @Test
    fun aStoredRecordComesBackAsItWentIn() {
        val record = HiddenTabRecord(since = 1234L, mentionedAt = 5678L, mentions = 1)
        assertEquals(record, parseHiddenTabRecord(encodeHiddenTabRecord(record)))
    }

    @Test
    fun aStoredValueThatIsNotARecordIsDropped() {
        assertNull(parseHiddenTabRecord(null))
        assertNull(parseHiddenTabRecord("nonsense"))
        assertNull(parseHiddenTabRecord("1:2"))
        assertNull(parseHiddenTabRecord("1:2:-3"))
    }

    @Test
    fun aMonthOfMillisecondsStillFits() {
        // 30 days overflows an Int, which is why the constants are Longs.
        assertEquals(2_592_000_000L, HiddenTabReminder.AGAIN_AFTER_MS)
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
