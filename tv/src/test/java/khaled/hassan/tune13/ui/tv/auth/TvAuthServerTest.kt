package khaled.hassan.tune13.ui.tv.auth

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The TV's pairing server answers on the local network, so being able to reach
 * it says nothing about who is asking: a home, an office and a cafe are all the
 * same network to it. Every route it serves either drives playback, reads what
 * is playing, searches with the TV's own signed-in account, or hands the TV a
 * YouTube session - so all of them have to be behind the code the TV shows.
 *
 * What this fails on before the fix: the server had no pairing step at all, so
 * each request below answered 200 and the play/pause callback fired for a
 * request that carried no code. That is the whole point of the suite - the
 * assertions are about what a stranger can make the TV do, not about status
 * codes for their own sake.
 *
 * The server binds a real port and is spoken to over HTTP, because the thing
 * under test is the request handling itself; a fake of it would test the fake.
 */
class TvAuthServerTest {

    private var endpoint: TvAuthServer.Endpoint? = null
    private var playPauseCalls = 0
    private var seekCalls = mutableListOf<Long>()
    private var playedSongs = mutableListOf<String>()
    private var keyActions = mutableListOf<String>()
    private var submittedCookie: String? = null

    @Before
    fun setUp() {
        playPauseCalls = 0
        seekCalls = mutableListOf()
        playedSongs = mutableListOf()
        keyActions = mutableListOf()
        submittedCookie = null
        TvAuthServer.onPlayPauseAction = { playPauseCalls++ }
        TvAuthServer.onSeekAction = { ms -> seekCalls.add(ms) }
        TvAuthServer.onPlaySongAction = { song -> playedSongs.add(song.videoId) }
        TvAuthServer.onKeyAction = { key -> keyActions.add(key) }
        endpoint = runBlocking {
            TvAuthServer.start { cookie -> submittedCookie = cookie }
        }
        // A machine with no address other than loopback cannot serve a phone at
        // all, so there is nothing to test there rather than a failure.
        assumeNotNull(endpoint)
    }

    @After
    fun tearDown() {
        TvAuthServer.stop()
        TvAuthServer.onPlayPauseAction = null
        TvAuthServer.onSeekAction = null
        TvAuthServer.onPlaySongAction = null
        TvAuthServer.onKeyAction = null
    }

    private data class Response(val status: Int, val body: String, val setCookie: String?)

