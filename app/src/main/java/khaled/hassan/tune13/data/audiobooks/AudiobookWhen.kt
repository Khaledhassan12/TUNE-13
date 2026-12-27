/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.audiobooks

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * When a history row was last listened to: how many days ago, and the day itself for
 * the rows older than a week.
 *
 * The day is carried rather than a finished string, so the page can say "Yesterday" and
 * "3 days ago" in the app's own language and fall back to a date only once a count of
 * days stops being easier to place than the day is.
 */
data class AudiobookWhen(val days: Long, val date: LocalDate)

/** How long ago [updatedAt] was, in whole days in [zone], and the day it fell on. */
fun audiobookWhen(
    updatedAt: Long,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): AudiobookWhen {
    val day = Instant.ofEpochMilli(updatedAt).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    // A bookmark stamped later than the clock - a phone whose time moved back, or a
    // backup restored from a device that was ahead - is today rather than a negative
    // number of days.
    return AudiobookWhen(ChronoUnit.DAYS.between(day, today).coerceAtLeast(0L), day)
}
