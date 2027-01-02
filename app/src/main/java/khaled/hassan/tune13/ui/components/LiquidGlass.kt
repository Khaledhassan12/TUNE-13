/*
 * The glass rendering itself is Kyant0/backdrop (Apache-2.0), vendored at
 * [khaled.hassan.tune13.ui.components.backdrop] — see that package for the
 * upstream attribution. This file is the integration glue, adapted from
 * EchoMusicApp/Echo-Music's GlassEffectConfig/Modifier.liquidGlass
 * (GPL-3.0), cut down from Echo's full per-component config to the on/off
 * switch, the two qualifiers and the three glass sliders Tune 13 exposes in
 * Settings (transparency, blur and saturation, ported from Melo's glass
 * options). It is used by the floating nav bar and, while enabled, the
 * app-wide floating top controls.
 */
package khaled.hassan.tune13.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import khaled.hassan.tune13.data.settings.AppSettings
import khaled.hassan.tune13.ui.components.backdrop.Backdrop
import khaled.hassan.tune13.ui.components.backdrop.backdrops.LayerBackdrop
import khaled.hassan.tune13.ui.components.backdrop.drawBackdrop
import khaled.hassan.tune13.ui.components.backdrop.effects.blur
import khaled.hassan.tune13.ui.components.backdrop.effects.colorControls
import khaled.hassan.tune13.ui.components.backdrop.effects.lens
import khaled.hassan.tune13.ui.components.backdrop.highlight.Highlight
import khaled.hassan.tune13.ui.components.backdrop.highlight.HighlightElement
import khaled.hassan.tune13.ui.components.backdrop.internal.ShapeProvider
import khaled.hassan.tune13.ui.components.backdrop.shadow.Shadow
import androidx.compose.ui.unit.dp

/** Whether the liquid glass nav bar is turned on — see [AppSettings.liquidGlass]. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** The backdrop content (app UI) that a liquid glass surface samples from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/**
 * Whether the backdrop a [liquidGlass] surface samples has been recorded since the
 * glass was last switched on.
 *
 * The recording happens in a draw pass, so the first frames after the switch comes
 * on have nothing to sample. A surface drawn then is the theme tint at the
 * transparency alpha: a pane the page reads straight through, which is exactly the
 * bar he photographed with the glass off. [Modifier.liquidGlass] draws the solid
 * surface until this is true, so the bar can only ever be glass over a backdrop
 * that exists.
 *
 * Deliberate difference from upstream, decided on 2027-01-02. BitChord has no such
 * guard and samples from the first frame, which reads through for a moment when the
 * glass is switched on. We keep the guard: it is the only thing in this path that
 * makes ours better rather than merely different, and the switch is instant with it.
 * The cost of keeping it is this: it is a flag outside the composition, so it must
 * have a writer. 1.23.9 deleted the writer and left the reader, and the switch was
 * dead for three releases. GlassStartGuardTest fails if either side goes missing.
 */
val glassBackdropReady = MutableStateFlow(false)

/**
 * Whether a glass surface may sample at all: the switch, a phone that supports it,
 * and a backdrop that has been recorded. The one place that rule is written, so the
 * surface and its test cannot drift apart.
 */
internal fun glassShouldSample(enabled: Boolean, supported: Boolean, backdropReady: Boolean): Boolean =
    enabled && supported && backdropReady

/**
 * Where a [liquidGlass] surface composed under it also records the glass it
 * draws — the sampled, blurred and tinted backdrop, without its rim or shadow —
 * so a lens above it can refract that surface rather than the page behind it.
 * The tab bar's travelling selection pill is the one reader; see
 * [khaled.hassan.tune13.ui.components.floatingtabbar.GlassSelectionPill].
 */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }

/**
 * The backdrop blur pipeline requires [android.graphics.RenderEffect] on a
 * [android.graphics.RenderNode], available from Android 12 (API 31).
 */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/**
 * The lens geometry, from Echo's GlassEffectConfig().
 *
 * These are the parts of the effect that stay put. What the glass looks like
 * is the listener's, in AppSettings: [AppSettings.glassSaturation],
 * [AppSettings.glassBlur] and [AppSettings.glassTransparency].
 */
private const val LENS_HEIGHT = 0.5f
private const val LENS_AMOUNT = 0.5f
private const val LENS_MAX_DP = 48f

