package khaled.hassan.tune13.ui.tv.auth

import android.content.Context
import android.util.Log
import khaled.hassan.tune13.data.YtMusicRepository
import khaled.hassan.tune13.data.model.SearchFilter
import khaled.hassan.tune13.data.model.SearchResult
import khaled.hassan.tune13.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class TvRemoteStatus(
    val isPlaying: Boolean,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val currentPositionMs: Long,
    val durationMs: Long,
)

object TvAuthServer {

    /**
     * Where the page is, and the code that gets a device in.
     *
     * The code is the pairing secret: this server answers on the local network,
     * so the network itself proves nothing about who is asking. It is shown on
     * the TV, carried by the QR code, and required by every route below.
     */
    data class Endpoint(val port: Int, val ip: String, val code: String) {
        /** What the QR code carries: the address, and the code that opens it. */
        val url: String get() = "http://$ip:$port/?k=$code"

        /** What a person types if they would rather not scan anything. */
        val displayUrl: String get() = "http://$ip:$port/"
    }

    private const val TAG = "TvAuthServer"
    private const val DEFAULT_PORT = 8765

    /** The query parameter a QR code carries, and the cookie it is exchanged for. */
    private const val PAIR_PARAM = "k"
    private const val PAIR_COOKIE = "tune13tv"

    /**
     * How many wrong codes one run of this server accepts.
     *
     * Six digits is a million values, so guessing it blind is not the risk; a
     * script on the same network trying a few thousand would be. Ten attempts
     * and then nothing, which no honest pairing ever reaches.
     */
    private const val MAX_PAIR_ATTEMPTS = 10

    @Volatile private var pairingCode: String = ""
    private val pairAttempts = AtomicInteger(0)

    /**
     * The address this run answers on, and the only Host a request may name.
     *
     * A browser sends whatever name the page was loaded from, so a page on a hostile
     * domain can point that name at this address (DNS rebinding) and talk to this port
     * with its own cookies attached. The code is still required, but a request that
     * names some other host is not one this server has any business answering.
     */
    @Volatile private var boundHost: String = ""

    private var serverSocket: ServerSocket? = null
    private val isRunning = AtomicBoolean(false)

    // Remote callbacks
    var statusProvider: (() -> TvRemoteStatus)? = null
    var onPlayPauseAction: (() -> Unit)? = null
    var onNextAction: (() -> Unit)? = null
    var onPreviousAction: (() -> Unit)? = null
    var onSeekAction: ((Long) -> Unit)? = null
    var onPlaySongAction: ((Song) -> Unit)? = null
    var onKeyAction: ((String) -> Unit)? = null

