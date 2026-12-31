package khaled.hassan.tune13.data

import kotlinx.coroutines.CompletableDeferred

/**
 * The gate between wiping the image cache and warming the covers into it.
 *
 * Coil's disk cache is emptied on the first launch of a new version, so a
 * format change between builds cannot serve stale bytes. That wipe is a walk of
 * thousands of files and it runs off the main thread; the feed's first shelves
 * are warmed as soon as the feed lands, also off it. Left alone, the two run at
 * the same time on that launch and the wipe deletes the covers the prefetch has
 * just written - so the first scroll pays for the fetch twice, once to fill a
 * cache that was then emptied and once to fill it again.
 *
 * So the order is: caches sized, wipe finished, prefetch, feed composes. The
 * app begins the gate before it starts a wipe and finishes it when the wipe
 * ends, successfully or not; the prefetch waits here before asking for
 * anything. With no wipe running there is nothing to wait for, which is every
 * launch but the first one after an update.
 */
object ImageCacheWipe {

    /**
     * The wipe under way, or null when none is.
     *
     * Volatile because the two sides are different threads and neither has a
     * lock the other takes: the app opens the gate on the main thread during
     * start-up, the prefetch reads it on an IO thread once the feed has landed,
     * and by then start-up has long returned.
     */
    @Volatile
    private var running: CompletableDeferred<Unit>? = null

    /** A wipe is about to start. Call on the main thread, before it is launched. */
    fun begin() {
        running = CompletableDeferred()
    }

    /**
     * The wipe is over - done, failed, or never really started. A wipe that
     * failed leaves the old bytes in place, which is a cache doing less than it
     * could, not a first scroll that never gets its covers.
     */
    fun finish() {
        running?.complete(Unit)
        running = null
    }

    /** Waits for a wipe in progress, and returns at once when there is none. */
    suspend fun awaitFinished() {
        running?.await()
    }
}
