/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.ui.components

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The colour the luck card settles into.
 *
 * The artwork's accent is the right hue and the wrong brightness: the palette
 * lifts it to 0.62-0.78 lightness on a dark theme so it can be read *as text on
 * a page*, and the card's own words are white. Mixed into the glass unchanged,
 * a pale sleeve's accent would take the card up to where the artist line, which
 * is only 6:1 on the neutral glass, no longer clears its contrast. So the accent
 * is pulled back toward the card's surface until it cannot lift the glass more
 * than [LUCK_TINT_MAX_LIFT], which keeps the hue (the card is still that
 * record's colour) and keeps the words legible.
 *
 * A pick with no artwork has no colour of its own, and invents none: it returns
 * a transparent tint, and the card stays the neutral glass it has always been.
 */
internal fun luckTint(accent: Color, surface: Color, hasArtwork: Boolean): Color {
    if (!hasArtwork) return Color.Transparent
    val lift = luminanceOf(accent) - luminanceOf(surface)
    if (lift <= LUCK_TINT_MAX_LIFT) return accent
    return mix(accent, surface, 1f - LUCK_TINT_MAX_LIFT / lift)
}

/** Relative luminance, sRGB and linearised, as WCAG defines it. */
private fun luminanceOf(color: Color): Float {
    fun channel(c: Float): Float =
        if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    return 0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)
}

/** [from] moved [t] of the way to [to], channel by channel. */
private fun mix(from: Color, to: Color, t: Float): Color = Color(
    red = from.red + (to.red - from.red) * t,
    green = from.green + (to.green - from.green) * t,
    blue = from.blue + (to.blue - from.blue) * t,
    alpha = from.alpha + (to.alpha - from.alpha) * t,
)

/** How much brighter than the card's own surface the tint may take it. */
private const val LUCK_TINT_MAX_LIFT = 0.45f
