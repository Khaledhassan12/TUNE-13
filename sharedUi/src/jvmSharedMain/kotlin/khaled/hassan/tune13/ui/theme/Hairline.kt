package khaled.hassan.tune13.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/*
 * The hairline that separates one row from the next.
 *
 * These are the values `outline` carried in every release up to 1.18.15, and the
 * values upstream's own `Theme.kt` still carries: #2C2C2E on the dark page and
 * #E5E5EA on the light one. They are deliberately almost invisible - 1.39:1
 * against the dark surface, 1.17:1 against the light one - which is what makes a
 * list read as a list of rows and not as a table with rules drawn on it.
 *
 * `outline` is no longer these values. 1.18.16 raised it to #626267 / #88888D so
 * that a control boundary would clear 3:1, and every divider in the app is drawn
 * with `outline`, so raising it put a visible rule under every row on every
 * screen. Dividers read this instead; `outline` keeps its contrast where it
 * really does bound a control, which in this app is the equaliser's slider
 * track.
 */
internal val HairlineDark = Color(0xFF2C2C2E)
internal val HairlineLight = Color(0xFFE5E5EA)

/**
 * [HairlineDark] or [HairlineLight], whichever belongs to the theme in force.
 *
 * A `ColorScheme` has no "am I dark" flag, so the surface decides: the dark page
 * is #0D0D0F and the light one is #F7F7F9, and nothing the app paints is near
 * the halfway point between them. This is the same test `PillSegmentedControl`
 * already makes for its track.
 */
@Composable
@ReadOnlyComposable
fun hairline(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) HairlineLight else HairlineDark
