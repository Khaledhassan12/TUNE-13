package khaled.hassan.tune13.ui.theme

import androidx.compose.ui.graphics.Color
import khaled.hassan.tune13.ui.components.SegmentedControlPalette
import org.junit.Assert.fail
import org.junit.Test
import java.util.Locale
import kotlin.math.pow

/**
 * The palette, held to the contrast the rest of the app assumes it has.
 *
 * This exists because of a whole class of defect that screenshots only catch
 * after the fact: `outline` at #2C2C2E on a #0D0D0F surface is a hairline
 * nobody can see, and the same value was reused for `primaryContainer`,
 * `tertiaryContainer` and `surfaceBright`, so a control drawn in it disappeared
 * in both themes at once. A person reading a commit cannot measure that; a test
 * can.
 *
 * Every pair below is one the app actually puts on screen: text on a surface, a
 * label on its container, and the segmented control's two states. The
 * thresholds are WCAG 2.1 AA, unadjusted: 4.5:1 for text, 3:1 for the boundary
 * of a control that is not text. If one fails, the palette is wrong, not the
 * number.
 *
 * What this cannot see: anything painted behind the colour. A gradient, a
 * photograph, a blurred backdrop or an elevation tint all change the surface a
 * role is measured against, and none of them is a `ColorScheme` field. Nor can
 * it see state carried by alpha (a dimmed row is dimmed on purpose), or text
 * coloured at the call site instead of from a role. Those still need eyes on a
 * screen; this covers the ground where the role itself is the defect.
 */
class ColorContrastTest {

    /** WCAG 2.1 AA: normal text. */
    private val textMinimum = 4.5

    /** WCAG 2.1 AA: a non-text control boundary or graphic. */
    private val controlMinimum = 3.0

    /**
     * What the segmented control's pill is held to against its own track.
     *
     * Below the 3:1 a shape normally wants, deliberately: the pill is upstream's
     * (white on light, #636366 on dark) and the user asked for it by name. The
     * reading is carried by the label on the pill, which stays at [textMinimum];
     * this floor exists so a pill that fades into the track again - the 1.06:1
     * the control once shipped - still fails the build.
     */
    private val pillAgainstTrackMinimum = 1.1

    /**
     * Roles that are deliberately below the thresholds above, named, with the reason.
     *
     * `outline` only. It is the app's design as shipped in every release before this
     * test existed - #2C2C2E on dark, #E5E5EA on light, a hairline at 1.15-1.51:1 -
     * and it is also the colour every row separator draws (RowDivider and its call
     * sites across ten screens, the sheet dividers, the top bar's hairline). Raising
     * it to 3:1 on 2026-12-28 made a line appear under every row, and the app's owner
     * rejected that on sight and chose the design over the border. Exempted on his
     * decision, 2026-12-28. Nothing else is exempt: the assertions below still run
     * for every other role, and a new entry here needs the same kind of reason.
     */
    private val exemptRoles = setOf("outline")

    /**
     * The one pair upstream's own scheme puts below AA, measured and printed but not
     * failed.
     *
     * `onSurfaceVariant` is iOS's secondary grey and `surfaceContainerHigh` is
     * Material's, so secondary text on a raised card is 4.40:1 dark and 4.14:1 light.
     * Both numbers are BitChord's, and the decision on 2026-12-31 was to match BitChord.
     */
    private val UPSTREAM_SECONDARY_ON_CONTAINER =
        "upstream's onSurfaceVariant on Material's surfaceContainerHigh: his decision, not this test's"

    // ---- Dark theme ---------------------------------------------------------

    @Test
    fun `dark theme roles clear AA against the surface they sit on`() {
        assertRole("dark", "onSurface", DarkColors.onSurface, DarkColors.surface, textMinimum)
        assertRole("dark", "onSurfaceVariant", DarkColors.onSurfaceVariant, DarkColors.surface, textMinimum)
        // outlineVariant is deliberately absent: the scheme documents it as a
        // decorative divider, a step softer than the outline, and a divider that
        // separates nothing interactive is not held to 3:1.
        assertRole("dark", "outline", DarkColors.outline, DarkColors.surface, controlMinimum)
        assertRole("dark", "onBackground", DarkColors.onBackground, DarkColors.background, textMinimum)
        assertRole("dark", "onSurface", DarkColors.onSurface, DarkColors.surfaceContainerHigh, textMinimum)
        assertRole(
            "dark",
            "onSurfaceVariant",
            DarkColors.onSurfaceVariant,
            DarkColors.surfaceContainerHigh,
            textMinimum,
            exempt = UPSTREAM_SECONDARY_ON_CONTAINER,
        )
    }

    @Test
    fun `dark theme container pairs clear AA`() {
        assertRole("dark", "onPrimary", DarkColors.onPrimary, DarkColors.primary, textMinimum)
        assertRole(
            "dark",
            "onPrimaryContainer",
            DarkColors.onPrimaryContainer,
            DarkColors.primaryContainer,
            textMinimum,
        )
        assertRole(
            "dark",
            "onSecondaryContainer",
            DarkColors.onSecondaryContainer,
            DarkColors.secondaryContainer,
            textMinimum,
        )
        assertRole(
            "dark",
            "onTertiaryContainer",
            DarkColors.onTertiaryContainer,
            DarkColors.tertiaryContainer,
            textMinimum,
        )
        assertRole("dark", "onError", DarkColors.onError, DarkColors.error, textMinimum)
    }

