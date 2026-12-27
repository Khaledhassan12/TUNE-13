package khaled.hassan.tune13

import khaled.hassan.tune13.data.listentogether.InviteRoute
import khaled.hassan.tune13.data.listentogether.routeForInvite
import org.junit.Assert.assertEquals
import org.junit.Test

class InviteRouteTest {

    private val defaultServer = "https://bitchord-listen-together.onrender.com"

    @Test
    fun `an invite on the server this device uses is looked up`() {
        assertEquals(
            InviteRoute.Preview("ABC123", null),
            routeForInvite(
                code = "ABC123",
                inviteServer = null,
                activeServer = defaultServer,
                customServer = "",
                currentPartyCode = null,
            ),
        )
    }

    @Test
    fun `an invite naming another server asks first`() {
        assertEquals(
            InviteRoute.AskAboutServer("ABC123", "https://my-party.onrender.com"),
            routeForInvite(
                code = "ABC123",
                inviteServer = "https://my-party.onrender.com/",
                activeServer = defaultServer,
                customServer = "",
                currentPartyCode = null,
            ),
        )
    }

    @Test
    fun `a device pointed at its own server is not asked again`() {
        assertEquals(
            InviteRoute.Preview("ABC123", "https://my-party.onrender.com"),
            routeForInvite(
                code = "ABC123",
                inviteServer = "https://my-party.onrender.com",
                activeServer = "https://my-party.onrender.com",
                customServer = "",
                currentPartyCode = null,
            ),
        )
    }

    @Test
    fun `a typed custom server is confirmed before a bare invite is used`() {
        assertEquals(
            InviteRoute.AskAboutServer("ABC123", ""),
            routeForInvite(
                code = "ABC123",
                inviteServer = null,
                activeServer = defaultServer,
                customServer = "https://my-party.onrender.com",
                currentPartyCode = null,
            ),
        )
    }

    @Test
    fun `the party this device is already in is not looked up again`() {
        assertEquals(
            InviteRoute.AlreadyIn,
            routeForInvite(
                code = "abc123",
                inviteServer = null,
                activeServer = defaultServer,
                customServer = "",
                currentPartyCode = "ABC123",
            ),
        )
    }
}
