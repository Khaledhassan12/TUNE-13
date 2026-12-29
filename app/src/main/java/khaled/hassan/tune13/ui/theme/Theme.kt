package khaled.hassan.tune13.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.settings.AppFont

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_regular, FontWeight.W500),
    Font(R.font.sf_pro_display_medium, FontWeight.W600),
    Font(R.font.sf_pro_display_semibold, FontWeight.W700),
    Font(R.font.sf_pro_display_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val Tune13Typography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

/**
 * Vazirmatn for Persian UI, where SF Pro Display lacks Arabic-script glyphs.
 * Letter spacing stays at 0 so cursive Persian letters stay joined cleanly.
 */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.W400),
    Font(R.font.vazirmatn_medium, FontWeight.W500),
    Font(R.font.vazirmatn_semibold, FontWeight.W600),
    Font(R.font.vazirmatn_bold, FontWeight.W700),
    Font(R.font.vazirmatn_extrabold, FontWeight.W800),
)

private const val VazirmatnLineHeightRatio = 1.562f

private val VazirmatnTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).inFamily(Vazirmatn, VazirmatnLineHeightRatio)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = mapStyles { it.copy(fontFamily = family) }

/** Rebuilds every style in the scale through [style], so none keeps a default. */
private fun Typography.mapStyles(style: (TextStyle) -> TextStyle) = Typography(
    displayLarge = style(displayLarge),
    displayMedium = style(displayMedium),
    displaySmall = style(displaySmall),
    headlineLarge = style(headlineLarge),
    headlineMedium = style(headlineMedium),
    headlineSmall = style(headlineSmall),
    titleLarge = style(titleLarge),
    titleMedium = style(titleMedium),
    titleSmall = style(titleSmall),
    bodyLarge = style(bodyLarge),
    bodyMedium = style(bodyMedium),
    bodySmall = style(bodySmall),
    labelLarge = style(labelLarge),
    labelMedium = style(labelMedium),
    labelSmall = style(labelSmall),
)

/*
 * The faces the Font setting offers beside SF Pro.
 *
 * Each carries Arabic and Latin in the same file, in four cuts, and each is
 * under the SIL Open Font License, which is what lets it ship inside the app.
 * The notices beside the app carry the copyright lines and the licence itself.
 * Their weights are used as they come: the one-cut-lighter shift above was
 * measured against Apple Music's own screens and belongs to SF Pro alone.
 */
val ReadexPro = FontFamily(
    Font(R.font.readex_pro_regular, FontWeight.W400),
    Font(R.font.readex_pro_medium, FontWeight.W500),
    Font(R.font.readex_pro_semibold, FontWeight.W600),
    Font(R.font.readex_pro_bold, FontWeight.W700),
    Font(R.font.readex_pro_bold, FontWeight.W800),
)

val Cairo = FontFamily(
    Font(R.font.cairo_regular, FontWeight.W400),
    Font(R.font.cairo_medium, FontWeight.W500),
    Font(R.font.cairo_semibold, FontWeight.W600),
    Font(R.font.cairo_bold, FontWeight.W700),
    Font(R.font.cairo_bold, FontWeight.W800),
)

val Alexandria = FontFamily(
    Font(R.font.alexandria_regular, FontWeight.W400),
    Font(R.font.alexandria_medium, FontWeight.W500),
    Font(R.font.alexandria_semibold, FontWeight.W600),
    Font(R.font.alexandria_bold, FontWeight.W700),
    Font(R.font.alexandria_bold, FontWeight.W800),
)

/**
 * SF Pro's own line height, measured off the bundled faces: ascent minus
 * descent, over the em (1950 + 494 over 2048).
 *
 * Every other family carries it explicitly. An Arabic face has a taller ascent
 * and descent than SF Pro, and left to itself it would make every row it is set
 * in taller the moment somebody picked it: the same list, the same strings, a
 * different height. Fixing the height keeps the layout where it is.
 */
private const val LineHeightRatio = 1.1934f

/**
 * The same figure for a face that is not SF Pro, measured off the file rather
 * than assumed: ascent minus descent over the em, from the font's own hhea
 * table. Cairo is the reason this exists — 1303 + 571 over 1000 em is 1.874,
 * and a line set at SF Pro's 1.1934 clipped every descender it had, which in
 * Arabic is most of the word.
 */
