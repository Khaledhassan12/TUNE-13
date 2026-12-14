package khaled.hassan.tune13.auth

import khaled.hassan.tune13.data.model.Account
import khaled.hassan.tune13.data.model.AccountChannel

/**
 * A session lifted out of the in-app browser and checked against the API, with
 * nothing written down yet.
 *
 * The page can only ever say which identity it is currently showing; which
 * channel to keep is the listener's to say. This is what the confirmation
 * screen is handed to ask them with: the login that was captured, the channels
 * it can act as, and the one the page had selected when it was read.
 */
data class SignInCandidate(
    val accountId: String,
    val cookie: String,
    val account: Account,
    val channels: List<AccountChannel>,
    /** [AccountChannel.key] of the channel the page was showing. */
    val selectedKey: String,
    /** `SESSION_INDEX` — which Google login in the cookie jar. */
    val authUser: String?,
)