    fun getLocalIpAddress(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallbackIp: String? = null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                            return host
                        }
                        if (fallbackIp == null) fallbackIp = host
                    }
                }
            }
            return fallbackIp
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve local IP", e)
        }
        return null
    }

    suspend fun start(
        onCookieReceived: ((String) -> Unit)? = null,
    ): Endpoint? = withContext(Dispatchers.IO) {
        stop()

        val ip = getLocalIpAddress() ?: return@withContext null
        // A fresh code for every run: stopping the dialog and opening it again
        // is what invalidates the one a phone was given before.
        pairingCode = newPairingCode()
        pairAttempts.set(0)
        boundHost = ip
        try {
            val socket = try {
                ServerSocket(DEFAULT_PORT)
            } catch (_: Exception) {
                ServerSocket(0)
            }
            serverSocket = socket
            isRunning.set(true)
            val port = socket.localPort

            Thread {
                while (isRunning.get() && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        handleClient(client, onCookieReceived)
                    } catch (e: Exception) {
                        if (!isRunning.get()) break
                    }
                }
            }.start()

            Endpoint(port, ip, pairingCode)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start TV server", e)
            null
        }
    }

    fun stop() {
        isRunning.set(false)
        pairingCode = ""
        boundHost = ""
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
    }

    private fun handleClient(client: Socket, onCookieReceived: ((String) -> Unit)?) {
        Thread {
            try {
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val writer = PrintWriter(client.getOutputStream(), true)

                val requestLine = reader.readLine() ?: return@Thread
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0) ?: "GET"
                val rawPath = parts.getOrNull(1) ?: "/"
                val path = rawPath.substringBefore("?")
                val query = if (rawPath.contains("?")) rawPath.substringAfter("?") else ""

                var contentLength = 0
                var cookieHeader = ""
                var hostHeader = ""
                var originHeader = ""
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    if (line.isNullOrBlank()) break
                    if (line!!.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = line!!.substringAfter(":").trim().toIntOrNull() ?: 0
                    }
                    if (line!!.startsWith("Cookie:", ignoreCase = true)) {
                        cookieHeader = line!!.substringAfter(":").trim()
                    }
                    if (line!!.startsWith("Host:", ignoreCase = true)) {
                        hostHeader = line!!.substringAfter(":").trim()
                    }
                    if (line!!.startsWith("Origin:", ignoreCase = true)) {
                        originHeader = line!!.substringAfter(":").trim()
                    }
                }

                var requestBody = ""
                if (contentLength > 0) {
                    val bodyChars = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val count = reader.read(bodyChars, read, contentLength - read)
                        if (count <= 0) break
                        read += count
                    }
                    requestBody = String(bodyChars)
                }

                // ---- who is asking -------------------------------------------
                // A request that names a host this server does not answer on is refused
                // before anything else, and gets no body: it is either a rebinding attempt
                // or a page that has no business here, and neither needs an explanation.
                if (!isOwnHost(hostHeader) || !isOwnOrigin(originHeader)) {
                    sendStatusResponse(writer, 403)
                    return@Thread
                }

                // ---- pairing -------------------------------------------------
                // Nothing below answers without the code shown on the TV. The
                // network this listens on is a shared one - a home, an office, a
                // cafe - so being able to reach the port says nothing about who
                // is asking, and every route here can either drive playback or
                // hand this TV a YouTube session.
                val fromQuery = parseQueryParam(query, PAIR_PARAM)
                val fromCookie = readCookie(cookieHeader, PAIR_COOKIE)
                val paired = isPaired(fromQuery) || isPaired(fromCookie)
                val setCookie = if (paired && !isPaired(fromCookie)) {
                    "Set-Cookie: $PAIR_COOKIE=$pairingCode; Path=/; HttpOnly; SameSite=Strict\r\n"
                } else {
                    ""
                }

                when {
                    // 0. Pairing: the code from the TV, exchanged for a cookie.
                    path == "/pair" -> {
                        val submitted = if (method == "POST") {
                            parseFormParam(requestBody, "code")
                        } else {
                            parseQueryParam(query, "code")
                        }
                        when {
                            // The lockout is checked first, and that ordering is
                            // the whole point of it: a right code after ten
                            // wrong ones must not pair, or a script that keeps
                            // guessing is only slowed down, never stopped.
                            pairAttempts.get() >= MAX_PAIR_ATTEMPTS -> sendHtmlResponse(
                                writer,
                                getPairHtml(locked = true),
                                status = 401,
                            )
                            isPaired(submitted) -> sendHtmlResponse(
                                writer,
                                getPairedHtml(),
                                extraHeaders = "Set-Cookie: $PAIR_COOKIE=$pairingCode; Path=/; HttpOnly; SameSite=Strict\r\n",
                            )
                            else -> {
                                pairAttempts.incrementAndGet()
                                sendHtmlResponse(
                                    writer,
                                    getPairHtml(error = "That code does not match the one on the TV."),
                                    status = 401,
                                )
                            }
                        }
                    }

                    !paired -> sendHtmlResponse(
                        writer,
                        getPairHtml(locked = pairAttempts.get() >= MAX_PAIR_ATTEMPTS),
                        status = 401,
                    )

                    // 1. API: Get Current Status
                    path == "/api/status" -> {
                        val status = statusProvider?.invoke() ?: TvRemoteStatus(false, "No Song Playing", "TUNE 13 TV", null, 0, 0)
                        val json = JSONObject().apply {
                            put("isPlaying", status.isPlaying)
                            put("title", status.title)
                            put("artist", status.artist)
                            put("artworkUrl", status.artworkUrl ?: "")
                            put("currentPositionMs", status.currentPositionMs)
                            put("durationMs", status.durationMs)
                        }
                        sendJsonResponse(writer, json.toString())
                    }

                    // 2. API: Control Playback Actions. A GET changes nothing here, so a
                    // GET is refused: it is the one method a page elsewhere can make a
                    // browser send without reading the answer.
                    path == "/api/action" && method != "POST" -> sendStatusResponse(writer, 405)

                    path == "/api/action" -> {
                        val action = if (method == "POST") {
                            parseFormParam(requestBody, "action") ?: parseQueryParam(query, "action")
                        } else {
                            parseQueryParam(query, "action")
                        }

                        when (action) {
                            "play", "pause", "play_pause" -> onPlayPauseAction?.invoke()
                            "next" -> onNextAction?.invoke()
                            "prev", "previous" -> onPreviousAction?.invoke()
                            "seek" -> {
                                val ms = (parseFormParam(requestBody, "ms") ?: parseQueryParam(query, "ms"))?.toLongOrNull() ?: 0L
                                onSeekAction?.invoke(ms)
                            }
                            "key_up", "key_down", "key_left", "key_right", "key_select", "key_back" -> {
                                onKeyAction?.invoke(action)
                            }
                        }
                        sendJsonResponse(writer, """{"success":true}""")
                    }

                    // 3. API: Search Music from Phone. Answered on this request's own
                    // thread: the handler closes the socket in its finally, so a search
                    // launched on another coroutine replied after the phone had already been
                    // handed an empty body.
                    path == "/api/search" -> {
                        val q = parseQueryParam(query, "q") ?: ""
                        if (q.isBlank()) {
                            sendJsonResponse(writer, "[]")
                        } else {
                            val results = runBlocking {
                                YtMusicRepository.search(q, SearchFilter.SONGS).getOrDefault(emptyList())
                            }
                            val arr = JSONArray()
                            results.take(15).forEach { item ->
                                val song = (item as? SearchResult.Track)?.song
                                if (song != null) {
                                    val itemObj = JSONObject().apply {
                                        put("videoId", song.videoId)
                                        put("title", song.title)
                                        put("subtitle", song.artist)
                                        put("thumbnailUrl", song.thumbnailUrl ?: "")
                                    }
                                    arr.put(itemObj)
                                }
                            }
                            sendJsonResponse(writer, arr.toString())
                        }
                    }

                    // 4. API: Play Song from Phone Search. POST only, for the same reason.
                    path == "/api/play" && method != "POST" -> sendStatusResponse(writer, 405)

                    path == "/api/play" -> {
                        val videoId = parseFormParam(requestBody, "videoId") ?: parseQueryParam(query, "videoId")
                        val title = parseFormParam(requestBody, "title") ?: parseQueryParam(query, "title") ?: "Track"
                        val artist = parseFormParam(requestBody, "artist") ?: parseQueryParam(query, "artist") ?: ""
                        val thumb = parseFormParam(requestBody, "thumbnailUrl") ?: parseQueryParam(query, "thumbnailUrl")

                        if (!videoId.isNullOrBlank()) {
                            val song = Song(videoId = videoId, title = title, artist = artist, thumbnailUrl = thumb)
                            onPlaySongAction?.invoke(song)
                        }
                        sendJsonResponse(writer, """{"success":true}""")
                    }

                    // 5. Auth Cookie Submission
                    path == "/submit" && method == "POST" -> {
                        val cookieValue = parseCookieFromBody(requestBody)
                        if (!cookieValue.isNullOrBlank()) {
                            onCookieReceived?.invoke(cookieValue)
                            sendHtmlResponse(writer, getSuccessHtml())
                        } else {
                            sendHtmlResponse(writer, getAuthHtml(error = "No cookie detected. Please follow the instructions."))
                        }
                    }

                    // 6. Mobile Web Remote Control Page (/remote)
                    path == "/remote" -> {
                        sendHtmlResponse(writer, getRemoteControlHtml())
                    }

                    // 7. Default Landing & Auth Page (/)
                    else -> {
                        sendHtmlResponse(writer, getAuthHtml(), extraHeaders = setCookie)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Client error in TvAuthServer", e)
            } finally {
                try { client.close() } catch (_: Exception) {}
            }
        }.start()
    }

    /**
     * Six digits, from a SecureRandom.
     *
     * Short enough to read off a TV across a room and type on a phone, and long
     * enough that it is not worth guessing when ten tries is all this server
     * gives anyone: see MAX_PAIR_ATTEMPTS.
     */
    private fun newPairingCode(): String {
        val random = SecureRandom()
        return (0 until 6).joinToString("") { random.nextInt(10).toString() }
    }

    /** A cookie's value, or null. */
    private fun readCookie(header: String, name: String): String? {
        if (header.isBlank()) return null
        return header.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
    }

    /**
     * Whether a supplied code is the one on the TV. Compared in constant time,
     * because a comparison that stops at the first wrong digit tells an attacker
     * on the same network how much of the code it already has.
     */
    private fun isPaired(supplied: String?): Boolean {
        val expected = pairingCode
        if (supplied == null || expected.isEmpty() || supplied.length != expected.length) return false
        var difference = 0
        for (i in expected.indices) difference = difference or (supplied[i].code xor expected[i].code)
        return difference == 0
    }

    /**
     * Whether the Host header is an address rather than a name.
     *
     * A browser sends the name the page was loaded from. A rebinding attack has to send its
     * own domain, because that is the name the browser resolved to this address; an address
     * literal can only get here by someone typing or linking the TV's own address. Any
     * interface's literal is accepted, because a TV on Wi-Fi and Ethernet is reached on
     * whichever one the phone is on, and refusing that would break pairing to stop an attack
     * that cannot use a literal in the first place.
     */
    private fun isOwnHost(header: String): Boolean {
        val name = header.substringBefore(":").trim().lowercase()
        if (name.isEmpty()) return false
        if (name == boundHost.lowercase()) return true
        if (name == "localhost") return true
        val host = name.removePrefix("[").substringBefore("]")
        if (host.contains(":")) return true // an IPv6 literal
        val parts = host.split(".")
        return parts.size == 4 && parts.all { part -> part.isNotEmpty() && part.all { it.isDigit() } }
    }

    /** Whether the Origin a page sends, when it sends one, is an address and not a name. */
    private fun isOwnOrigin(header: String): Boolean {
        if (header.isBlank()) return true
        return isOwnHost(header.substringAfter("://", header).substringBefore("/"))
    }

    /** A refusal with no body: nothing on this server is a stranger's to read. */
    private fun sendStatusResponse(writer: PrintWriter, status: Int) {
        val reason = when (status) {
            403 -> "Forbidden"
            405 -> "Method Not Allowed"
            else -> "Error"
        }
        writer.print("HTTP/1.1 $status $reason\r\n")
        writer.print("Connection: close\r\n")
        writer.print("Content-Length: 0\r\n")
        writer.print("\r\n")
        writer.flush()
    }

    private fun sendJsonResponse(writer: PrintWriter, json: String) {
        writer.print("HTTP/1.1 200 OK\r\n")
        writer.print("Content-Type: application/json; charset=utf-8\r\n")
        writer.print("Connection: close\r\n")
        writer.print("Content-Length: ${json.toByteArray().size}\r\n")
        writer.print("\r\n")
        writer.print(json)
        writer.flush()
    }

    private fun sendHtmlResponse(
        writer: PrintWriter,
        html: String,
        status: Int = 200,
        extraHeaders: String = "",
    ) {
        val reason = when (status) {
            200 -> "OK"
            401 -> "Unauthorized"
            else -> "OK"
        }
        writer.print("HTTP/1.1 $status $reason\r\n")
        writer.print("Content-Type: text/html; charset=utf-8\r\n")
        writer.print("Connection: close\r\n")
        writer.print("Referrer-Policy: no-referrer\r\n")
        writer.print("X-Content-Type-Options: nosniff\r\n")
        writer.print(extraHeaders)
        writer.print("Content-Length: ${html.toByteArray().size}\r\n")
        writer.print("\r\n")
        writer.print(html)
        writer.flush()
    }

    /**
     * The page a device gets before it is paired, and after it runs out of
     * tries. It asks for the six digits the TV is showing and nothing else: the
     * only way to know this TV is in the room is to look at it.
     */
    private fun getPairHtml(error: String? = null, locked: Boolean = false): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>TUNE 13 TV • Pair</title>