    private fun call(
        path: String,
        method: String = "GET",
        body: String? = null,
        cookie: String? = null,
    ): Response {
        val endpoint = requireNotNull(endpoint)
        val connection = URL("http://127.0.0.1:${endpoint.port}$path").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            if (cookie != null) connection.setRequestProperty("Cookie", cookie)
            if (body != null) {
                val bytes = body.toByteArray()
                // A browser sends a form post with a Content-Length. Without this
                // the JDK's HttpURLConnection sends it chunked instead, which the
                // server does not read - it is a hand-rolled HTTP/1.1 server that
                // reads exactly what Content-Length says - so the two sides get
                // out of step and the next read fails on the socket.
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.outputStream.use { it.write(bytes) }
            }
            val status = try {
                connection.responseCode
            } catch (e: java.io.IOException) {
                // The message is the whole diagnosis when this fails, and Gradle's
                // compact failure line drops it, so it goes to a file as well -
                // written under the app module's reports, which the workflow
                // uploads as an artifact. A failure that says only "SocketException
                // at line 96" costs a CI round trip to diagnose, and this one has
                // cost three.
                recordDiagnostic("$method $path", e)
                throw AssertionError("$method $path failed: $e", e)
            }
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val setCookie = connection.headerFields.entries
                .firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
            return Response(status, text, setCookie)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * What a failed request looked like, in a file the CI artifact carries.
     *
     * The unit-test reports for this module are not uploaded, so the exception
     * message never reaches the job log - only its class and the line. This
     * writes the message, the request and the endpoint into the app module's
     * report directory, which the workflow does upload.
     */
    private fun recordDiagnostic(request: String, error: Throwable) {
        try {
            val dir = File("../app/build/reports/tests").apply { mkdirs() }
            File(dir, "tv-auth-server-diagnostics.log").appendText(
                "$request -> ${error::class.java.name}: ${error.message}\n" +
                    "  endpoint port=${endpoint?.port} code=${endpoint?.code}\n" +
                    error.stackTraceToString().lineSequence().take(6).joinToString("\n") + "\n\n",
            )
        } catch (_: Throwable) {
            // A diagnostic that cannot be written must not change the result.
        }
    }

    private fun cookieFrom(response: Response): String {
        val header = requireNotNull(response.setCookie) { "the pairing response set no cookie" }
        return header.substringBefore(";")
    }

    @Test
    fun `nothing is served before the TV is paired`() {
        assertEquals(401, call("/").status)
        assertEquals(401, call("/remote").status)
    }

    @Test
    fun `a stranger on the network cannot drive playback`() {
        assertEquals(401, call("/api/action?action=play_pause").status)
        assertEquals(401, call("/api/action?action=next").status)
        assertEquals(401, call("/api/action?action=seek&ms=90000").status)
        assertEquals(401, call("/api/action?action=key_select").status)
        assertEquals(0, playPauseCalls)
        assertEquals(emptyList<Long>(), seekCalls)
        assertEquals(emptyList<String>(), keyActions)
    }

    @Test
    fun `a stranger on the network cannot read what is playing`() {
        assertEquals(401, call("/api/status").status)
    }

    @Test
    fun `a stranger on the network cannot search with the TV's account`() {
        assertEquals(401, call("/api/search?q=anything").status)
        assertEquals(401, call("/api/play?videoId=dQw4w9WgXcQ").status)
        assertEquals(emptyList<String>(), playedSongs)
    }

    @Test
    fun `a stranger on the network cannot hand the TV a session`() {
        val response = call("/submit", method = "POST", body = "cookie=SAPISID%3Dplanted-by-someone-else")
        assertEquals(401, response.status)
        assertNull("the TV took a session from an unpaired device", submittedCookie)
    }

    @Test
    fun `the code on the TV pairs the phone and then everything answers`() {
        val endpoint = requireNotNull(endpoint)
        val paired = call("/pair", method = "POST", body = "code=${endpoint.code}")
        assertEquals(200, paired.status)
        val cookie = cookieFrom(paired)

        assertEquals(200, call("/api/status", cookie = cookie).status)
        assertEquals(200, call("/remote", cookie = cookie).status)

        assertEquals(200, call("/api/action?action=play_pause", method = "POST", cookie = cookie).status)
        assertEquals(1, playPauseCalls)

        assertEquals(200, call("/api/action?action=seek&ms=42000", method = "POST", cookie = cookie).status)
        assertEquals(listOf(42000L), seekCalls)

        val submitted = call("/submit", method = "POST", body = "cookie=SAPISID%3Dthe-owner", cookie = cookie)
        assertEquals(200, submitted.status)
        assertEquals("SAPISID=the-owner", submittedCookie)
    }

    @Test
    fun `the QR link carries the code, so scanning it pairs in one step`() {
        val endpoint = requireNotNull(endpoint)
        val response = call("/?k=${endpoint.code}")
        assertEquals(200, response.status)
        assertNotNull("the landing page did not hand the phone its pairing cookie", response.setCookie)
        assertEquals(200, call("/api/status", cookie = cookieFrom(response)).status)
    }

    @Test
    fun `a wrong code is refused, and ten of them stop the TV pairing at all`() {
        val endpoint = requireNotNull(endpoint)
        val wrong = if (endpoint.code == "000000") "111111" else "000000"

        repeat(10) {
            val response = call("/pair", method = "POST", body = "code=$wrong")
            assertEquals(401, response.status)
            assertNull("a wrong code handed out a cookie", response.setCookie)
        }

        // Even the right code is refused now: the TV has to be told to start
        // again, which is a person at the TV, not a script on the network.
        val afterLockout = call("/pair", method = "POST", body = "code=${endpoint.code}")
        assertEquals(401, afterLockout.status)
        assertNull(afterLockout.setCookie)
    }

    @Test
    fun `a paired phone cannot drive the TV with a GET`() {
        val endpoint = requireNotNull(endpoint)
        val cookie = cookieFrom(call("/pair", method = "POST", body = "code=${endpoint.code}"))

        // A GET changes nothing here: it is the one method a page somewhere else can make
        // a browser send without reading the answer, so it is refused even with the cookie.
        assertEquals(405, call("/api/action?action=play_pause", cookie = cookie).status)
        assertEquals(405, call("/api/play?videoId=dQw4w9WgXcQ", cookie = cookie).status)
        assertEquals(0, playPauseCalls)
        assertEquals(emptyList<String>(), playedSongs)
    }

    @Test
    fun `a request that names another host is refused`() {
        // DNS rebinding: a page on a hostile domain pointed at this address sends its own
        // name in Host, with its own cookies attached. The code is still required, but a
        // request naming a host this server does not answer on is not answered at all.
        val response = rawCall(
            "GET /api/status HTTP/1.1\r\nHost: rebind.example\r\nConnection: close\r\n\r\n",
        )
        assertTrue("a foreign Host was answered: $response", response.startsWith("HTTP/1.1 403"))
    }

    @Test
    fun `a request from another origin is refused`() {
        val endpoint = requireNotNull(endpoint)
        val cookie = cookieFrom(call("/pair", method = "POST", body = "code=${endpoint.code}"))
        // Written by hand: Origin is one of the headers a client may not set for itself.
        val response = rawCall(
            "POST /api/action?action=play_pause HTTP/1.1\r\n" +
                "Host: 127.0.0.1:${endpoint.port}\r\n" +
                "Origin: http://rebind.example\r\n" +
                "Cookie: $cookie\r\n" +
                "Content-Length: 0\r\n" +
                "Connection: close\r\n\r\n",
        )
        assertTrue("a foreign Origin was answered: $response", response.startsWith("HTTP/1.1 403"))
        assertEquals(0, playPauseCalls)
    }

    @Test
    fun `the same code answers every poll`() {
        val endpoint = requireNotNull(endpoint)
        val cookie = cookieFrom(call("/pair", method = "POST", body = "code=${endpoint.code}"))
        repeat(3) {
            assertEquals(200, call("/api/status", cookie = cookie).status)
        }
    }

    @Test
    fun `the search answers on the request's own thread`() {
        val endpoint = requireNotNull(endpoint)
        val cookie = cookieFrom(call("/pair", method = "POST", body = "code=${endpoint.code}"))
        // A blank query is answered without reaching the network, and it has to arrive
        // complete: a reply launched on another coroutine arrived after the socket closed.
        val response = call("/api/search?q=", cookie = cookie)
        assertEquals(200, response.status)
        assertEquals("[]", response.body.trim())
    }

    /** A request written by hand, for the headers a browser will not let a client set. */
    private fun rawCall(request: String): String {
        val endpoint = requireNotNull(endpoint)
        return java.net.Socket("127.0.0.1", endpoint.port).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().write(request.toByteArray())
            socket.getOutputStream().flush()
            socket.getInputStream().bufferedReader().use { it.readText() }
        }
    }
}
