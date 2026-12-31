package khaled.hassan.tune13

import org.junit.Assert.assertEquals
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
 *   in both schemes, read straight out of the palette file the schemes are
 *   built in (ui/theme/Palette.kt; they lived in Theme.kt when this test was
 *   written and moved out so a JVM test could read them as values);
 * - the two source patterns that shipped the invisible controls are gone:
 *   `colorScheme.background` as a tint or label colour (black on a dark card),
 *   and `colorScheme.outline` as a fill or a slider's inactive track.
 *
 * The scans follow a colour held in a local one hop, and stop there: a role
 * returned by a helper or picked inside a when-expression cannot be traced
 * without a compiler plugin, and pretending a regex can would make the check
 * look stronger than it is. That gap is why the segmented control's own
 * contrast is measured directly - a colour that arrives by any route still has
 * to clear the line where it is painted.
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
            while (!File(dir, "app/src/main/java").exists()) {
                dir = dir.parentFile ?: break
            }
            dir
        }

        /**
         * Where the two schemes are built: Theme.kt, where upstream keeps them.
         *
         * This guard reads that file's text, so it sees only the roles the app
         * names. Everything the scheme leaves out is Material's own, and is
         * measured as a real value in ColorContrastTest, which reads the two
         * schemes themselves.
         */
        private val paletteFile: File by lazy {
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
            "onBackground" to "background",
            "onSurfaceVariant" to "surfaceVariant",
            "onPrimary" to "primary",
        )

        /**
         * The call sites upstream's own design paints this way, by file.
         *
         * The parity pass of 2026-12-31 put these back to upstream: the
         * equalizer's puck and knob are the page colour, and its fader and trim
         * tracks and Discord's indicator, artwork and progress fills are
         * `outline`. Against the card they sit on they are 1.2-1.5:1, exactly as
         * they are in BitChord. Without this list the guard reopens the drift it
         * was written to stop; with it every other call site is still held to the
         * rule, and both colours are still measured in ColorContrastTest.
         */
        private val upstreamFillSites = setOf(
            "app/src/main/java/khaled/hassan/tune13/ui/screens/EqualizerScreen.kt",
            "app/src/main/java/khaled/hassan/tune13/ui/screens/DiscordScreen.kt",
        )

        private const val AA_TEXT = 4.5

        /**
         * The segmented pill against its own track. Below 3:1 on purpose: the
         * pill is upstream's (white on light, #636366 on dark) and the user chose
         * it over our contrast pass. The label on the pill still has to clear
         * [AA_TEXT]; this floor is only here so a pill that fades back into the
         * track - the 1.06:1 the control once shipped - fails the build.
         */
        private const val PILL_AGAINST_TRACK = 1.1

        /** The number of role pairs the palette test resolves. Raise it when [pairs] grows. */
        private const val EXPECTED_PAIRS = 12

        private fun scheme(name: String): Map<String, Int> {
            val text = paletteFile.readText()
            val start = text.indexOf("$name = ")
            require(start >= 0) { "no $name in ${paletteFile.path}" }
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

        /** [fg] painted at [alpha] over [bg], as a translucent fill composites. */
        private fun over(fg: Int, alpha: Double, bg: Int): Int {
            fun channel(shift: Int): Int {
                val f = (fg shr shift) and 0xFF
                val b = (bg shr shift) and 0xFF
                return Math.round(f * alpha + b * (1 - alpha)).toInt().coerceIn(0, 255)
            }
            return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }

        /** `colorScheme.background` used to paint text or an icon rather than a page. */
        private val backgroundAsInk =
            Regex("""\b(tint|color|contentColor)\s*=\s*MaterialTheme\.colorScheme\.background\b""")

        /** `outline` used as a fill, or as a slider's inactive track: a hairline doing a fill's job. */
        private val outlineAsFill = listOf(
            Regex("""inactiveTrackColor\s*=\s*MaterialTheme\.colorScheme\.outline\b"""),
            Regex("""\.background\(\s*MaterialTheme\.colorScheme\.outline\b"""),
        )

        /**
         * A colour held in a local and then used as ink, a fill or a track.
         *
         * One hop only, and that is the honest limit: `val veil =
         * MaterialTheme.colorScheme.background` followed by `color = veil` is
         * caught, because both lines are in the same file and the name is in
         * the text. A colour returned by a helper - `fun pageColor() =
         * MaterialTheme.colorScheme.background`, or a role reached through a
         * when-expression - cannot be followed without a compiler plugin, and a
         * regex dressed up to look like it does would be worse than saying so.
         * That case is why [theSegmentedControlKeepsEveryLabelReadable] exists:
         * it measures the pairs a component actually paints, so a colour that
         * arrives by any route still has to clear the line.
         */
        private fun heldAs(role: String, use: String): List<String> {
            val assigned = Regex("""\b(?:val|var)\s+(\w+)\s*=\s*MaterialTheme\.colorScheme\.$role\b""")
            val offenders = mutableListOf<String>()
            for (file in sources) {
                val lines = file.readLines()
                val names = lines.mapNotNull { assigned.find(it)?.groupValues?.get(1) }.toSet()
                if (names.isEmpty()) continue
                val uses = names.map { Regex(use.replace(NAME, Regex.escape(it))) }
                lines.forEachIndexed { index, line ->
                    if (line.trimStart().startsWith("//")) return@forEachIndexed
                    if (uses.any { it.containsMatchIn(line) }) {
                        offenders += "${file.relativeTo(root)}:${index + 1}: ${line.trim()}"
                    }
                }
            }
            return offenders
        }

        /** True for an offender line that belongs to one of [upstreamFillSites]. */
        private fun String.isInUpstreamFillSite(): Boolean =
            upstreamFillSites.any { startsWith("$it:") }

        /** Where a held colour's name goes in a use pattern. */
        private const val NAME = "@NAME@"
    }

    @Test
    fun everyOnRoleClearsAaAgainstItsSurfaces() {
        val failures = mutableListOf<String>()
        val missing = mutableListOf<String>()
        var checked = 0
        for (name in listOf("DarkColors", "LightColors")) {
            val scheme = scheme(name)
            for ((on, surface) in pairs) {
                val ink = scheme[on]
                val fill = scheme[surface]
                if (ink == null || fill == null) {
                    missing += "$name: $on on $surface"
                    continue
                }
                checked++
                val ratio = contrast(ink, fill)
                if (ratio < AA_TEXT) {
                    failures += "$name: $on ${hex(ink)} on $surface ${hex(fill)} is %.2f:1, under %.1f:1"
                        .format(ratio, AA_TEXT)
                }
            }
        }
        // A renamed or dropped role used to make this test pass by checking
        // less: the loop skipped whatever it could not find. It now fails
        // instead, and the count has to be raised deliberately when a pair is
        // added to the list above.
        assertTrue(
            "These pairs no longer resolve, so the check was about to shrink: " + missing.joinToString(", "),
            missing.isEmpty(),
        )
        assertEquals("role pairs actually checked", EXPECTED_PAIRS, checked)
        assertTrue(
            "On-roles below AA against the surface they are drawn on:\n" + failures.joinToString("\n"),
            failures.isEmpty(),
        )
    }

    @Test
    fun theSegmentedControlKeepsEveryLabelReadable() {
        val component = File(
            root,
            "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/components/PillSegmentedControl.kt",
        )
        val text = component.readText()

        fun expression(name: String): String = (
            Regex("""(?:^|\n)\s*(?:private )?(?:val|const val) $name\s*=\s*(.+)""").find(text)
                ?: throw AssertionError(
                    "no $name in ${component.name}. If it was renamed, teach this test the new name: " +
                        "a check that quietly finds nothing is worse than no check.",
                )
            ).groupValues[1].trim()

        fun asColour(expr: String): Int {
            val token = expr.trim()
            // Both forms the file uses: Color(0xFF73737D) and Color.White.
            val inner = when {
                token.startsWith("Color(") -> token.substringAfter("Color(").substringBefore(")")
                token.startsWith("Color.") -> token.substringAfter("Color.")
                else -> token
            }
            return when (inner) {
                "White" -> 0xFFFFFFFF.toInt()
                "Black" -> 0xFF000000.toInt()
                else -> inner.removePrefix("0x").toLong(16).toInt()
            }
        }

        fun asAlpha(expr: String): Double = expr.removeSuffix("f").toDouble()

        // The control draws from SegmentedControlPalette, so these are read from
        // that object rather than from file-level constants: the names are the
        // ones the composable itself uses, which is the point of the object.
        val trackFill = asColour(expression("trackFill"))
        val darkAlpha = asAlpha(expression("darkTrackAlpha"))
        val lightAlpha = asAlpha(expression("lightTrackAlpha"))
        val darkLabel = asColour(expression("trackLabelDark"))
        val lightLabel = asColour(expression("trackLabelLight"))
        val lightPill = asColour(expression("lightPill"))
        val darkPill = asColour(expression("darkPill"))
        val pillLabelLight = asColour(expression("pillLabelLight"))
        val pillLabelDark = asColour(expression("pillLabelDark"))

        val dark = scheme("DarkColors")
        val light = scheme("LightColors")
        fun role(scheme: Map<String, Int>, name: String) =
            scheme[name] ?: throw AssertionError("no $name in the palette")

        // The track is a translucent fill, so it is measured where it is drawn:
        // over the page and over a card. The card is surfaceVariant here: it is
        // the fill the scheme names, and the one every card in the app draws.
        val darkTrackPage = over(trackFill, darkAlpha, role(dark, "background"))
        val darkTrackCard = over(trackFill, darkAlpha, role(dark, "surfaceVariant"))
        val lightTrackPage = over(trackFill, lightAlpha, role(light, "background"))
        val lightTrackCard = over(trackFill, lightAlpha, role(light, "surfaceVariant"))

        val checks = listOf(
            Triple("dark: an unselected label on the track over the page", contrast(darkLabel, darkTrackPage), AA_TEXT),
            Triple("dark: an unselected label on the track over a card", contrast(darkLabel, darkTrackCard), AA_TEXT),
            Triple("dark: the selected label on the pill", contrast(pillLabelDark, darkPill), AA_TEXT),
            // The pill is upstream's and sits below 3:1 against its track by
            // design - 2.84:1 over the page, 2.13:1 over a card. The label above
            // is what makes the selection readable; this floor only catches a
            // pill that has gone invisible.
            Triple("dark: the pill against the track over the page", contrast(darkPill, darkTrackPage), PILL_AGAINST_TRACK),
            Triple("dark: the pill against the track over a card", contrast(darkPill, darkTrackCard), PILL_AGAINST_TRACK),
            Triple("light: an unselected label on the track over the page", contrast(lightLabel, lightTrackPage), AA_TEXT),
            Triple("light: an unselected label on the track over a card", contrast(lightLabel, lightTrackCard), AA_TEXT),
            // On light the pill is white and its label is black: 21:1, the
            // strongest pairing in the control. The pill against the track is
            // 1.15:1 over the page and 1.22:1 over a card, upstream's own
            // design, kept by his instruction.
            Triple("light: the selected label on the pill", contrast(pillLabelLight, lightPill), AA_TEXT),
            Triple("light: the pill against the track over the page", contrast(lightPill, lightTrackPage), PILL_AGAINST_TRACK),
            Triple("light: the pill against the track over a card", contrast(lightPill, lightTrackCard), PILL_AGAINST_TRACK),
        )
        val failures = checks.filter { it.second < it.third }.map {
            "%s is %.2f:1, under %.1f:1".format(it.first, it.second, it.third)
        }
        assertTrue(
            "The segmented control's own labels or pill fall under the line:\n" + failures.joinToString("\n"),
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
        offenders += heldAs("background", """\b(tint|color|contentColor)\s*=\s*@NAME@\b""")
            .filterNot { it.isInUpstreamFillSite() }
        assertTrue(
            "colorScheme.background is the page, not a colour for text or icons - it is black on " +
                "a dark card and the label disappears, whether it is written inline or held in a local:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun outlineIsNeverPaintedAsAFill() {
        val offenders = mutableListOf<String>()
        for (file in sources) {
            file.readLines().forEachIndexed { index, line ->
                if (line.trimStart().startsWith("//")) return@forEachIndexed
                val path = file.relativeTo(root).path.replace(File.separatorChar, '/')
                if (path in upstreamFillSites) return@forEachIndexed
                if (outlineAsFill.any { it.containsMatchIn(line) }) {
                    offenders += "$path:${index + 1}: ${line.trim()}"
                }
            }
        }
        offenders += heldAs("outline", """inactiveTrackColor\s*=\s*@NAME@\b""").filterNot { it.isInUpstreamFillSite() }
        offenders += heldAs("outline", """\.background\(\s*@NAME@\b""").filterNot { it.isInUpstreamFillSite() }
        assertTrue(
            "colorScheme.outline is a hairline (1.15-1.51:1 on dark): a fill or an inactive track " +
                "painted in it cannot be seen, whether it is written inline or held in a local. " +
                "Use onSurfaceVariant, or a container role:\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
