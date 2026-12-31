package khaled.hassan.tune13.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The order Home's first scroll depends on: caches sized, wipe finished,
 * prefetch, feed composes.
 *
 * Only the middle step is here - the gate the wipe and the prefetch agree on -
 * because it is the only part of that order that is not a device's timing. The
 * failure it exists to stop is silent: a prefetch that warms covers the wipe
 * then deletes still draws a Home that looks right, and only the first scroll
 * feels it.
 */
class ImageCacheWipeTest {

    @Test
    fun `with no wipe running the prefetch does not wait`() = runBlocking {
        // Nothing to wait for on every launch but the first after an update.
        withTimeout(1_000) { ImageCacheWipe.awaitFinished() }
    }

    @Test
    fun `the prefetch waits until the wipe has finished`() = runBlocking {
        ImageCacheWipe.begin()
        val warmed = CompletableDeferred<String>()
        val prefetch = launch(Dispatchers.Default) {
            ImageCacheWipe.awaitFinished()
            warmed.complete("warmed")
        }

        // The wipe is still walking the cache, so nothing has been warmed.
        assertTrue(!warmed.isCompleted)

        ImageCacheWipe.finish()

        withTimeout(1_000) { warmed.await() }
        assertEquals("warmed", warmed.await())
        prefetch.join()
    }

    @Test
    fun `a wipe that failed still lets the prefetch through`() = runBlocking {
        ImageCacheWipe.begin()
        val warmed = CompletableDeferred<String>()
        val prefetch = launch(Dispatchers.Default) {
            ImageCacheWipe.awaitFinished()
            warmed.complete("warmed")
        }

        // finish() is called from a finally, so a wipe that threw reaches here
        // the same way one that worked does.
        ImageCacheWipe.finish()

        withTimeout(1_000) { warmed.await() }
        prefetch.join()
    }

    @Test
    fun `a gate opened and finished before the prefetch starts does not hold it`() = runBlocking {
        ImageCacheWipe.begin()
        ImageCacheWipe.finish()

        withTimeout(1_000) { ImageCacheWipe.awaitFinished() }
    }
}
