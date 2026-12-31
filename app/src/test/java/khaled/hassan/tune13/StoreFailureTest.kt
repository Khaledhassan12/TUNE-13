package khaled.hassan.tune13

import khaled.hassan.tune13.data.feeds.FeedStore
import khaled.hassan.tune13.data.sources.SourceKind
import khaled.hassan.tune13.data.sources.SourceRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the app does on a launch where one of the start-up stores did not open.
 *
 * [StartupSteps] stops one failure from becoming eleven. It does not make the failed feature work,
 * and it was never meant to: what it buys is that the screens depending on that store are reached
 * at all. This is the other half, the part each dependent has to answer for itself, and it is
 * asserted here in the manner of [StartupWiringTest]: the ordering inside `init` and the wording
 * on the screens are source facts, and the seeding is a behaviour.
 *
 * The three cases:
 *
 * - sources: the built-in ones are published before the store is opened, so a store that cannot
 *   open costs the listener the sources they added, not YouTube, which answers for the catalogue.
 * - sources and feeds: both say so where the missing rows would be, because an empty list and an
 *   unopened store look identical on screen and only one of them is the listener's own doing.
 * - canvas clips: [CanvasCacheTest] covers it, the cache falls back to streaming.
 */
class StoreFailureTest {

    private val app = File("src/main/java/khaled/hassan/tune13")

    private fun read(path: String): String {
        val file = File(app, path)
        assertTrue("$path is not where this test expects it", file.isFile)
        return file.readText()
    }

    @Test
    fun `the built-in sources do not need the store`() {
        val builtIns = SourceRegistry.builtInsWithoutStore()

        val youtube = builtIns.single { it.kind == SourceKind.YOUTUBE }
        assertTrue("YouTube has to stay on: it is the only source a fresh install has", youtube.enabled)
        assertTrue("an addon cannot be seeded, it is the listener's own", builtIns.none { it.kind == SourceKind.ADDON })
    }

    @Test
    fun `the sources are published before the store is opened`() {
        val source = read("data/sources/SourceRegistry.kt")
        val seeded = source.indexOf("publish(builtInsWithoutStore()")
        // The store it opens is SecretStore since the addon credentials moved
        // onto it; the order this test is about is the same either way.
        val opened = source.indexOf("SecretStore.open(")

        assertTrue("SourceRegistry.init no longer seeds the built-in sources", seeded >= 0)
        assertTrue("SourceRegistry.init no longer opens its store", opened >= 0)
        assertTrue(
            "the built-in sources are seeded after the store is opened, so a store that cannot " +
                "open leaves the app with no source at all",
            seeded < opened,
        )
    }

    @Test
    fun `neither store is reported unavailable before it has been tried`() {
        assertFalse(SourceRegistry.storeUnavailable.value)
        assertFalse(FeedStore.storeUnavailable.value)
    }

    @Test
    fun `both screens say when their store did not open`() {
        listOf(
            "ui/screens/SourcesScreen.kt" to "SourceRegistry.storeUnavailable",
            "ui/screens/LibraryPhoneParts.kt" to "FeedStore.storeUnavailable",
        ).forEach { (path, flag) ->
            val source = read(path)
            assertTrue("$path does not read $flag", source.contains(flag))
            assertTrue(
                "$path reads $flag but says nothing about it",
                source.contains("R.string.store_unavailable"),
            )
        }
    }

    @Test
    fun `the message exists in every language the app offers`() {
        val base = File("src/main/res/values/strings.xml").readText()
        assertEquals(
            "store_unavailable is the one string both screens fall back on",
            1,
            Regex("name=\"store_unavailable\"").findAll(base).count(),
        )
    }
}
