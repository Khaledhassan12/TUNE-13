package khaled.hassan.tune13.ui.tv.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One showing of the pairing address, and what a request has to prove before any
 * route of [TvAuthServer] sees it.
 *
 * The code is part of the address on the TV, so only somebody who can see the
 * screen has it. It works for [LIFETIME_MS], takes one sign-in, and dies with
 * the server.
 */
class TvPairingSession(
    /** `ip:port`, exactly as the TV shows it. */
    private val authority: String,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    private val code = newCode()
    private val openedAt = nanoTime()
    private val spent = AtomicBoolean(false)

    val url = "http://$authority/p/$code/"

    /** Ends the session, and says whether this call was the one that did. */
    fun claim(): Boolean = spent.compareAndSet(false, true)

    fun admit(method: String, path: String, host: String?, origin: String?): Admission {
        // A name other than the TV's own address is DNS rebinding.
        if (host != authority) return Admission.Refused(FORBIDDEN)
        // Browsers name the page a request came from; only ours may.
        if (origin != null && origin != "http://$authority") return Admission.Refused(FORBIDDEN)

        val segments = path.removePrefix("/").split("/", limit = 3)
        if (segments.size < 2 || segments[0] != "p" || !matches(segments[1])) {
            return Admission.Refused(FORBIDDEN)
        }
        val expired = nanoTime() - openedAt >= TimeUnit.MILLISECONDS.toNanos(LIFETIME_MS)
        if (expired || spent.get()) return Admission.Refused(FORBIDDEN)

        // The pages link to each other relatively, which needs the slash.
        if (segments.size == 2) return Admission.Redirect("/p/$code/")

        val route = "/" + segments[2]
        if (route in POST_ONLY && method != "POST") return Admission.Refused(METHOD_NOT_ALLOWED)
        return Admission.Route(route)
    }

    /** Case is ignored because phone keyboards like to capitalise. */
    private fun matches(candidate: String): Boolean =
        MessageDigest.isEqual(candidate.lowercase().toByteArray(), code.toByteArray())

    sealed interface Admission {
        data class Route(val path: String) : Admission
        data class Redirect(val location: String) : Admission
        data class Refused(val status: String) : Admission
    }

    companion object {
        const val LIFETIME_MS = 10 * 60 * 1000L

        private const val FORBIDDEN = "403 Forbidden"
        private const val METHOD_NOT_ALLOWED = "405 Method Not Allowed"
        private val POST_ONLY = setOf("/submit", "/api/action", "/api/play")

        // No 0/o or 1/i/l: the code may be typed by hand from across a room.
        // Eight of these keep the whole address short enough for the QR code.
        private const val ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"
        private const val CODE_LENGTH = 8

        private fun newCode(): String {
            val random = SecureRandom()
            return String(CharArray(CODE_LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        }
    }
}
