/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.luck

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pick belongs to the reveal, and to nowhere else.
 *
 * Three things hold that up, and all three are wiring rather than arithmetic —
 * the card on Home is given no pick, "another" draws without leaving the
 * reveal, and a pick arriving while the card is already up is dealt again
 * instead of being put through a second ceremony. Each is checked where it is
 * written, because the module has no Compose test harness to drive the screens
 * themselves.
 */
class LuckRevealFlowTest {

    private fun source(path: String) = File(path).readText()

    private val card =
        source("../sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/LuckCard.kt")
    private val reveal = source("src/main/java/khaled/hassan/tune13/ui/components/LuckReveal.kt")
    private val controller =
        source("src/main/java/khaled/hassan/tune13/ui/components/LuckCardController.kt")

    @Test
    fun theCardOnHomeCannotShowThePick() {
        val parameters = card.substringAfter("fun LuckCard(").substringBefore(") {")
        assertFalse(
            "the card on Home must not be handed a pick to show: $parameters",
            parameters.contains("pick"),
        )
        assertFalse(
            "and must not keep a face that draws one",
            card.contains("fun LuckPicked("),
        )
    }

    @Test
    fun anotherStaysOnTheRevealSurface() {
        val action = reveal.substringAfter("onAnother = {").substringBefore("},")
        assertTrue("another should draw where it is: $action", action.contains("controller.another()"))
        assertFalse(
            "and must not close the reveal to draw again on Home: $action",
            action.contains("close()"),
        )
    }

    @Test
    fun aSecondPickIsDealtRatherThanCereMonied() {
        assertTrue(
            "a pick after the first takes the deal path",
            reveal.contains("if (dealt) {"),
        )
        assertTrue("the deal replays", reveal.contains("assemble.snapTo(0f)"))
        assertTrue("and so does the colour", reveal.contains("tintMix.snapTo(0f)"))
    }

    @Test
    fun everyTapDrawsAFreshPick() {
        // The card shows nothing, so there is no "today's pick" left to keep
        // back: each tap draws, and the deck holds back everything it has
        // already offered, so two taps cannot give the same song twice.
        val open = controller.substringAfter("fun open() {").substringBefore("\n    }")
        assertTrue("a tap draws: $open", open.contains("drawOnce()"))
        assertTrue(
            "and only a pick to show opens the ceremony: $open",
            open.contains("revealing = deck.pick.value != null"),
        )
    }
}
