package khaled.hassan.tune13

import khaled.hassan.tune13.auth.signInHostOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The chip in the sign-in bar is only worth having if it is right about the
 * host, and the host it is wrong about is the one that matters: something
 * wearing Google's name.
 */
class SignInHostTest {

    @Test
    fun googleLoginPageReadsAsGoogle() {
        val host = signInHostOf("https://accounts.google.com/v3/signin/identifier?continue=https%3A%2F%2Fmusic.youtube.com%2F")
        assertEquals("accounts.google.com", host?.host)
        assertTrue(host!!.google)
        assertTrue(host.accountsPage)
    }

    @Test
    fun youtubeMusicIsGoogleButNotALoginPage() {
        val host = signInHostOf("https://music.youtube.com/")
        assertEquals("music.youtube.com", host?.host)
        assertTrue(host!!.google)
        assertFalse(host.accountsPage)
    }

    @Test
    fun theRedirectGoogleHandsTheSessionBackThroughIsGoogle() {
        val host = signInHostOf("https://accounts.youtube.com/accounts/SetSID?ssdc=1")
        assertTrue(host!!.google)
        assertFalse(host.accountsPage)
    }

    @Test
    fun aLookalikeIsNotGoogle() {
        val host = signInHostOf("https://accounts.google.com.evil.example/login")
        assertEquals("accounts.google.com.evil.example", host?.host)
        assertFalse(host!!.google)
        assertFalse(host.accountsPage)
    }

    @Test
    fun aDomainThatMerelyEndsInGoogleIsNotGoogle() {
        assertFalse(signInHostOf("https://notgoogle.com/")!!.google)
        assertFalse(signInHostOf("https://google.com.example/")!!.google)
    }

    @Test
    fun thePortIsNotPartOfTheName() {
        assertEquals("accounts.google.com", signInHostOf("https://accounts.google.com:443/x")?.host)
    }

    @Test
    fun theSchemeAndCaseAreNotEither() {
        val host = signInHostOf("HTTPS://ACCOUNTS.GOOGLE.COM/x")
        assertEquals("accounts.google.com", host?.host)
        assertTrue(host!!.google)
    }

    @Test
    fun aTrailingDotIsTheSameHost() {
        val host = signInHostOf("https://accounts.google.com./x")
        assertEquals("accounts.google.com", host?.host)
        assertTrue(host!!.google)
    }

    @Test
    fun credentialsInFrontOfTheHostDoNotHideIt() {
        assertEquals("accounts.google.com", signInHostOf("https://user:secret@accounts.google.com/x")?.host)
    }

    @Test
    fun aPageWithNoAddressHasNoHost() {
        assertNull(signInHostOf(null))
        assertNull(signInHostOf(""))
        assertNull(signInHostOf("about:blank"))
        assertNull(signInHostOf("data:text/html,hi"))
    }
}