private const val AlexandriaLineHeightRatio = 1.219f
private const val ReadexProLineHeightRatio = 1.250f
private const val CairoLineHeightRatio = 1.874f

/**
 * [Tune13Typography] set in [family]: the same sizes and weights, no tracking,
 * and [LineHeightRatio] as the line height.
 *
 * The tracking in [Tune13Typography] was measured off Apple Music's SF Pro
 * screens, and it is negative where SF Pro wants closing up. On an Arabic face
 * that same negative tracking pulls the joins between letters apart, and Arabic
 * wants no tracking at all. So every family other than SF Pro is set at zero,
 * Latin included, which is also what these faces were drawn for.
 */
private fun Typography.inFamily(
    family: FontFamily,
    lineHeightRatio: Float? = LineHeightRatio,
) = mapStyles { style ->
    style.copy(
        fontFamily = family,
        letterSpacing = 0.sp,
        // A face whose own line box is taller than the ratio given would clip
        // its descenders in any row sized to the line height, so a bundled face
        // is set to its own figure. The phone's own typeface is left to the
        // platform: its metrics are unknown here, and the platform already
        // knows how to lay it out.
        lineHeight = when {
            lineHeightRatio == null -> TextUnit.Unspecified
            style.fontSize.value > 0f -> style.fontSize * lineHeightRatio
            else -> style.lineHeight
        },
    )
}

/** The phone's own typeface, so a font picked in the phone's settings reaches the app. */
private val SystemTypography = Tune13Typography.inFamily(FontFamily.Default, lineHeightRatio = null)

/**
 * The ratio of the face currently drawing, or null where the platform lays the
 * face out itself and its metrics are unknown here.
 */
private val LocalLineHeightRatio = staticCompositionLocalOf<Float?> { LineHeightRatio }

/**
 * The line box the face that is drawing needs for [fontSize], and never less
 * than [atLeast].
 *
 * The type scale gets this from [inFamily], but a screen that pins a line height
 * for its own design overrides it, and a pin is a figure measured against SF Pro
 * on an SF Pro screen. Cairo's own line box is 1.874 of the size, so the same pin
 * on the same text cut the bottom off every descender it had, which in Arabic is
 * most of the word. Pinning through this instead keeps the design on the faces
 * that fit inside it and opens the line up only for the faces that do not, so the
 * row is the height the designer asked for on SF Pro and the height the letters
 * need on anything taller.
 */
@Composable
@ReadOnlyComposable
fun faceLineBox(fontSize: TextUnit, atLeast: TextUnit): TextUnit {
    val ratio = LocalLineHeightRatio.current ?: return atLeast
    if (fontSize.type != TextUnitType.Sp || atLeast.type != TextUnitType.Sp) return atLeast
    val faceBox = fontSize * ratio
    return if (faceBox.value > atLeast.value) faceBox else atLeast
}
private val ReadexProTypography = Tune13Typography.inFamily(ReadexPro, ReadexProLineHeightRatio)
private val CairoTypography = Tune13Typography.inFamily(Cairo, CairoLineHeightRatio)
private val AlexandriaTypography = Tune13Typography.inFamily(Alexandria, AlexandriaLineHeightRatio)

@Composable
fun Tune13Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    content: @Composable () -> Unit,
) {
    val isPersian = LocalConfiguration.current.locales.get(0)?.language == "fa"
    // The face's own ratio travels with the scale it belongs to, so a screen that
    // pins a line height can ask the face that will draw rather than guess.
    val ratio = when {
        isPersian -> VazirmatnLineHeightRatio
        font == AppFont.SYSTEM -> null
        font == AppFont.READEX_PRO -> ReadexProLineHeightRatio
        font == AppFont.CAIRO -> CairoLineHeightRatio
        font == AppFont.ALEXANDRIA -> AlexandriaLineHeightRatio
        else -> LineHeightRatio
    }
    CompositionLocalProvider(LocalLineHeightRatio provides ratio) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = when {
                // Persian gets its own face wherever it is selected; every other
                // locale keeps the six choices the font pack added.
                isPersian -> VazirmatnTypography
                font == AppFont.DEFAULT -> Tune13Typography
                font == AppFont.SYSTEM -> SystemTypography
                font == AppFont.READEX_PRO -> ReadexProTypography
                font == AppFont.CAIRO -> CairoTypography
                font == AppFont.ALEXANDRIA -> AlexandriaTypography
                else -> LegacyTypography
            },
            content = content,
        )
    }
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

