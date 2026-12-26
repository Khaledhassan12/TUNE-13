package khaled.hassan.tune13.luck

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The card on Home carries the feature's two actions.
 *
 * 1.18.3 stopped Home showing the pick, to keep the ceremony's answer behind
 * the tap. The two pills were drawn inside the face that showed the pick, so
 * they left with it and the card kept only its mark: the controls were lost to
 * a change that was only ever about the song. The mark is the face now, and the
 * actions belong on it.
 */
class LuckCardFaceTest {

    private val card = File(
        "../sharedUi/src/jvmSharedMain/kotlin/khaled/hassan/tune13/ui/screens/LuckCard.kt",
    ).readText()

    private val markFace = card
        .substringAfter("private fun LuckInvitation(")
        .substringBefore("private fun LuckMark(")

    @Test
    fun theMarkFaceCarriesPlayAndAnother() {
        assertTrue(
            "the mark face should carry play: $markFace",
            markFace.contains("LuckPlayButton(stringResource(Res.string.luck_play), onOpen)"),
        )
        assertTrue(
            "and another beside it: $markFace",
            markFace.contains("LuckAnotherButton(onOpen)"),
        )
    }

    @Test
    fun bothActionsStillOpenTheCeremony() {
        // Nothing is revealed on Home, so both pills lead into the ceremony and
        // only diverge on the card it lands on. Neither may play a pick of its
        // own from here: the pick does not exist until the draw behind the tap.
        assertFalse("play must not skip the ceremony: $markFace", markFace.contains("onPlay"))
        assertFalse("another must not deal on Home: $markFace", markFace.contains("onAnother"))
    }

    @Test
    fun theMarkFaceStillHoldsNoPick() {
        val parameters = card.substringAfter("fun LuckCard(").substringBefore(") {")
        assertFalse(
            "the card on Home must not be handed a pick to show: $parameters",
            parameters.contains("pick"),
        )
    }
}
