package khaled.hassan.tune13.download

/**
 * The rules a batch download is decided by before anything is queued.
 *
 * Here rather than inline in the click handler so they can be tested without a
 * device, and so the two questions the handler asks — "may this spend data?"
 * and "did the cache already answer it?" — are answered by one place instead of
 * two copies that can drift.
 */

/**
 * Whether the Wi-Fi rule refuses the whole batch.
 *
 * A copy out of the song cache spends no data, so a batch the cache can serve
 * whole is not refused even when the connection is not allowed to be used;
 * [Downloads.enqueue] still refuses the individual tracks in it that would need
 * the network.
 */
internal fun downloadBlockedByWifiRule(songCount: Int, allowedNow: Boolean, servableCount: Int): Boolean =
    songCount > 0 && !allowedNow && servableCount == 0

/**
 * Whether any track in the batch has to be fetched, so the sources will be
 * asked and the "addons left out" notice is worth working out.
 */
internal fun batchNeedsSources(songCount: Int, servableCount: Int): Boolean =
    songCount > servableCount
