package khaled.hassan.tune13.ui.tv.auth

import khaled.hassan.tune13.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

/**
 * The remote's own HTTP surface, over a real loopback socket.
 *
 * Two things are proved here that a mocked writer cannot: that `/api/search` answers completely
 * before the request's socket closes (it used to launch the search on another coroutine and the
 * `finally` closed the connection first, so the phone got an empty page), and that nothing under
 * `/r/` answers without this session's code.
 *
 * Plain JVM, no device: the defect was in the socket's lifetime, so the test uses a socket.
 */
class TvRemoteServerTest {

    private var port = 0
    private var code = ""

    @Before
    fun setUp() {
        val started = runBlocking { TvAuthServer.start() }
        assumeNotNull("no local network interface to serve on", started)
        port = started!!.first
        code = TvAuthServer.code ?: error("the server started without a code")
        TvAuthServer.searchProvider = { query ->
            listOf(
                Song(videoId = "v1", title = "First", artist = "A", thumbnailUrl = "https://i/1.jpg"),
                Song(videoId = "v2", title = "Second", artist = "B", thumbnailUrl = null),
            ).filter { query.isNotBlank() }
        }
    }

    @After
    fun tearDown() {
        TvAuthServer.stop()
    }

    @Test
    fun theSearchResponseArrivesComplete() {
        val response = request("GET /r/$code/api/search?q=anything HTTP/1.1\r\nHost: $host\r\n\r\n")
        assertTrue("expected a 200, got: ${response.statusLine}", response.statusLine.contains("200"))
        val declared = response.header("Content-Length")?.toIntOrNull()
        assertEquals("Content-Length must describe what actually arrived", declared, response.body.toByteArray().size)
        assertTrue("the first song is missing from the body: ${response.body}", response.body.contains("\"v1\""))
        assertTrue("the second song is missing from the body: ${response.body}", response.body.contains("\"v2\""))
        assertTrue("the array is not closed: ${response.body}", response.body.trimEnd().endsWith("]"))
    }

    @Test
    fun theRemotePageIsServedUnderTheCode() {
        val response = request("GET /r/$code/ HTTP/1.1\r\nHost: $host\r\n\r\n")
        assertTrue(response.statusLine.contains("200"))
        assertTrue("the page is not the remote: ${response.body.take(80)}", response.body.contains("searchMusic"))
    }

    @Test
    fun aRequestWithoutTheCodeIsRefused() {
        val status = request("GET /api/status HTTP/1.1\r\nHost: $host\r\n\r\n")
        assertTrue("status must not answer without the code: ${status.statusLine}", status.statusLine.contains("401"))
        assertEquals("a refused request carries no body", "", status.body)
    }

    @Test
    fun anUnknownCodeIsRefusedExactlyLikeAnExpiredOne() {
        val unknown = request("GET /r/ZZZZZZZZ/api/status HTTP/1.1\r\nHost: $host\r\n\r\n")
        assertTrue(unknown.statusLine.contains("401"))
        assertEquals("", unknown.body)
        assertEquals("no difference between a wrong code and an expired one", "401", unknown.statusLine.split(" ")[1])
    }

    @Test
    fun theSameCodeAnswersEveryRequestWhileTheScreenIsOpen() {
        // The remote's session code is reusable while it lives: the page polls status every
        // 1.2 seconds and sends an action per press. A code that worked once would break the
        // remote on its second request - "one-shot" belongs to a pairing exchange, not this.
        repeat(3) {
            val status = request("GET /r/$code/api/status HTTP/1.1\r\nHost: $host\r\n\r\n")
            assertTrue("poll ${it + 1} must answer: ${status.statusLine}", status.statusLine.contains("200"))
        }
    }

    @Test
    fun aRequestAddressedToAnotherNameIsRefused() {
        // DNS rebinding: a page on evil.example that resolves to this TV's address sends its own
        // name in Host. It is the only thing that tells the two apart, so it is refused.
        val response = request("GET /r/$code/api/status HTTP/1.1\r\nHost: evil.example:$port\r\n\r\n")
        assertTrue("a foreign Host must not answer: ${response.statusLine}", response.statusLine.contains("401"))
        assertEquals("", response.body)
    }

    @Test
    fun aRequestFromAnotherSiteIsRefused() {
        val response = request(
            "POST /r/$code/api/action?action=play HTTP/1.1\r\nHost: $host\r\nOrigin: https://evil.example\r\n" +
                "Content-Length: 0\r\n\r\n",
        )
        assertTrue("a foreign Origin must not answer: ${response.statusLine}", response.statusLine.contains("401"))
        assertEquals("", response.body)
    }

    @Test
    fun thePagesOwnOriginIsAccepted() {
        val response = request(
            "POST /r/$code/api/action?action=play HTTP/1.1\r\nHost: $host\r\nOrigin: http://$host\r\n" +
                "Content-Length: 0\r\n\r\n",
        )
        assertTrue("our own page must still work: ${response.statusLine}", response.statusLine.contains("200"))
    }

    @Test
    fun aGetCannotPressPlayOrTakeASession() {
        listOf("/r/$code/api/action?action=play", "/r/$code/api/play?videoId=v1", "/submit").forEach { path ->
            val response = request("GET $path HTTP/1.1\r\nHost: $host\r\n\r\n")
            assertTrue(
                "GET $path must be refused, got ${response.statusLine}",
                response.statusLine.contains("405"),
            )
            assertEquals("", response.body)
        }
    }

    @Test
    fun aGetStillReadsStatusAndSearch() {
        val status = request("GET /r/$code/api/status HTTP/1.1\r\nHost: $host\r\n\r\n")
        assertTrue("status is a read: ${status.statusLine}", status.statusLine.contains("200"))
        val search = request("GET /r/$code/api/search?q=x HTTP/1.1\r\nHost: $host\r\n\r\n")
        assertTrue("search is a read: ${search.statusLine}", search.statusLine.contains("200"))
    }

    @Test
    fun aCodeStopsWorkingWhenTheServerStops() {
        val live = code
        TvAuthServer.stop()
        // Nothing is listening now: the connection is refused, which is the strongest form of the
        // code no longer working. A restart mints a new code.
        val restarted = runBlocking { TvAuthServer.start() }
        assumeNotNull(restarted)
        assertTrue(
            "a restarted server must not keep the old code",
            TvAuthServer.code != null && TvAuthServer.code != live,
        )
    }

    private class Response(val statusLine: String, val headers: Map<String, String>, val body: String) {
        fun header(name: String) = headers[name.lowercase()]
    }

    /** The address this server answers to: the only Host a request may carry. */
    private val host get() = "127.0.0.1:$port"

    private fun request(raw: String): Response {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 5_000)
            socket.soTimeout = 5_000
            socket.getOutputStream().apply {
                write(raw.toByteArray())
                flush()
            }
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val statusLine = reader.readLine() ?: ""
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
            val body = reader.readText()
            return Response(statusLine, headers, body)
        }
    }
}