/**
 * Resolution fraction the glass surface records and processes its backdrop at.
 *
 * A third, which is what Echo's `glassResolutionScale` comes to at this blur
 * radius. It was briefly raised to a half while the sharp-text bug was being
 * chased — wrongly, as it turned out: the cause was a transparent backdrop, not
 * the resample (see MainActivity's `paintBackdrop`). A third is nine times fewer
 * pixels than full resolution through the colour matrix, the blur and the lens
 * shader, on as many as six surfaces at once in the middle of a fold, and the
 * blur is what hides the upscale.
 */
private const val GLASS_RESOLUTION_SCALE = 0.33f

/**
 * The resolution under [AppSettings.glassPerformance], and how much heavier the
 * frost is than the glass it stands in for.
 *
 * With no lens to bend what is behind it, the frost alone has to break up a
 * page's text, so it takes twice the listener's blur radius: the shipped 8dp
 * glass frosts at the 16dp it always did. That wider blur also hides a smaller
 * recording, which takes the surface from about 11% of its pixels to about 6%.
 */
private const val FROST_RESOLUTION_SCALE = 0.25f
private const val FROST_BLUR_MULTIPLIER = 2f

/**
 * The alpha of the glass's theme tint at [transparency]: what the transparency
 * leaves behind, so 0 draws the surface solid and 1 leaves only the blur, the
 * lens and the rim. Melo's glass fill is computed the same way, from its own
 * transparency setting.
 */
private fun glassTintAlpha(transparency: Float): Float = (1f - transparency).coerceIn(0f, 1f)

/**
 * The hairline along a bar's edge, and what stands in for the glass rim
 * wherever the glass itself is not drawn.
 *
 * A surface filled with the theme's own `surface` colour has no edge of its own
 * against a dark page — it is the same near-black the page is. The glass gets
 * its edge from [Highlight], and this is that edge for everything that does not.
 */
internal val GLASS_EDGE_WIDTH = 0.5.dp
internal val GLASS_EDGE_COLOR = Color.White.copy(alpha = 0.10f)

/**
 * Icon and label colour for content sitting on a glass surface.
 *
 * Glass shows whatever is behind it rather than the theme's surface colour, so
 * the usual onSurface greys have nothing dependable to sit against. Pure black
 * or white off the theme's luminance is the only tint that holds against
 * arbitrary artwork, and it is what Echo's own glass nav bar uses.
 */
@Composable
fun glassContentColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White

/**
 * Selected-tab indicator colour for a glass surface: white in both themes.
 *
 * In light theme that is the inverse of [glassContentColor], a bright lift
 * behind a dark glyph. In dark theme it is a faint white lift over the bar's
 * dark glass rather than a black scrim pressed into it — the selected tab is
 * raised out of the bar, as on iOS, not sunk.
 */
@Composable
fun glassIndicatorColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color.White.copy(alpha = 0.5f)
    } else {
        Color.White.copy(alpha = DARK_INDICATOR_OPACITY)
    }

/** The selected tab's pill in dark theme, a step whiter than the bar. */
private const val DARK_INDICATOR_OPACITY = 0.14f

/**
 * A lightweight visual match for liquid glass over a stable background.
 *
 * This keeps the same translucent tint, directional highlight and hairline as
 * [liquidGlass], but intentionally performs no backdrop capture, blur, lens
 * refraction or shadow rendering. When Liquid Glass is disabled or unsupported,
 * [fallbackColor] preserves the control's existing filled appearance.
 */
@Composable
fun Modifier.lightweightLiquidGlass(
    shape: CornerBasedShape,
    fallbackColor: Color,
): Modifier {
    val useGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val glassTransparency by AppSettings.glassTransparency.collectAsStateWithLifecycle()
    val glassTint = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    val shapeProvider = ShapeProvider { shape }

    return clip(shape)
        .background(
            color = if (useGlass) glassTint.copy(alpha = glassTintAlpha(glassTransparency)) else fallbackColor,
            shape = shape,
        )
        .then(
            if (useGlass) {
                HighlightElement(
                    shapeProvider = shapeProvider,
                    highlight = { Highlight.Default },
                )
            } else {
                Modifier
            },
        )
        .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
}

/**
 * Just the rim of liquid glass — the directional [Highlight] that catches the
 * light along a glass edge — for a control that keeps its own fill.
 *
 * Over a flat, stable page the blur and lens of [liquidGlass] would sample a
 * single colour and change nothing a reader could see; the rim is the part
 * that reads as glass. No backdrop capture, so it costs a stroke. Nothing at
 * all while Liquid Glass is off or unsupported.
 */
@Composable
fun Modifier.liquidGlassRim(shape: CornerBasedShape): Modifier {
    if (!LocalLiquidGlassEnabled.current || !isGlassSupported()) return this
    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    return then(
        HighlightElement(
            shapeProvider = shapeProvider,
            highlight = { Highlight.Default },
        ),
    )
}

