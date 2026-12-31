package khaled.hassan.tune13

import khaled.hassan.tune13.data.settings.MaximumPerformanceRules
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The two links the compiler cannot check: that every preference the profile writes is the
 * preference the app actually reads, and that the profile is installed on the path the app
 * starts on.
 *
 * A source check, in the manner of [StartupWiringTest]: proving either by running the app needs
 * a device, and both fail silently if they are ever renamed — the switch would write a key
 * nothing reads and report success.
 */
class MaximumPerformanceWiringTest {

    private val settings = File("src/main/java/khaled/hassan/tune13/data/settings/AppSettings.kt").readText()

    @Test
    fun everyPreferenceTheProfileWritesIsOneTheAppStores() {
        MaximumPerformanceRules.Key.entries.forEach { key ->
            assertTrue(
                "${key.name} writes \"${key.pref}\", which AppSettings does not store",
                settings.contains("\"${key.pref}\""),
            )
        }
    }

    @Test
    fun theProfileIsInstalledWhereTheSettingsAreRead() {
        val init = settings.lines().dropWhile { !it.contains("fun init(context: Context, authStore: AuthStore)") }
        assertTrue("AppSettings.init is gone", init.isNotEmpty())
        assertTrue(
            "MaximumPerformance.install is not called from AppSettings.init",
            init.any { it.contains("MaximumPerformance.install(context, prefs)") },
        )
    }
}
