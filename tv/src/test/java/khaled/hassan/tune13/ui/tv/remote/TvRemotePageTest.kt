package khaled.hassan.tune13.ui.tv.remote

import khaled.hassan.tune13.ui.tv.auth.TvAuthServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The remote page's press states, as the browser reads them.
 *
 * A press state written as a nested `active { ... }` is not a selector: the browser drops the
 * rule and the button never reacts to a thumb, which is what the phone's remote had on its
 * transport buttons, and the D-pad buttons had no press state at all. These are the two rules
 * that fix it, checked on the page the TV actually serves.
 */
class TvRemotePageTest {

    private val page: String = TvAuthServer.getRemoteControlHtml()

    @Test
    fun theTransportButtonsAnswerAPress() {
        assertTrue("the transport buttons have no press state", page.contains(".btn:active"))
    }

    @Test
    fun theDpadAnswersAPressToo() {
        assertTrue("the D-pad buttons have no press state", page.contains(".dpad-btn:active"))
    }

    @Test
    fun noPressStateIsLeftAsANestedRule() {
        // `active {` inside a rule is what the browser throws away.
        assertFalse(
            "a press state is still written as a nested rule, which the browser drops",
            Regex("""(^|[\s;{])active\s*\{""").containsMatchIn(page),
        )
    }
}
