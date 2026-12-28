package khaled.hassan.tune13

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What must not be started on the startup thread.
 *
 * 1.18.12 moved eleven store initialisations off the main thread to shorten the
 * wait before the first frame, and took `DriveBackup.init` with them. That one
 * registers a `ProcessLifecycleOwner` observer, and a lifecycle refuses
 * `addObserver` off the main thread: it threw before the first frame, so the app
 * showed a black screen and closed. No unit test could see it, because the throw
 * needs a real Android lifecycle, so this one reads the file instead and holds
 * the two calls that need the main thread outside the thread block.
 */
class StartupThreadAffinityTest {

    private val applicationSource: File by lazy {
        val projectRoot = File(".").canonicalFile
        val path = "app/src/main/java/khaled/hassan/tune13/Tune13Application.kt"
        val inApp = File(projectRoot, path)
        if (inApp.exists()) inApp else File(projectRoot, path.removePrefix("app/"))
    }

    /** The body of the `thread(name = "startup-stores") { ... }` block. */
    private fun startupThreadBody(source: String): String {
        val start = source.indexOf("thread(name = \"startup-stores\")")
        assertTrue("the startup-stores thread block is gone; update this test", start >= 0)
        val open = source.indexOf('{', start)
        var depth = 0
        for (i in open until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(open, i + 1)
                }
            }
        }
        error("unbalanced braces after the startup-stores thread block")
    }

    @Test
    fun `the drive backup is not started on the startup thread`() {
        val body = startupThreadBody(applicationSource.readText())

        assertTrue(
            "DriveBackup.init registers a ProcessLifecycleOwner observer and throws off the main " +
                "thread; it must be called on the main thread, not inside the startup-stores block",
            !body.contains("DriveBackup.init"),
        )
    }

    @Test
    fun `the playlist sync is not started on the startup thread`() {
        val body = startupThreadBody(applicationSource.readText())

        assertTrue(
            "PlaylistSync.init registers a ProcessLifecycleOwner observer; it must stay on the " +
                "main thread, not inside the startup-stores block",
            !body.contains("PlaylistSync.init"),
        )
    }

    @Test
    fun `the drive backup is still started at all`() {
        // The guard above would also pass if the call had simply been deleted,
        // and then scheduled backups would never load.
        assertTrue(
            "DriveBackup.init is not called anywhere in Tune13Application",
            applicationSource.readText().contains("DriveBackup.init"),
        )
    }
}
