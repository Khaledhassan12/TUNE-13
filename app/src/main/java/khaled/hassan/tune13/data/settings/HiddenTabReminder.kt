package khaled.hassan.tune13.data.settings

/**
 * When the app says something about a tab the listener took off the bar.
 *
 * Switching a tab off is the quietest thing Settings does: the switch moves,
 * the bar loses one icon, and nothing in the app ever mentions that page
 * again. Weeks later the Radio or the Library somebody parked on purpose is
 * the tab they cannot find, because nothing reminded them it still exists.
 *
 * This is the reminder, and these are its rules: say it once the tab has been
 * gone long enough that the line is not simply the switch's echo, say it again
 * no sooner than a month later, and then stop. The app says one tab at a time,
 * in the strip above the bar, and the listener can shut it up for good with the
 * close button.
 *
 * Plain Kotlin on purpose, like [BottomTabs]: no Compose and no resources, so
 * the timing is tested rather than discovered by living with it.
 */
object HiddenTabReminder {
    /**
     * How long a tab is left alone before the app mentions it. A week: long
     * enough that the reminder is not read as "you made a mistake back there",
     * short enough that the page has not been forgotten yet.
     */
    const val QUIET_AFTER_MS = 7L * 24 * 60 * 60 * 1000

    /** The shortest gap between two mentions of the same tab. */
    const val AGAIN_AFTER_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * How many mentions one tab gets before the app stops for good. Two: the
     * first is the reminder, the second is for somebody who was not looking.
     * A third would be nagging about a decision they have already made.
     */
    const val MAX_MENTIONS = 2
}

/**
 * What the app remembers about one tab that is off the bar.
 *
 * @property since when it was switched off. A tab that was already off before
 *   this version arrived is dated the first time the app looks, so it is not
 *   mentioned the moment the update lands.
 * @property mentionedAt when the app last mentioned it, or 0 for never.
 * @property mentions how many times it has mentioned it.
 */
data class HiddenTabRecord(
    val since: Long,
    val mentionedAt: Long = 0L,
    val mentions: Int = 0,
)

/**
 * Whether [tab] is due a mention at [now].
 *
 * A tab with no [record] is never mentioned: no record means the app never saw
 * it switched off, which is the two tabs a fresh install leaves off the bar and
 * anything that predates the reminder. Those were not the listener's decision,
 * so the app has nothing to remind them of.
 */
fun hiddenTabReminderDue(
    tab: String,
    hidden: Set<String>,
    record: HiddenTabRecord?,
    now: Long,
): Boolean {
    if (tab !in hidden) return false
    if (record == null) return false
    if (record.mentions >= HiddenTabReminder.MAX_MENTIONS) return false
    if (now - record.since < HiddenTabReminder.QUIET_AFTER_MS) return false
    if (record.mentions > 0 && now - record.mentionedAt < HiddenTabReminder.AGAIN_AFTER_MS) return false
    return true
}

/**
 * The tab to mention at [now], or null when none is due.
 *
 * One at a time, and the one waiting longest: a tab that has never been
 * mentioned outranks one that has, and between two that have, the one the app
 * spoke about least recently goes first. Bar order settles a tie, so the same
 * state always picks the same tab.
 */
fun nextHiddenTabReminder(
    hidden: Set<String>,
    records: Map<String, HiddenTabRecord>,
    now: Long,
): String? = BottomTabs.ORDER
    .filter { hiddenTabReminderDue(it, hidden, records[it], now) }
    .minByOrNull { records.getValue(it).mentionedAt }

/** [record] as it is stored: three numbers in a row. */
fun encodeHiddenTabRecord(record: HiddenTabRecord): String =
    "${record.since}:${record.mentionedAt}:${record.mentions}"

/** A stored record, or null when the value is not one — a setting from another version is dropped. */
fun parseHiddenTabRecord(stored: String?): HiddenTabRecord? {
    val parts = stored?.split(':') ?: return null
    if (parts.size != 3) return null
    val since = parts[0].toLongOrNull() ?: return null
    val mentionedAt = parts[1].toLongOrNull() ?: return null
    val mentions = parts[2].toIntOrNull() ?: return null
    if (mentions < 0) return null
    return HiddenTabRecord(since = since, mentionedAt = mentionedAt, mentions = mentions)
}
