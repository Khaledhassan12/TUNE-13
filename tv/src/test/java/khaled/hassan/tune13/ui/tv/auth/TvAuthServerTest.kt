package khaled.hassan.tune13.ui.tv.auth

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.net.Socket
import java.net.URI

/** The same rules over a real socket: what the server does with what [TvPairingSession] says. */
class TvAuthServerTest {

    private val received = mutableListOf<String>()

    @After
    fun stop() = TvAuthServer.stop()

    private fun open(): URI {
        val url = runBlocking { TvAuthServer.start { received += it } }
        // A machine with no network has no address to serve on.
        assumeNotNull(url)
        return URI(url!!)
    }

    private fun send(url: URI, method: String, path: String, body: String = ""): String =
        Socket(url.host, url.port).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().write(
                (
                    "$method $path HTTP/1.1\r\nHost: ${url.authority}\r\n" +
                        "Content-Length: ${body.length}\r\n\r\n$body"
                    ).toByteArray(),
            )
            socket.getInputStream().bufferedReader().readText()
        }

    private fun status(response: String) = response.lineSequence().first().split(" ")[1]

    @Test
    fun `a cookie is taken once, and only from somebody with the code`() {
        val url = open()

        assertEquals("403", status(send(url, "POST", "/submit", "cookie=stranger")))
        assertEquals("405", status(send(url, "GET", url.path + "submit?cookie=link")))
        val page = send(url, "GET", url.path)
        assertEquals("200", status(page))
        assertFalse(page.contains("Access-Control-Allow-Origin"))

        assertEquals("200", status(send(url, "POST", url.path + "submit", "cookie=mine")))
        assertEquals("403", status(send(url, "POST", url.path + "submit", "cookie=second")))

        assertEquals(listOf("mine"), received)
    }
}
