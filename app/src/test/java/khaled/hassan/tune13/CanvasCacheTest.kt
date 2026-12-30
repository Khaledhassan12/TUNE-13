package khaled.hassan.tune13

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import khaled.hassan.tune13.data.canvas.CanvasCache
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * A canvas cache that never opened must not take the player with it.
 *
 * The cache was a `lateinit` field read straight by [CanvasCache.dataSourceFactory], so a launch
 * whose start-up step failed threw `UninitializedPropertyAccessException` from inside the
 * player's own construction, on every track that has a clip. What the listener should get instead
 * is the clip, uncached, which is what the app did before this cache existed.
 *
 * The field is left unopened for the whole of this test, which is exactly the state a failed
 * start-up leaves it in: [CanvasCache.init] is the only thing that opens it, and it needs a
 * device's cache directory.
 */
@OptIn(UnstableApi::class)
class CanvasCacheTest {

    private val upstream = object : DataSource.Factory {
        override fun createDataSource(): DataSource = throw UnsupportedOperationException("not asked for")
    }

    @Test
    fun `a cache that never opened streams the clip instead of throwing`() {
        assertSame(upstream, CanvasCache.dataSourceFactory(upstream))
    }
}