    @Test
    fun `dark theme segmented control is legible in both states`() {
        val track = SegmentedControlPalette.trackFill.over(
            SegmentedControlPalette.darkTrackAlpha,
            DarkColors.surface,
        )
        assertRole("dark", "segmented label (unselected)", SegmentedControlPalette.trackLabelDark, track, textMinimum)
        assertRole(
            "dark",
            "segmented label (selected)",
            SegmentedControlPalette.pillLabelDark,
            SegmentedControlPalette.darkPill,
            textMinimum,
        )
        // The pill is upstream's own, and it is deliberately the quieter of the
        // two signals rather than 3:1 against the track: #636366 reads 2.84:1
        // over the page and 2.13:1 over a card. The label above is what makes
        // the selection readable; the floor here only catches a pill that has
        // gone invisible again. See PillSegmentedControl.
        assertRole(
            "dark",
            "segmented pill against its track",
            SegmentedControlPalette.darkPill,
            track,
            pillAgainstTrackMinimum,
        )
    }

    // ---- Light theme --------------------------------------------------------

    @Test
    fun `light theme roles clear AA against the surface they sit on`() {
        assertRole("light", "onSurface", LightColors.onSurface, LightColors.surface, textMinimum)
        assertRole("light", "onSurfaceVariant", LightColors.onSurfaceVariant, LightColors.surface, textMinimum)
        assertRole("light", "outline", LightColors.outline, LightColors.surface, controlMinimum)
        assertRole("light", "onBackground", LightColors.onBackground, LightColors.background, textMinimum)
        assertRole("light", "onSurface", LightColors.onSurface, LightColors.surfaceContainerHigh, textMinimum)
        assertRole(
            "light",
            "onSurfaceVariant",
            LightColors.onSurfaceVariant,
            LightColors.surfaceContainerHigh,
            textMinimum,
            exempt = UPSTREAM_SECONDARY_ON_CONTAINER,
        )
    }

    @Test
    fun `light theme container pairs clear AA`() {
        assertRole("light", "onPrimary", LightColors.onPrimary, LightColors.primary, textMinimum)
        assertRole(
            "light",
            "onPrimaryContainer",
            LightColors.onPrimaryContainer,
            LightColors.primaryContainer,
            textMinimum,
        )
        assertRole(
            "light",
            "onSecondaryContainer",
            LightColors.onSecondaryContainer,
            LightColors.secondaryContainer,
            textMinimum,
        )
        assertRole(
            "light",
            "onTertiaryContainer",
            LightColors.onTertiaryContainer,
            LightColors.tertiaryContainer,
            textMinimum,
        )
        assertRole("light", "onError", LightColors.onError, LightColors.error, textMinimum)
    }

    @Test
    fun `light theme segmented control is legible in both states`() {
        val track = SegmentedControlPalette.trackFill.over(
            SegmentedControlPalette.lightTrackAlpha,
            LightColors.surface,
        )
        assertRole("light", "segmented label (unselected)", SegmentedControlPalette.trackLabelLight, track, textMinimum)
        assertRole(
            "light",
            "segmented label (selected)",
            SegmentedControlPalette.pillLabelLight,
            SegmentedControlPalette.lightPill,
            textMinimum,
        )
        // White on the light track is 1.22:1 over the page and 1.28:1 over a
        // card: upstream's pill, kept because the design is theirs and the user
        // chose it. The black label on it reads 21:1, so the selection is never
        // a guess; the floor below only catches a pill that has gone invisible.
        assertRole(
            "light",
            "segmented pill against its track",
            SegmentedControlPalette.lightPill,
            track,
            pillAgainstTrackMinimum,
        )
    }

    // ---- The measurement ----------------------------------------------------

    private fun assertRole(
        theme: String,
        role: String,
        foreground: Color,
        background: Color,
        minimum: Double,
        exempt: String? = null,
    ) {
        // An exempt role or pair is still measured and printed, so the number stays
        // visible in the test log even though it is not held to the threshold.
        if (role in exemptRoles || exempt != null) {
            println(
                String.format(
                    Locale.US,
                    "%s theme: %s exempted at %s on %s, %.2f:1, needs %.1f:1%s",
                    theme,
                    role,
                    foreground.hex(),
                    background.hex(),
                    contrast(foreground, background),
                    minimum,
                    if (exempt != null) " - $exempt" else " - by exemptRoles",
                ),
            )
            return
        }
        val measured = contrast(foreground, background)
        if (measured + 1e-9 < minimum) {
            fail(
                String.format(
                    Locale.US,
                    "%s theme: %s is %s on %s, %.2f:1, and needs %.1f:1",
                    theme,
                    role,
                    foreground.hex(),
                    background.hex(),
                    measured,
                    minimum,
                ),
            )
        }
    }

    /** WCAG 2.1 relative luminance, from the sRGB channels Compose already holds as 0..1. */
    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * [this] laid over [background] the way Compose composites it, for the one
     * control that draws a translucent track rather than an opaque fill.
     */
    private fun Color.over(alpha: Float, background: Color): Color = Color(
        red = red * alpha + background.red * (1f - alpha),
        green = green * alpha + background.green * (1f - alpha),
        blue = blue * alpha + background.blue * (1f - alpha),
    )

    private fun Color.hex(): String = String.format(
        Locale.US,
        "#%02X%02X%02X",
        (red * 255f).toInt(),
        (green * 255f).toInt(),
        (blue * 255f).toInt(),
    )
}
