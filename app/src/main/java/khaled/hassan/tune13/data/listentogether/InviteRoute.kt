package khaled.hassan.tune13.data.listentogether

/**
 * Where an invite has to go before its party can be put on screen.
 *
 * One decision, taken in one place, because an invite now arrives by more than
 * one road — a tapped link, six characters typed, and two phones held together
 * — and every one of them has to end up doing the same three things: ask before
 * pointing this device at somebody else's server, refuse to look up the party
 * this device is already in, and otherwise go and look the party up.
 *
 * Splitting it out of the screen is not tidiness. The interesting cases are the
 * two that never reach the network, and this way they are decided by a function
 * that can be tested without a phone in hand.
 */
sealed interface InviteRoute {

    /** Look the party up on [server], or on the server this device uses when null. */
    data class Preview(val code: String, val server: String?) : InviteRoute

    /**
     * The invite lives on a server this device is not on, so the listener is
     * asked first. A blank [server] means "back to the built-in one".
     */
    data class AskAboutServer(val code: String, val server: String) : InviteRoute

    /** This device is already in that party. */
    data object AlreadyIn : InviteRoute
}

/**
 * [inviteServer] is the server named on the invite itself, if it named one;
 * [activeServer] is where this device's party lives right now (or would);
 * [customServer] is the address somebody typed into the settings page, blank
 * when they never have.
 *
 * The order of the tests is the order the questions have to be asked in. A
 * server switch comes first because it is consent to talk to a different
 * machine at all, and a party already joined comes last because the answer only
 * matters once this device is talking to the right server.
 */
fun routeForInvite(
    code: String,
    inviteServer: String?,
    activeServer: String,
    customServer: String,
    currentPartyCode: String?,
): InviteRoute {
    val target = inviteServer?.trim()?.trimEnd('/')
    return when {
        !target.isNullOrBlank() && !target.equals(activeServer, ignoreCase = true) ->
            InviteRoute.AskAboutServer(code, target)

        target.isNullOrBlank() && customServer.isNotBlank() ->
            InviteRoute.AskAboutServer(code, "")

        currentPartyCode.equals(code, ignoreCase = true) ->
            InviteRoute.AlreadyIn

        else -> InviteRoute.Preview(code, target)
    }
}
