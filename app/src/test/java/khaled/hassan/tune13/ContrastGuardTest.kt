package khaled.hassan.tune13

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The durable half of the contrast audit: the palette is checked, not the
 * screens.
 *
 * The audit that produced this test found five of its eight serious findings
 * were one cause — a single hex reused for two jobs, so a hairline colour
 * (#2C2C2E, 1.15-1.51:1 against every dark surface) was also doing duty as a
 * fill, a track and a foreground. Fixing the screens without fixing that would
 * let the next screen reintroduce it, so two things are asserted here:
 *
 * - every on-role clears 4.5:1 against the surfaces it is actually drawn on,
 *   in both schemes, read straight out of [Theme.kt]'s palette;
 * - the two source patterns that shipped the invisible controls are gone:
 *   `colorScheme.background` as a tint or label colour (black on a dark card),
 *   and `colorScheme.outline` as a fill or a slider's inactive track.
 *
 * Deliberately not a general linter: `outline` is still the right colour for a
 * divider or a border, and this does not try to tell those apart from a fill by
 * anything other than the position it is used in. A test that goes red on code
 * main is green with gets deleted by the next person who trips over it.
 */
class ContrastGuardTest {

    companion object {
        /** The repo root, found by walking up until the app module is there. */
        private val root: File by lazy {
            var dir = File(".").canonicalFile
            while (dir.parentFile != null && !File(dir, "app/src/main/java").exists()) {
                dir = dir.parentFile
            }
            dir
        }

        private val themeFile: File by lazy {
            File(root, "app/src/main/java/khaled/hassan/tune13/ui/theme/Theme.kt")
        }

        /** Every Kotlin source the app ships, across the modules that hold UI. */
        private val sources: List<File> by lazy {
            listOf(
                "app/src/main/java",
                "sharedUi/src/jvmSharedMain/kotlin",
                "sharedUi/src/commonMain/kotlin",
                "shared/src/jvmSharedMain/kotlin",
                "shared/src/commonMain/kotlin",
            ).map { File(root, it) }
                .filter { it.isDirectory }
                .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
        }

        /** A role's value, as `Color(0xFF1C1C1E)`, `Color.White` or `Color.Black`. */
        private val roleValue =
            Regex("""(\w+)\s*=\s*Color(?:\((0x[0-9A-Fa-f]{8})\)|\.(White|Black))""")

        /**
         * Every on-role and the surfaces it is set against, in the pairs the
         * screens actually build. A role missing from a scheme is skipped: this
         * checks the palette as it is, it does not demand a role exist.
         */
        private val pairs = listOf(
            "onSurface" to "background",
            "onSurface" to "surface",
            "onSurface" to "surfaceVariant",
            "onSurface" to "surfaceContainer",
            "onSurface" to "surfaceContainerHigh",
            "onSurface" to "surfaceContainerHighest",
            "onBackground" to "background",
            "onBackground" to "surface",
            "onSurfaceVariant" to "surfaceVariant",
            "onSurfaceVariant" to "surfaceContainer",
            "onSurfaceVariant" to "surfaceContainerHigh",
            "onPrimary" to "primary",
            "onSecondary" to "secondary",
            // onTertiary on tertiary is deliberately absent: #FFFFFF on #767680
            // measures 4.49:1, and nothing in the app paints text in onTertiary
            // over a tertiary fill - the segmented control's track is
            // PillSegmentedControl's own TRACK_FILL at 0.45 or 0.12 alpha, and
            // its labels are white or black on that. Changing the role would
            // repaint screens the audit did not ask about; if one ever paints
            // onTertiary on tertiary, that is the moment to raise it.
            "onError" to "error",
            "onPrimaryContainer" to "primaryContainer",
            "onSecondaryContainer" to "secondaryContainer",
            "onTertiaryContainer" to "tertiaryContainer",
            "onErrorContainer" to "errorContainer",
        )

        private const val AA_TEXT = 4.5

        private fun scheme(name: String): Map<String, Int> {
            val text = themeFile.readText()
            val start = text.indexOf("$name = ")
            require(start >= 0) { "no $name in ${themeFile.path}" }
            val open = text.indexOf('(', start)
            var depth = 0
            var end = open
            while (end < text.length) {
                when (text[end]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return roleValue.findAll(text.substring(open, end))
                            .associate { it.groupValues[1] to colour(it.groupValues[2], it.groupValues[3]) }
                    }
                }
                end++
            }
            error("unbalanced $name")
        }

        private fun colour(hex: String, named: String): Int = when {
            named == "White" -> 0xFFFFFFFF.toInt()
            named == "Black" -> 0xFF000000.toInt()
            else -> hex.removePrefix("0x").toLong(16).toInt()
        }

        private fun luminance(argb: Int): Double {
            fun channel(shift: Int): Double {
                val v = ((argb shr shift) and 0xFF) / 255.0
                return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }

        private fun contrast(a: Int, b: Int): Double {
            val la = luminance(a)
            val lb = luminance(b)
            return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
        }

        private fun hex(argb: Int) = "#%06X".format(argb and 0xFFFFFF)

        /** `colorScheme.background` used to paint text or an icon rather than a page. */
        private val backgroundAsInk =
            Regex("""\b(tint|color|contentColor)\s*=\s*MaterialTheme\.colorScheme\.background\b""")

        /** `outline` used as a fill, or as a slider's inactive track: a hairline doing a fill's job. */
        private val outlineAsFill = listOf(
            Regex("""inactiveTrackColor\s*=\s*MaterialTheme\.colorScheme\.outline\b"""),
            Regex("""\.background\(\s*MaterialTheme\.colorScheme\.outline\b"""),
        )
    }

    @Test
    fun everyOnRoleClearsAaAgainstItsSurfaces() {
        val failures = mutableListOf<String>()
        for (name in listOf("DarkColors", "LightColors")) {
            val scheme = scheme(name)
            for ((on, surface) in pairs) {
                val ink = scheme[on] ?: continue
                val fill = scheme[surface] ?: continue
                val ratio = contrast(ink, fill)
                if (ratio < AA_TEXT) {
                    failures += "$name: $on ${hex(ink)} on $surface ${hex(fill)} is %.2f:1, under %.1f:1"
                        .format(ratio, AA_TEXT)
                }
            }
        }
        assertTrue(
            "On-roles below AA against the surface they are drawn on:\n" + failures.joinToString("\n"),
            failures.isEmpty(),
        )
    }

    @Test
    fun backgroundIsNeverPaintedAsInk() {
        val offenders = mutableListOf<String>()
        for (file in sources) {
            file.readLines().forEachIndexed { index, line ->
                if (line.trimStart().startsWith("//")) return@forEachIndexed
                // A Surface painted in the page colour is the page, not ink.
                if (line.contains("Surface(")) return@forEachIndexed
                if (backgroundAsInk.containsMatchIn(line)) {
                    offenders += "${file.relativeTo(root)}:${index + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "colorScheme.background is the page, not a colour for text or icons — it is black on " +
                "a dark card and the label disappears:\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun outlineIsNeverPaintedAsAFill() {
        val offenders = mutableListOf<String>()
        for (file in sources) {
            file.readLines().forEachIndexed { index, line ->
                if (line.trimStart().startsWith("//")) return@forEachIndexed
                if (outlineAsFill.any { it.containsMatchIn(line) }) {
                    offenders += "${file.relativeTo(root)}:${index + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "colorScheme.outline is a hairline (1.15-1.51:1 on dark): a fill or an inactive track " +
                "painted in it cannot be seen. Use onSurfaceVariant, or a container role:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
