package khaled.hassan.tune13

import coil3.SingletonImageLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two numbers Coil's caches are built from, and the one thing that makes
 * them apply at all.
 *
 * Home's first scroll is drawn from covers, and #113 sized the caches holding
 * them by the device rather than by Coil's own 2% of free space - a fifth of
 * the heap on a big phone, and never more disk than half of what is actually
 * free. Those numbers are what this holds to: they were written for a phone
 * nobody here has in hand, so the steps are checked as steps.
 *
 * The last test is the guard. The prefetch in Home and the cards themselves
 * both ask [SingletonImageLoader] for the loader, and the app is what builds
 * it. An app that stopped being a [SingletonImageLoader.Factory] would still
 * draw covers, from Coil's default cache, and nothing would look wrong - the
 * sizing below would simply stop reaching anything.
 */
class ImageCacheSizingTest {

    private val mb = 1024L * 1024

    @Test
    fun `a phone the system gave 128MB keeps Coil's own fifth`() {
        assertEquals(0.20, imageCacheHeapShareFor(128), 0.0001)
    }

    @Test
    fun `the heap share steps up with the device's memory class`() {
        assertEquals(0.20, imageCacheHeapShareFor(255), 0.0001)
        assertEquals(0.25, imageCacheHeapShareFor(256), 0.0001)
        assertEquals(0.25, imageCacheHeapShareFor(511), 0.0001)
        assertEquals(0.30, imageCacheHeapShareFor(512), 0.0001)
        assertEquals(0.30, imageCacheHeapShareFor(1024), 0.0001)
    }

    @Test
    fun `a phone with room to spare is capped at half a gigabyte of covers`() {
        assertEquals(512 * mb, imageCacheDiskBytesFor(8 * 1024 * mb))
    }

    @Test
    fun `a phone with a gigabyte free gets a fifth of it`() {
        assertEquals(1024 * mb / 5, imageCacheDiskBytesFor(1024 * mb))
    }

    @Test
    fun `a fifth below the floor becomes the floor`() {
        // 200MB free: a fifth is 40MB, the floor is 64MB, and half of free is 100MB.
        assertEquals(64 * mb, imageCacheDiskBytesFor(200 * mb))
    }

    @Test
    fun `a nearly full phone never gives more than half of what is left`() {
        assertEquals(100 * mb / 2, imageCacheDiskBytesFor(100 * mb))
    }

    @Test
    fun `the app is what builds Coil's loader, so the sizing reaches every cover`() {
        assertTrue(
            "Tune13Application must stay a SingletonImageLoader.Factory: without it every cover " +
                "falls back to Coil's default cache and the sizing above stops applying",
            SingletonImageLoader.Factory::class.java.isAssignableFrom(Tune13Application::class.java),
        )
    }
}
