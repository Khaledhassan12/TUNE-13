package khaled.hassan.tune13

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The eight values that had drifted off upstream, pinned where they sit.
 *
 * Each one is a single value a screen draws with — a colour role, an opacity, a
 * shape, an alpha, a spacing, a header — and each is checked in the file that
 * owns it, so a later pass at the same screen cannot quietly move it again. The
 * ninth (the Santa cap's tap spring) is not here: it went with the tap itself,
 * see the PR.
 *
 * Reads the sources rather than rendering them: these are values, not layouts,
 * and the same measurement upstream's own guards made.
 */
class UiParityTest {

    private companion object {
        /** The repo root, found by walking up until the app module is there. */
        val root: File by lazy {
            var dir = File(".").canonicalFile
            while (!File(dir, "app/src/main/java").exists()) {
                dir = dir.parentFile ?: break
            }
            dir
        }

        const val APP = "app/src/main/java/khaled/hassan/tune13"
        const val THEME = "$APP/ui/theme/Theme.kt"
        const val EQUALIZER = "$APP/ui/screens/EqualizerScreen.kt"
        const val DISCORD = "$APP/ui/screens/DiscordScreen.kt"
        const val LYRICS = "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/player/PlayerLyrics.kt"
        const val TV_THEME = "tv/src/main/java/khaled/hassan/tune13/ui/tv/theme/TvTheme.kt"
        const val TV_DIALOGS = "tv/src/main/java/khaled/hassan/tune13/ui/tv/dialogs/TvDialogs.kt"
        const val SEARCH = "sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/SearchScreen.kt"

        fun source(path: String): String = File(root, path).readText()

        /** The text between two markers, both of which must be there. */
        fun region(path: String, start: String, end: String): String {
            val text = source(path)
            val from = text.indexOf(start)
            assertTrue("$path: no $start", from >= 0)
            val to = text.indexOf(end, from + start.length)
            assertTrue("$path: no $end after $start", to >= 0)
            return text.substring(from, to)
        }

        fun count(haystack: String, needle: String): Long =
            haystack.windowed(needle.length).count { it == needle }.toLong()
    }

    @Test
    fun theColourSchemeNamesUpstreamsNineRolesAndNothingElse() {
        val theme = source(THEME)
        assertTrue("DarkColors is not built here", theme.contains("val DarkColors = darkColorScheme("))
        assertTrue("LightColors is not built here", theme.contains("val LightColors = lightColorScheme("))
        for (role in listOf(
            "primary = Color.White,",
            "onPrimary = Color.Black,",
            "background = Color.Black,",
            "onBackground = Color.White,",
            "surface = Color(0xFF0D0D0F),",
            "onSurface = Color.White,",
            "surfaceVariant = Color(0xFF1C1C1E),",
            "onSurfaceVariant = Color(0xFF8E8E93),",
            "outline = Color(0xFF2C2C2E),",
        )) {
            assertEquals("dark scheme: $role", 1L, count(theme, role))
        }
        // Every other role is Material's to fill; naming one here is the drift.
        for (role in listOf("primaryContainer", "tertiaryContainer", "surfaceContainerHigh", "surfaceDim", "scrim =")) {
            assertFalse("the scheme names $role again", theme.contains(role))
        }
        assertFalse(
            "ui/theme/Palette.kt is back; the scheme belongs in Theme.kt",
            File(root, "$APP/ui/theme/Palette.kt").exists(),
        )
    }

    @Test
    fun theDisabledOpacityIsUpstreamsAgain() {
        assertEquals(1L, count(source("$APP/ui/components/IosSwitch.kt"), "alpha = if (enabled) 1f else 0.45f"))
        assertEquals(1L, count(source("$APP/ui/components/IosMenu.kt"), "val alpha = if (enabled) 1f else 0.4f"))
        assertEquals(1L, count(source("$APP/ui/components/SongActionsMenu.kt"), "val alpha = if (enabled) 1f else 0.4f"))
        assertEquals(1L, count(source("$APP/ui/components/UpdateAvailableDialog.kt"), "copy(alpha = if (enabled) 1f else 0.4f)"))
        assertEquals(
            1L,
            count(
                source("$APP/ui/onboarding/OnboardingScreen.kt"),
                "if (enabled) 1f else 0.4f, tween(180), label = \"pillAlpha\"",
            ),
        )
    }

    @Test
    fun theEqualizerDrawsItsPuckTrackAndKnobInUpstreamsColours() {
        val equalizer = source(EQUALIZER)
        assertEquals(1L, count(equalizer, "val puckColor = MaterialTheme.colorScheme.background"))
        assertEquals(2L, count(equalizer, "val trackColor = MaterialTheme.colorScheme.outline"))
        assertEquals(2L, count(equalizer, "val knobColor = MaterialTheme.colorScheme.background"))
        assertFalse("the equalizer branches on the theme again", equalizer.contains("luminance()"))
    }

    @Test
    fun theTwoLyricsTogglesAreDiscsAgain() {
        val lyrics = source(LYRICS)
        assertEquals(2L, count(lyrics, ".clip(CircleShape)"))
        assertFalse("the 7dp tile is back", lyrics.contains("LYRICS_TOGGLE_SHAPE"))
    }

    @Test
    fun theTvsTertiaryTextIsAtUpstreamsAlpha() {
        assertEquals(1L, count(source(TV_THEME), "val TextTertiary = Color.White.copy(alpha = 0.38f)"))
    }

    @Test
    fun theTvAboutDialogRowsSitAtFiveDpWithNoSpacer() {
        val about = region(TV_DIALOGS, "fun TvAboutDialog(", "\n@Composable")
        assertEquals(1L, count(about, "Arrangement.spacedBy(5.dp)"))
        assertFalse("the 16dp spacer is back", about.contains("Spacer(modifier = Modifier.height(16.dp))"))
    }

    @Test
    fun discordFillsAreOutlineAndItsDisabledLabelIsHalf() {
        val discord = source(DISCORD)
        assertEquals(3L, count(discord, ".background(MaterialTheme.colorScheme.outline)"))
        assertEquals(1L, count(discord, "outline.copy(alpha = if (enabled) 0.9f else 0.4f)"))
        assertEquals(1L, count(discord, "copy(alpha = if (enabled) 1f else 0.5f)"))
        assertFalse("the light/dark accent branch is back", discord.contains("luminance()"))
    }

    @Test
    fun searchResultsCarryUpstreamsPlainSectionHeader() {
        val sections = region(
            SEARCH,
            "searchSections(results.data, filter).forEach",
            "if (loadingMore) {",
        )
        assertEquals(1L, count(sections, "style = MaterialTheme.typography.titleSmall,"))
        assertEquals(1L, count(sections, "top = 16.dp,"))
        assertEquals(1L, count(sections, "bottom = 6.dp,"))
        val search = source(SEARCH)
        assertFalse("the card shelves are back", search.contains("SearchCardShelf"))
        assertFalse("the shelf/row split is back", search.contains("SearchSectionKind"))
    }
}
