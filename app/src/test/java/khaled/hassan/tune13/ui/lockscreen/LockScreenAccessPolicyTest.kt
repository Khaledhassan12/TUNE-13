package khaled.hassan.tune13.ui.lockscreen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The lock screen player's permission decision, away from the device.
 *
 * It has to hold two separate things at once: Android's "Display over other
 * apps", which every ROM has, and MIUI's own two switches, which only MIUI
 * has and which are off for every app until someone turns them on. A wrong
 * answer here is either a switch in Settings that can never be turned on, or a
 * player that is silently refused a start from the background.
 */
class LockScreenAccessPolicyTest {

    @Test
    fun withoutTheOverlayGrantNothingElseHelps() {
        // Android refuses the background start whatever MIUI thinks.
        assertFalse(granted(canDrawOverlays = false, isMiui = false, showOnLock = true, backgroundStart = true))
        assertFalse(granted(canDrawOverlays = false, isMiui = true, showOnLock = true, backgroundStart = true))
        assertFalse(granted(canDrawOverlays = false, isMiui = true, showOnLock = false, backgroundStart = false))
    }

    @Test
    fun anyOtherRomNeedsOnlyTheOverlayGrant() {
        assertTrue(granted(canDrawOverlays = true, isMiui = false, showOnLock = false, backgroundStart = false))
        assertTrue(granted(canDrawOverlays = true, isMiui = false, showOnLock = true, backgroundStart = true))
    }

    @Test
    fun miuiNeedsItsOwnTwoSwitchesAsWell() {
        assertTrue(granted(canDrawOverlays = true, isMiui = true, showOnLock = true, backgroundStart = true))
        // Either one alone is not enough: show-on-lock without the background
        // start leaves the service unable to open the player at screen-off.
        assertFalse(granted(canDrawOverlays = true, isMiui = true, showOnLock = true, backgroundStart = false))
        assertFalse(granted(canDrawOverlays = true, isMiui = true, showOnLock = false, backgroundStart = true))
        assertFalse(granted(canDrawOverlays = true, isMiui = true, showOnLock = false, backgroundStart = false))
    }
}