<style>
* { box-sizing: border-box; padding: 0; margin: 0; }
body { background: #08080B; color: #FFF; font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", sans-serif; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px 16px; }
.card { width: 100%; max-width: 420px; background: rgba(255,255,255,0.08); border: 1px solid rgba(255,255,255,0.14); border-radius: 24px; padding: 28px 24px; text-align: center; }
.badge { width: 52px; height: 52px; border-radius: 50%; background: #FA2D48; margin: 0 auto 14px; display: flex; align-items: center; justify-content: center; font-size: 24px; }
h1 { font-size: 21px; font-weight: 800; margin-bottom: 8px; }
p { font-size: 14px; color: #A0A0AB; line-height: 1.5; }
input { width: 100%; height: 62px; margin-top: 18px; background: rgba(0,0,0,0.5); border: 1px solid rgba(255,255,255,0.2); border-radius: 16px; color: #FFF; text-align: center; font-size: 30px; letter-spacing: 10px; font-family: ui-monospace, Menlo, monospace; outline: none; }
button { width: 100%; height: 50px; margin-top: 12px; background: #FA2D48; color: #FFF; border: none; border-radius: 14px; font-size: 16px; font-weight: bold; cursor: pointer; }
.err { color: #FF375F; font-size: 13px; margin-top: 12px; }
</style>
</head>
<body>
<div class="card">
  <div class="badge">♪</div>
  <h1>Pair this phone with the TV</h1>
  ${if (locked) {
        "<p>The TV stopped accepting codes after too many wrong ones. Close the sign-in screen on the TV and open it again to get a new code.</p>"
    } else {
        "<p>Type the six digits shown on the TV. They are on the sign-in screen, next to the QR code.</p>" +
        "<form action=\"/pair\" method=\"POST\">" +
        "<input name=\"code\" inputmode=\"numeric\" autocomplete=\"one-time-code\" maxlength=\"6\" autofocus>" +
        "<button type=\"submit\">Pair</button>" +
        "</form>"
    }}
  ${if (error != null) "<div class='err'>$error</div>" else ""}
</div>
</body>
</html>
""".trimIndent()

    private fun parseFormParam(body: String, param: String): String? {
        val pairs = body.split("&")
        for (pair in pairs) {
            val idx = pair.indexOf("=")
            if (idx > 0) {
                val key = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                if (key == param) {
                    return URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                }
            }
        }
        return null
    }

    private fun parseQueryParam(query: String, param: String): String? {
        return parseFormParam(query, param)
    }

    private fun parseCookieFromBody(body: String): String? {
        if (body.startsWith("cookie=")) {
            val raw = body.substring("cookie=".length)
            return try {
                URLDecoder.decode(raw, "UTF-8").trim()
            } catch (_: Exception) {
                raw.trim()
            }
        }
        val pairs = body.split("&")
        for (pair in pairs) {
            val idx = pair.indexOf("=")
            if (idx > 0) {
                val key = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val value = URLDecoder.decode(pair.substring(idx + 1), "UTF-8").trim()
                if (key == "cookie" && value.isNotBlank()) {
                    return value
                }
            }
        }
        return null
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HTML Templates: Apple TV Mobile Remote & Google Sign-In Pages
    // ─────────────────────────────────────────────────────────────────────────

    internal fun getRemoteControlHtml(): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>TUNE 13 TV • Mobile Remote</title>
<style>
* { box-sizing: border-box; margin: 0; padding: 0; -webkit-tap-highlight-color: transparent; }
body { background: #08080B; color: #FFF; font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", sans-serif; min-height: 100vh; padding: 18px; display: flex; flex-direction: column; align-items: center; }
.header { display: flex; align-items: center; gap: 10px; width: 100%; max-width: 400px; padding: 10px 0 16px; }
.logo-badge { width: 34px; height: 34px; border-radius: 50%; background: #FA2D48; display: flex; align-items: center; justify-content: center; font-size: 18px; }
.header h1 { font-size: 20px; font-weight: 800; letter-spacing: -0.4px; }
.card { width: 100%; max-width: 400px; background: rgba(255,255,255,0.08); border: 1px solid rgba(255,255,255,0.12); border-radius: 24px; padding: 20px; margin-bottom: 16px; backdrop-filter: blur(20px); }
.now-playing { display: flex; gap: 14px; align-items: center; margin-bottom: 14px; }
.art { width: 68px; height: 68px; border-radius: 14px; background: #222; object-fit: cover; box-shadow: 0 8px 20px rgba(0,0,0,0.5); }
.info { flex: 1; min-width: 0; }
.title { font-size: 16px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.artist { font-size: 13px; color: #A0A0AB; margin-top: 3px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.progress-bar { width: 100%; height: 6px; background: rgba(255,255,255,0.2); border-radius: 3px; position: relative; margin: 12px 0 6px; cursor: pointer; }
.progress-fill { height: 100%; background: #FA2D48; border-radius: 3px; width: 0%; transition: width 0.3s linear; }
.time-row { display: flex; justify-content: space-between; font-size: 11px; color: #888; }
.transport-row { display: flex; justify-content: center; align-items: center; gap: 20px; margin-top: 14px; }
.btn { border: none; outline: none; background: rgba(255,255,255,0.15); color: #FFF; border-radius: 50%; width: 50px; height: 50px; display: flex; align-items: center; justify-content: center; font-size: 20px; cursor: pointer; }
.btn:active { transform: scale(0.92); background: rgba(255,255,255,0.26); }
.btn-play { width: 64px; height: 64px; background: #FA2D48; font-size: 26px; box-shadow: 0 4px 18px rgba(250,45,72,0.4); }
.dpad-card { width: 100%; max-width: 400px; display: flex; flex-direction: column; align-items: center; gap: 8px; margin-bottom: 16px; }
.dpad-row { display: flex; gap: 8px; }
.dpad-btn { width: 72px; height: 54px; border-radius: 14px; background: rgba(255,255,255,0.1); border: 1px solid rgba(255,255,255,0.15); color: #FFF; font-size: 16px; font-weight: bold; cursor: pointer; }
.dpad-btn:active { transform: scale(0.94); background: rgba(255,255,255,0.22); }
.dpad-ok { background: #FA2D48; border-color: #FA2D48; }
.search-card { width: 100%; max-width: 400px; }
.search-input { width: 100%; height: 44px; border-radius: 14px; background: rgba(255,255,255,0.12); border: 1px solid rgba(255,255,255,0.18); color: #FFF; padding: 0 14px; font-size: 15px; outline: none; }
.search-results { margin-top: 10px; max-height: 220px; overflow-y: auto; }
.result-item { display: flex; align-items: center; gap: 10px; padding: 8px; border-radius: 10px; cursor: pointer; margin-bottom: 4px; }
.result-item:hover { background: rgba(255,255,255,0.1); }
.result-thumb { width: 40px; height: 40px; border-radius: 8px; object-fit: cover; }
.result-text { flex: 1; min-width: 0; }
.result-title { font-size: 13px; font-weight: bold; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.result-sub { font-size: 11px; color: #888; }
</style>
</head>
<body>
<div class="header">
  <div class="logo-badge">♪</div>
  <h1>TUNE 13 TV Remote</h1>
</div>

<div class="card">
  <div class="now-playing">
    <img id="trackArt" class="art" src="" style="display:none;" />
    <div class="info">
      <div id="trackTitle" class="title">Loading TV...</div>
      <div id="trackArtist" class="artist">Connecting to TUNE 13 TV</div>
    </div>
  </div>
  <div class="progress-bar" id="pBar" onclick="handleSeek(event)">
    <div class="progress-fill" id="pFill"></div>
  </div>
  <div class="time-row">
    <span id="tElapsed">0:00</span>
    <span id="tRemain">-0:00</span>
  </div>
  <div class="transport-row">
    <button class="btn" onclick="sendAction('prev')">⏮</button>
    <button class="btn btn-play" id="playBtn" onclick="sendAction('play_pause')">▶</button>
    <button class="btn" onclick="sendAction('next')">⏭</button>
  </div>
</div>

<div class="card dpad-card">
  <div class="dpad-row"><button class="dpad-btn" onclick="sendAction('key_up')">▲</button></div>
  <div class="dpad-row">
    <button class="dpad-btn" onclick="sendAction('key_left')">◀</button>
    <button class="dpad-btn dpad-ok" onclick="sendAction('key_select')">OK</button>
    <button class="dpad-btn" onclick="sendAction('key_right')">▶</button>
  </div>
  <div class="dpad-row"><button class="dpad-btn" onclick="sendAction('key_down')">▼</button></div>
  <div class="dpad-row" style="margin-top: 6px;">
    <button class="dpad-btn" style="width: 110px;" onclick="sendAction('key_back')">Back</button>
  </div>
</div>

<div class="card search-card">
  <input type="text" class="search-input" id="sQuery" placeholder="Search song to play on TV..." onkeydown="if(event.key==='Enter')searchMusic()" />
  <div class="search-results" id="sResults"></div>
</div>

<script>
let dur = 0;
function fmtTime(ms) {
  if (ms <= 0) return "0:00";
  let s = Math.floor(ms / 1000), m = Math.floor(s / 60), r = s % 60;
  return m + ":" + (r < 10 ? "0" : "") + r;
}
function updateStatus() {
  fetch('/api/status').then(r => r.json()).then(data => {
    document.getElementById('trackTitle').innerText = data.title || "No Song Playing";
    document.getElementById('trackArtist').innerText = data.artist || "TUNE 13 TV";
    let art = document.getElementById('trackArt');
    if (data.artworkUrl) { art.src = data.artworkUrl; art.style.display = 'block'; } else { art.style.display = 'none'; }
    document.getElementById('playBtn').innerText = data.isPlaying ? '❚❚' : '▶';
    dur = data.durationMs || 1;
    let pos = data.currentPositionMs || 0;
    let pct = Math.min(100, Math.max(0, (pos / dur) * 100));
    document.getElementById('pFill').style.width = pct + '%';
    document.getElementById('tElapsed').innerText = fmtTime(pos);
    document.getElementById('tRemain').innerText = '-' + fmtTime(Math.max(0, dur - pos));
  }).catch(() => {});
}
function sendAction(act, extra = '') {
  fetch('/api/action?action=' + act + extra, { method: 'POST' });
  setTimeout(updateStatus, 150);
}
function handleSeek(e) {
  let rect = document.getElementById('pBar').getBoundingClientRect();
  let pct = (e.clientX - rect.left) / rect.width;
  let targetMs = Math.floor(pct * dur);
  sendAction('seek', '&ms=' + targetMs);
}
function searchMusic() {
  let q = document.getElementById('sQuery').value;
  if (!q) return;
  fetch('/api/search?q=' + encodeURIComponent(q)).then(r => r.json()).then(items => {
    let container = document.getElementById('sResults');
    // Built as elements, not markup: a song title is somebody else's text and goes in as
    // text, so a title with a tag in it shows the tag rather than becoming one.
    container.textContent = '';
    items.forEach(item => {
      let div = document.createElement('div');
      div.className = 'result-item';
      let img = document.createElement('img');
      img.className = 'result-thumb';
      img.src = item.thumbnailUrl || '';
      let text = document.createElement('div');
      text.className = 'result-text';
      let title = document.createElement('div');
      title.className = 'result-title';
      title.textContent = item.title || '';
      let sub = document.createElement('div');
      sub.className = 'result-sub';
      sub.textContent = item.subtitle || '';
      text.appendChild(title);
      text.appendChild(sub);
      div.appendChild(img);
      div.appendChild(text);
      div.onclick = () => {
        fetch('/api/play', {
          method: 'POST',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          body: 'videoId=' + encodeURIComponent(item.videoId) +
                '&title=' + encodeURIComponent(item.title) +
                '&artist=' + encodeURIComponent(item.subtitle || '') +
                '&thumbnailUrl=' + encodeURIComponent(item.thumbnailUrl || '')
        });
        container.textContent = '';
        let note = document.createElement('div');
        note.style.cssText = 'padding:10px;text-align:center;color:#00E5FF;';
        note.textContent = 'Playing ' + (item.title || '') + ' on TV!';
        container.appendChild(note);
      };
      container.appendChild(div);
    });
  });
}
setInterval(updateStatus, 1200);
updateStatus();
</script>
</body>
</html>
""".trimIndent()

    private fun getAuthHtml(error: String? = null): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>TUNE 13 TV • 1-Tap Sign In</title>
<style>
* { box-sizing: border-box; margin: 0; padding: 0; }
body { background: #08080B; color: #FFF; font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", sans-serif; padding: 24px 16px; display: flex; flex-direction: column; align-items: center; }
.card { width: 100%; max-width: 460px; background: rgba(255,255,255,0.08); border: 1px solid rgba(255,255,255,0.14); border-radius: 24px; padding: 24px; margin-bottom: 20px; backdrop-filter: blur(24px); }
.btn-google { width: 100%; height: 52px; background: #FFFFFF; color: #000; border: none; border-radius: 16px; font-size: 16px; font-weight: 700; cursor: pointer; text-decoration: none; display: flex; align-items: center; justify-content: center; gap: 10px; margin-top: 14px; box-shadow: 0 4px 16px rgba(255,255,255,0.15); }
.btn-primary { width: 100%; height: 50px; background: #FA2D48; color: #FFF; border: none; border-radius: 14px; font-size: 16px; font-weight: bold; cursor: pointer; text-decoration: none; display: flex; align-items: center; justify-content: center; margin-top: 12px; }
.btn-secondary { width: 100%; height: 48px; background: rgba(255,255,255,0.14); color: #FFF; border: none; border-radius: 14px; font-size: 15px; font-weight: 600; cursor: pointer; text-decoration: none; display: flex; align-items: center; justify-content: center; margin-top: 12px; }
textarea { width: 100%; height: 90px; background: rgba(0,0,0,0.5); border: 1px solid rgba(255,255,255,0.2); border-radius: 14px; color: #FFF; padding: 12px; font-size: 13px; font-family: monospace; margin-top: 10px; outline: none; }
.step-box { background: rgba(255,255,255,0.05); border-radius: 14px; padding: 14px; margin-top: 14px; font-size: 13px; line-height: 1.5; color: #DDD; }
</style>
</head>
<body>
<div class="card" style="text-align: center;">
  <div style="width: 52px; height: 52px; border-radius: 50%; background: #FA2D48; margin: 0 auto 12px; display: flex; align-items: center; justify-content: center; font-size: 24px;">♪</div>
  <h1 style="font-size: 22px; font-weight: 800; margin-bottom: 6px;">Sign In to TUNE 13 TV</h1>
  <p style="font-size: 14px; color: #A0A0AB;">Fast & easy login from your mobile phone</p>

  <div class="step-box" style="text-align: left; margin-top: 18px;">
    <strong>Option 1 (Fastest):</strong>
    <ol style="margin-left: 18px; margin-top: 6px;">
      <li>Tap the button below to open YouTube Music in your browser.</li>
      <li>Sign in with your Google Account if not already logged in.</li>
      <li>Return here and paste your cookie, or use the 1-click script to log in automatically!</li>
    </ol>
  </div>

  <a href="https://music.youtube.com" target="_blank" class="btn-google">
    <svg width="20" height="20" viewBox="0 0 24 24"><path fill="#4285F4" d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.66-5.17 3.66-9.17z"/><path fill="#34A853" d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.1-6.72-4.93H1.25v3.15C3.26 21.36 7.34 24 12 24z"/><path fill="#FBBC05" d="M5.28 14.27c-.25-.72-.38-1.49-.38-2.27s.13-1.55.38-2.27V6.58H1.25C.45 8.18 0 9.99 0 12s.45 3.82 1.25 5.42l4.03-3.15z"/><path fill="#EA4335" d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.34 0 3.26 2.64 1.25 6.58l4.03 3.15c.95-2.83 3.6-4.98 6.72-4.98z"/></svg>
    Open YouTube Music on Phone
  </a>
</div>

<div class="card">
  <h2 style="font-size: 17px; font-weight: bold; margin-bottom: 8px;">Direct Session Submission</h2>
  <p style="font-size: 13px; color: #AAA; line-height: 1.4;">Paste your YouTube Music session cookie / headers to immediately log in on TV:</p>
  ${if (error != null) "<div style='color:#FF375F;font-size:13px;margin-top:8px;'>$error</div>" else ""}
  <form action="/submit" method="POST">
    <textarea name="cookie" placeholder="Paste SAPISID / Session Cookie here..."></textarea>
    <button type="submit" class="btn-primary">Connect Account to TV</button>
  </form>
</div>
</body>
</html>
""".trimIndent()

    /**
     * What a phone gets the moment it pairs: the two things a paired phone can do. The
     * remote is the point of pairing from the player screen; the sign-in page is still one
     * tap away, because a phone that paired to sign the TV in needs it.
     */
    private fun getPairedHtml(): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>TUNE 13 TV • Paired</title>
<style>
* { box-sizing: border-box; padding: 0; margin: 0; }
body { background: #08080B; color: #FFF; font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", sans-serif; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px 16px; }
.card { width: 100%; max-width: 420px; background: rgba(255,255,255,0.08); border: 1px solid rgba(255,255,255,0.14); border-radius: 24px; padding: 28px 24px; text-align: center; }
.badge { width: 52px; height: 52px; border-radius: 50%; background: #FA2D48; margin: 0 auto 14px; display: flex; align-items: center; justify-content: center; font-size: 24px; }
h1 { font-size: 21px; font-weight: 800; margin-bottom: 8px; }
p { font-size: 14px; color: #A0A0AB; line-height: 1.5; }
a { display: block; height: 50px; line-height: 50px; border-radius: 14px; font-size: 16px; font-weight: bold; text-decoration: none; margin-top: 12px; }
.primary { background: #FA2D48; color: #FFF; }
.secondary { background: rgba(255,255,255,0.14); color: #FFF; }
</style>
</head>
<body>
<div class="card">
  <div class="badge">♪</div>
  <h1>Paired with the TV</h1>
  <p>This phone can drive the TV while the player is open on it.</p>
  <a class="primary" href="/remote">Open the remote</a>
  <a class="secondary" href="/">Sign in to YouTube on the TV</a>
</div>
</body>
</html>
""".trimIndent()

    private fun getSuccessHtml(): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>TUNE 13 TV • Connected</title>
<style>
body { background: #08080B; color: #FFF; font-family: -apple-system, sans-serif; display: flex; flex-direction: column; align-items: center; justify-content: center; min-height: 100vh; padding: 20px; text-align: center; }
.card { background: rgba(255,255,255,0.08); border: 1px solid rgba(255,255,255,0.15); border-radius: 24px; padding: 32px; max-width: 380px; }
.btn { display: inline-block; background: #FA2D48; color: #FFF; padding: 12px 24px; border-radius: 14px; text-decoration: none; font-weight: bold; margin-top: 18px; }
</style>
</head>
<body>
<div class="card">
  <div style="font-size: 48px; margin-bottom: 12px;">✅</div>
  <h1 style="font-size: 22px; font-weight: bold; margin-bottom: 8px;">Paired Successfully!</h1>
  <p style="font-size: 14px; color: #AAA;">Your TUNE 13 TV is now connected. You can now use the mobile remote to control playback.</p>
  <a href="/remote" class="btn">📱 Open TV Remote</a>
</div>
</body>
</html>
""".trimIndent()
}
