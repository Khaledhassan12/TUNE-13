package khaled.hassan.tune13.data.memory

import android.content.ComponentCallbacks2

/**
 * When the app gives its covers back, decided without a phone.
 *
 * The system tells every process how short of memory it is, and the app used to
 * ignore that completely: no `onTrimMemory`, no `onLowMemory`, nothing. So when
 * Android said it was running low, the app was still holding its whole cover
 * cache - a quarter of the heap, 64MB of bitmaps on a 256MB phone - and was
 * killed for the room it was sitting on. Seventeen of those in one evening on
 * the only phone in the crash store, next to a real OutOfMemoryError at a heap
 * with nothing free in it.
 *
 * Releasing the cache costs a cover re-decode and the 200ms crossfade the feed
 * already has; keeping it costs the process. On a music player that is playing
 * in the background, that trade is not close: the listener does not want the
 * covers back, they want the song to keep playing.
 *
 * What is deliberately NOT released:
 *
 *  - The disk cache. It is the part worth having tomorrow, it costs the heap
 *    nothing, and clearing it would turn a memory warning into a data bill.
 *  - Anything at [ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN] or
 *    [ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE]: going to the background
 *    or being a little short is not pressure, and a listener who switches apps
 *    for a moment should come back to the feed they left.
 */
internal object MemoryPressureRules {

    /**
     * Whether this level means the covers should go.
     *
     * The three running levels are the system telling a process that is still on
     * screen that it is in the way; [ComponentCallbacks2.TRIM_MEMORY_BACKGROUND]
     * is the first one that says this process is a candidate; COMPLETE is the
     * last, and releasing there costs nothing worth keeping.
     */
    fun releasesCovers(level: Int): Boolean = when (level) {
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
        ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
        ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
        -> true

        else -> false
    }
}
