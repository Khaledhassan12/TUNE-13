/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.luck

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import khaled.hassan.tune13.ui.components.luckTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The card taking the colour of what it is showing.
 *
 * The three things the tint must not cost: the page behind the card, the words
 * on it, and the neutral card of a pick with no artwork.
 */
class LuckTintTest {

    // The dark theme the card is drawn in, and the page behind the reveal once
    // its own scrim is down: the card's words are the theme's, not colours of
    // its own, so this is the glass they have to stay readable on.
    private val surface = Color(0xFF0D0D0F)
    private val onSurface = Color.White
    private val onSurfaceVariant = Color(0xFF8E8E93)
    private val darkPage = Color(0xFF090909)

    // The glass's own numbers, mirrored from LuckCard.kt and pinned there by
    // theGlassLetsThePageThroughExactlyAsBefore: a share of the slab is worth
    // the frost's alpha times that share, which is why 0.24 of the slab reads as
    // about a sixth of the cover's colour in the finished card.
    private val share = 0.24f
    private val frostAlpha = 0.62f

    // A Color stores its sRGB channels as eight bits each, so every card this
    // file builds is a whole number of 255ths and the difference of two of them
    // can be a step out. Anything compared across two colours is compared to
    // within one step, which is the finest this type can say.
    private val step = 1f / 255f

    @Test
    fun aPickWithNoArtworkStaysNeutral() {
        val tint = luckTint(accent = Color(0xFFFF0000), surface = surface, hasArtwork = false)
        assertEquals(Color.Transparent, tint)
        val card = tintedCard(darkPage, tint)
        assertEquals(tintedCard(darkPage, Color.Transparent), card)
    }

    @Test
    fun theColourCostsTheWordsNothingTheyCannotPay() {
        // The palette's brightest possible accents, the ones that would take a
        // pale sleeve furthest from the card's own surface.
        val accents = listOf(
            Color(0xFFF7C56B), // warm
            Color(0xFF8ED0FF), // cold
            Color(0xFFFF9AA2), // pink
            Color(0xFFC9A7FF), // violet
            Color(0xFFFFFFFF), // white, the worst case
        )
        for (accent in accents) {
            val tint = luckTint(accent, surface, hasArtwork = true)
            val card = tintedCard(darkPage, tint)
            val title = contrastOf(card, onSurface)
            val artist = contrastOf(card, onSurfaceVariant)
            assertTrue("title fell to $title over $accent", title >= 4.5f)
            assertTrue("artist fell to $artist over $accent", artist >= 4.5f)
        }
    }

    @Test
    fun aCoverStillGivesTheCardItsColour() {
        val warm = luckTint(Color(0xFFF7C56B), surface, hasArtwork = true)
        val plain = tintedCard(darkPage, Color.Transparent)
        val tinted = tintedCard(darkPage, warm)
        assertTrue("the card should be warmer than neutral", tinted.red > plain.red)
        assertTrue("and should not have taken the page over", tinted.red < 0.20f)
    }

    @Test
    fun thePageShowsThroughExactlyAsMuchAsBefore() {
        // The tint moves the glass's colour, never how much of the page it lets
        // through: the slab is what the tint is mixed into, and the page is
        // seen through the frost's alpha either way. Over a white page and a
        // black one the finished card differs by that transparency and nothing
        // else, whatever colour the tint is.
        val through = 1f - frostAlpha
        for (tint in listOf(Color.Transparent, Color(0xFFBE9856), Color(0xFF74A7CD))) {
            val overWhite = tintedCard(Color.White, tint)
            val overBlack = tintedCard(Color.Black, tint)
            assertEquals(through, overWhite.red - overBlack.red, step)
            assertEquals(through, overWhite.blue - overBlack.blue, step)
        }
    }

    @Test
    fun theCeremonyTintsTheSettledCard() {
        val source = File(
            "src/main/java/khaled/hassan/tune13/ui/components/LuckReveal.kt",
        ).readText()
        assertTrue("the card should take the artwork's colour", source.contains("luckTint("))
        assertTrue("the colour should arrive over the settle", source.contains("tintMix"))
        assertTrue(
            "and it should be handed to the glass, not laid over it",
            source.contains("tint = tint") && source.contains("tintMix = tintMixFraction"),
        )
    }

    @Test
    fun theGlassLetsThePageThroughExactlyAsBefore() {
        // The frost's own numbers, pinned: the colour is mixed into the slab, so
        // if either alpha ever moves, the card has been made less see-through to
        // show a colour, which is the one thing it must not do.
        val glass = File(
            "../sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/LuckCard.kt",
        ).readText()
        assertTrue(
            "the frost slab is still 0.62 over the blur",
            glass.contains("private const val LUCK_FROST_ALPHA = 0.62f"),
        )
        assertTrue(
            "and the fill under it is still 0.72",
            glass.contains("private const val LUCK_PLAIN_FILL_ALPHA = 0.72f"),
        )
    }

    /**
     * The card as it ends up over [page], modelled the way [LuckCard] draws it:
     * the slab is [surface] moved [share] of the way to [tint] by the same
     * [lerp] the glass uses (Oklab, not channel by channel), and the page is
     * composited under it at the frost's own alpha.
     *
     * Both of those numbers belong to the glass, not to the tint: the tint
     * changes the slab's colour and never adds a layer, so the share of the
     * page that shows through is [frostAlpha]'s alone.
     */
    private fun tintedCard(page: Color, tint: Color): Color {
        val slab = if (tint.alpha == 0f) surface else lerp(surface, tint.copy(alpha = 1f), share)
        return Color(
            red = page.red + (slab.red - page.red) * frostAlpha,
            green = page.green + (slab.green - page.green) * frostAlpha,
            blue = page.blue + (slab.blue - page.blue) * frostAlpha,
            alpha = 1f,
        )
    }

    /**
     * How far apart two colours are in brightness, the way the accessibility
     * rules measure it: 1 is black on black, 21 is black on white.
     */
    private fun contrastOf(a: Color, b: Color): Float {
        val la = luminanceOf(a)
        val lb = luminanceOf(b)
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    /** Relative luminance, sRGB and linearised, as WCAG defines it. */
    private fun luminanceOf(color: Color): Float {
        fun channel(c: Float): Float =
            if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

        return 0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)
    }
}