/**
 * Renders this composable as a liquid glass surface sampling [LocalAppBackdrop]:
 * vibrancy, blur and lens refraction, then a theme-adaptive surface tint (light
 * glass on light theme, dark on dark). Returns the receiver unchanged on devices
 * without RenderEffect support — callers should still gate on [isGlassSupported]
 * to fall back to the regular Haze treatment there.
 *
 * Under "reduce dynamic blur" the surface is filled solid instead, which is what
 * that setting promises everywhere else in the app. It is checked here rather
 * than at each call site so there is one answer to it: [MainActivity] also stops
 * recording the backdrop layer when it is on, and a surface that still tried to
 * sample would be sampling a layer nothing is drawing into.
 *
 * Under [AppSettings.glassPerformance] the lens goes and the blur frosts instead,
 * for phones that can't spare the refraction shader. The vibrancy, tint, rim and
 * shadow are the same either way.
 *
 * The vibrancy, the blur and the tint are the listener's three glass sliders,
 * ported from Melo's glass options: [AppSettings.glassSaturation] feeds the
 * colour controls, [AppSettings.glassBlur] the blur radius (doubled for the
 * frost), and [AppSettings.glassTransparency] the tint's alpha. Their defaults
 * are the fixed values this file shipped with, so a listener who leaves them
 * alone sees the glass exactly as before.
 *
 * [shape] is restricted to [CornerBasedShape] because the backdrop's lens effect
 * throws for any other shape type.
 */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    /** Drawn over the glass in place of the theme's default tint, when set. */
    surfaceTint: Color? = null,
): Modifier {
    if (!isGlassSupported()) return this
    // The switch, and the start guard. With Liquid Glass off nothing records the
    // backdrop this surface samples; and for the first frames after it is switched
    // on, the recording has not happened yet either. Either way the sample is
    // empty and all that survives is the theme tint at the transparency alpha - a
    // pane the page reads straight through. Both draw the solid surface the
    // reduce-blur branch draws, which is what a bar with no glass has always been
    // meant to look like.
    //
    // And a surface that has not been measured yet is not sampled either. The blur
    // and the lens are a RenderEffect on this node's own RenderNode, and one built
    // for a node with no size - the first composition pass, before layout - is the
    // shape of a native abort in HWUI rather than an exception we could catch. The
    // recognition sheet, which is the only modal surface that samples the live
    // layer, died that way every time it opened on 1.23.12 to 1.23.17. The
    // fallback is drawn for that one frame instead, and nothing about the surface
    // looks different a frame later.
    var measured by remember { mutableStateOf(false) }
    val sizing = this.onSizeChanged { measured = it.width > 0 && it.height > 0 }
    val backdropReady by glassBackdropReady.collectAsStateWithLifecycle()
    if (!measured ||
        !glassShouldSample(LocalLiquidGlassEnabled.current, isGlassSupported(), backdropReady)
    ) {
        return sizing.background(MaterialTheme.colorScheme.surface, shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
    }
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    if (reduceDynamicBlur) {
        return sizing.background(MaterialTheme.colorScheme.surface, shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
    }
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val glassTransparency by AppSettings.glassTransparency.collectAsStateWithLifecycle()
    val glassBlur by AppSettings.glassBlur.collectAsStateWithLifecycle()
    val glassSaturation by AppSettings.glassSaturation.collectAsStateWithLifecycle()
    val backdrop = LocalAppBackdrop.current
    val exportedBackdrop = LocalGlassExport.current
    val density = LocalDensity.current
    val resolutionScale = if (glassPerformance) FROST_RESOLUTION_SCALE else GLASS_RESOLUTION_SCALE
    val blurRadiusDp = if (glassPerformance) glassBlur * FROST_BLUR_MULTIPLIER else glassBlur
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * resolutionScale
    val lensHeightPx = with(density) { (LENS_HEIGHT * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val lensAmountPx = with(density) { (LENS_AMOUNT * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val themeTint = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    val surfaceTintColor = surfaceTint ?: themeTint.copy(alpha = glassTintAlpha(glassTransparency))

    return sizing.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = glassSaturation)
            blur(blurPx)
            if (!glassPerformance && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = true,
                    chromaticAberration = true,
                )
            }
        },
        highlight = { Highlight.Default },
        shadow = { Shadow.Default },
        onDrawSurface = {
            drawRect(color = surfaceTintColor, size = size)
        },
        exportedBackdrop = exportedBackdrop,
        backdropScale = resolutionScale,
    )
}
