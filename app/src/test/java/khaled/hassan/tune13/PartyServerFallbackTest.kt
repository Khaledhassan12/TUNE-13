package khaled.hassan.tune13

import khaled.hassan.tune13.data.listentogether.ListenTogether
import khaled.hassan.tune13.data.listentogether.ProbeResult
import khaled.hassan.tune13.data.listentogether.ServerConnectionState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The address this device stays pointed at when a probe fails.
 *
 * Every control on the Listen Together page is gated on there being an address
 * at all - `hasServer`, i.e. the effective server is not blank. On a build with
 * no built-in default, which is what a repository without the
 * LISTEN_TOGETHER_SERVER secret compiles, a single failed probe used to blank
 * the only address the device had: the page then disabled Create a party, Join
 * existing and Tap to join, and said nothing about why. Leaving the page and
 * opening it again probed once more and brought them back, which is what made
 * it look like a redraw bug rather than a lost address.
 *
 * The failure is in [ListenTogether.resolveServerConnection], so it is checked
 * there rather than through the screen: the screen reads the same value, and
 * nothing in the answer needs a device.
 */
class PartyServerFallbackTest {

    private val custom = "https://party.example.com"
    private val builtIn = "https://default.example.com"

    private fun offline() = ProbeResult(isOnline = false)
    private fun online(ms: Long) = ProbeResult(isOnline = true, latencyMs = ms)

    @Test
    fun `a custom server that stops answering is still this device's address`() = runBlocking {
        val (effective, state) = ListenTogether.resolveServerConnection(
            customServer = custom,
            defaultServer = "",
            probeCustom = { offline() },
            probeDefault = { offline() },
        )

        assertEquals("the address the device was pointed at", custom, effective)
        assertTrue("the page is gated on this being non-blank", effective.isNotBlank())
        assertEquals(ServerConnectionState.Offline, state)
    }

    @Test
    fun `a build with a built-in default still falls back to it`() = runBlocking {
        val (effective, state) = ListenTogether.resolveServerConnection(
            customServer = custom,
            defaultServer = builtIn,
            probeCustom = { offline() },
            probeDefault = { online(42) },
        )

        assertEquals(builtIn, effective)
        assertTrue(state is ServerConnectionState.CustomFallback)
    }

    @Test
    fun `a custom server that answers is the address`() = runBlocking {
        val (effective, state) = ListenTogether.resolveServerConnection(
            customServer = custom,
            defaultServer = "",
            probeCustom = { online(91) },
            probeDefault = { offline() },
        )

        assertEquals(custom, effective)
        assertTrue(state is ServerConnectionState.CustomOnline)
    }

    @Test
    fun `a build with no address anywhere is the only blank case`() = runBlocking {
        val (effective, _) = ListenTogether.resolveServerConnection(
            customServer = "",
            defaultServer = "",
            probeCustom = { offline() },
            probeDefault = { offline() },
        )

        assertTrue("nothing is configured, so there is nothing to keep", effective.isBlank())
    }
}
