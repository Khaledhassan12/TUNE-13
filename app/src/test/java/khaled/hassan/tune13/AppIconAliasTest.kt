package khaled.hassan.tune13

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every launcher alias AppIcon names has to be a component the manifest declares,
 * under the package the class was actually compiled into.
 *
 * This is the regression test for the dev build that could not start. AppIcon
 * built the class half of its component names two ways: `component()` used the
 * namespace, and `state()` and both legacy loops used the applicationId. On the
 * dev flavour those differ (khaled.hassan.tune13.dev), so the code asked the
 * package manager for khaled.hassan.tune13.dev.LauncherMonochrome, a class that
 * does not exist. state() answered DEFAULT for every alias, migrateLegacy
 * concluded nothing was enabled, and apply() then threw in Application.onCreate.
 *
 * What this can assert without a device: the class name AppIcon builds for every
 * alias is namespace-qualified, and the manifest declares an activity-alias for
 * every one of them. What it cannot do is run the package manager, so it does
 * not prove the runtime resolves them; the emulator pass does that.
 */
class AppIconAliasTest {

    @Test
    fun `every alias AppIcon knows is declared in the manifest`() {
        val declared = declaredAliases()
        val known = AppIcon.entries.map { it.alias } + AppIcon.legacyAliases
        val missing = known.filterNot { it in declared }
        assertTrue("aliases not declared as <activity-alias>: $missing", missing.isEmpty())
    }

    @Test
    fun `no declared alias is unknown to AppIcon`() {
        val known = (AppIcon.entries.map { it.alias } + AppIcon.legacyAliases).toSet()
        val unknown = declaredAliases().filterNot { it in known }
        assertTrue("declared but never named by AppIcon: $unknown", unknown.isEmpty())
    }

    @Test
    fun `an alias class is named after the namespace, whatever the applicationId is`() {
        val aliases = AppIcon.entries.map { it.alias } + AppIcon.legacyAliases
        for (alias in aliases) {
            val className = AppIcon.className(alias)
            assertEquals(
                "$alias must be compiled into the namespace package",
                "khaled.hassan.tune13.$alias",
                className,
            )
            // The bug in one line: a suffixed applicationId must never reach the
            // class half of a component name.
            assertTrue(
                "$alias resolved to an applicationId-qualified class: $className",
                !className.startsWith("khaled.hassan.tune13.dev.") &&
                    !className.startsWith("khaled.hassan.tune13.benchmark."),
            )
        }
    }

    /** The alias names the source manifest declares, as bare names without the leading dot. */
    private fun declaredAliases(): List<String> {
        val text = manifestFile().readText()
        return Regex("<activity-alias[^>]*?android:name=\"([^\"]+)\"")
            .findAll(text)
            .map { it.groupValues[1].removePrefix(".") }
            .filter { it.isNotEmpty() }
            .toList()
    }

    /**
     * The module's own manifest, found from wherever the test happens to run: the
     * module directory under Gradle, the repository root under some runners.
     */
    private fun manifestFile(): File {
        val direct = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
            .map(::File)
            .firstOrNull { it.isFile }
        if (direct != null) return direct
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/AndroidManifest.xml")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        throw IllegalStateException("AndroidManifest.xml not found from ${System.getProperty("user.dir")}")
    }
}
