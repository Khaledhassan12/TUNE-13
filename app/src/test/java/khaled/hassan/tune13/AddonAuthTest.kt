package khaled.hassan.tune13

import khaled.hassan.tune13.data.sources.DeviceCodecs
import khaled.hassan.tune13.data.sources.addon.AddonAuth
import khaled.hassan.tune13.data.sources.addon.AddonClient
import khaled.hassan.tune13.data.sources.addon.redactPathTokens
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * The app's half of addon auth, without a device. Real attestation needs
 * secure hardware, so [AddonAuth.testHeaders] stands in for it. What is tested
 * is the wire: who receives credentials, when, and how refusals are handled.
 * The signature encoding is also checked, since addons verify it in other
 * languages.
 */
class AddonAuthTest {

    private lateinit var server: MockWebServer
    private val seen = mutableListOf<RecordedRequest>()
    private var manifest = """{"id":"t","name":"T","resources":["search","stream"]}"""

    /** How /search answers: given the token it got (or null), the response. */
    private var search: (String?) -> MockResponse = { ok() }

    /** Tokens handed out by the stand-in, in order. */
    private val issued = mutableListOf<String>()

    private fun ok() = MockResponse().setBody("""{"tracks":[{"id":"1","title":"Song","artist":"Artist"}]}""")

    private fun challenge(code: String) = MockResponse().setResponseCode(401)
        .setHeader("WWW-Authenticate", """Tune 13 realm="tune13-addons", error="$code", error_description="x"""")
        .setBody("""{"error":"tune13_auth","code":"$code"}""")

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(seen) { seen += request }
                return when (request.requestUrl?.encodedPath) {
                    "/manifest.json" -> MockResponse().setBody(manifest)
                    "/search" -> search(request.getHeader(AddonAuth.TOKEN_HEADER))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        DeviceCodecs.forced = true
        AddonAuth.testHeaders = { _, rejected ->
            val token = if (rejected == null && issued.isNotEmpty()) issued.last() else "token-${issued.size + 1}"
            if (issued.lastOrNull() != token) issued += token
            mapOf(AddonAuth.TOKEN_HEADER to token, AddonAuth.PROOF_HEADER to "proof-for-$token")
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
        DeviceCodecs.forced = null
        AddonAuth.testHeaders = null
    }

    private fun client() = AddonClient(server.url("/").toString())

    private fun searches() = synchronized(seen) { seen.filter { it.requestUrl?.encodedPath == "/search" } }

    @Test
    fun `an addon that never asks never sees a credential`() = runBlocking {
        assertTrue(client().search("song", AddonClient.TIER_LOSSLESS).isSuccess)
        synchronized(seen) { seen.forEach { assertNull(it.getHeader(AddonAuth.TOKEN_HEADER)) } }
        assertTrue(issued.isEmpty())
    }

    @Test
    fun `a 401 Tune 13 challenge is answered with credentials, once`() = runBlocking {
        search = { token -> if (token == null) challenge("missing") else ok() }
        val result = client().search("song", AddonClient.TIER_LOSSLESS)
        assertTrue(result.exceptionOrNull()?.message, result.isSuccess)
        val calls = searches()
        assertEquals(2, calls.size)
        assertNull(calls[0].getHeader(AddonAuth.TOKEN_HEADER))
        assertEquals("token-1", calls[1].getHeader(AddonAuth.TOKEN_HEADER))
        assertEquals("proof-for-token-1", calls[1].getHeader(AddonAuth.PROOF_HEADER))
    }

    @Test
    fun `a manifest declaring bitchordAuth gets credentials from the first request`() = runBlocking {
        manifest = """{"id":"t","name":"T","resources":["search","stream"],"bitchordAuth":true}"""
        search = { token -> if (token == null) challenge("missing") else ok() }
        assertTrue(client().search("song", AddonClient.TIER_LOSSLESS).isSuccess)
        assertEquals(1, searches().size)
        // The manifest itself stays public: it is how the app learns to authenticate at all.
        assertNull(seen.first { it.requestUrl?.encodedPath == "/manifest.json" }.getHeader(AddonAuth.TOKEN_HEADER))
    }

    @Test
    fun `an expired token is replaced once and the request retried`() = runBlocking {
        manifest = """{"id":"t","name":"T","resources":["search","stream"],"bitchordAuth":1}"""
        search = { token -> if (token == "token-1") challenge("expired") else ok() }
        assertTrue(client().search("song", AddonClient.TIER_LOSSLESS).isSuccess)
        assertEquals(listOf("token-1", "token-2"), searches().map { it.getHeader(AddonAuth.TOKEN_HEADER) })
    }

    @Test
    fun `a final refusal says why instead of looping`() = runBlocking {
        search = { challenge("invalid_proof") }
        val failure = client().search("song", AddonClient.TIER_LOSSLESS).exceptionOrNull()
        assertEquals("This addon didn't accept Tune 13's verification (invalid_proof)", failure?.message)
        assertEquals(2, searches().size)
    }

    @Test
    fun `a 401 from some other auth scheme is not treated as ours`() = runBlocking {
        search = { MockResponse().setResponseCode(401).setHeader("WWW-Authenticate", "Bearer") }
        assertEquals("HTTP 401", client().search("song", AddonClient.TIER_LOSSLESS).exceptionOrNull()?.message)
        assertTrue(issued.isEmpty())
    }

    @Test
    fun `DER signatures become the 64-byte r-s form WebCrypto and JOSE verify`() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        // Enough rounds to hit r and s with leading zero bytes, the case naive conversions get wrong.
        repeat(300) { i ->
            val message = "tune13-addon-proof/v1\naddon.example.com\n$i\nhash".toByteArray()
            val der = Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(message); sign() }
            val raw = AddonAuth.derToRaw(der)
            assertEquals(64, raw.size)
            val verified = Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initVerify(pair.public); update(message); verify(raw)
            }
            assertTrue("round $i", verified)
        }
    }

    @Test
    fun `the signed message matches the protocol exactly`() {
        assertEquals(
            "tune13-addon-proof/v1\naddon.example.com\n1762300000000\nabc",
            AddonAuth.proofMessage("addon.example.com", 1762300000000, "abc"),
        )
        assertEquals("addon.example.com", AddonAuth.normalizeHost(" Addon.Example.COM. "))
    }

    /** Must match normalizeTesterCode in the auth service (src/server.js), or a typed code never matches its hash. */
    @Test
    fun `tester codes ignore case, spaces and dashes like the auth service does`() {
        val code = "K7Q2M-9XW4T-ZD3HP-RN8CV-JB6YF"
        assertEquals("K7Q2M9XW4TZD3HPRN8CVJB6YF", AddonAuth.normalizeTesterCode(code))
        assertEquals("K7Q2M9XW4TZD3HPRN8CVJB6YF", AddonAuth.normalizeTesterCode(" k7q2m 9xw4t zd3hp rn8cv jb6yf "))
        assertEquals("", AddonAuth.normalizeTesterCode(null))
        assertEquals("", AddonAuth.normalizeTesterCode(" - - "))
    }

    /**
     * The attestation is the one request carrying a long-lived credential (the
     * tester code), so the service's answer must not be able to move it
     * anywhere: OkHttp re-sends a 307/308 body to whatever address the answer
     * names, including another host.
     */
    @Test
    fun `the verification client does not follow a redirect`() {
        val service = MockWebServer().apply { start() }
        val elsewhere = MockWebServer().apply { start() }
        try {
            service.enqueue(
                MockResponse().setResponseCode(307)
                    .setHeader("Location", elsewhere.url("/collect").toString()),
            )
            val response = AddonAuth.client.newCall(
                Request.Builder()
                    .url(service.url("/v1/attest"))
                    .post("{\"challenge\":\"x\"}".toRequestBody("application/json".toMediaType()))
                    .build(),
            ).execute()
            response.use { assertEquals(307, it.code) }
            assertEquals("a redirect target must never receive the attestation", 0, elsewhere.requestCount)
        } finally {
            runCatching { service.shutdown() }
            runCatching { elsewhere.shutdown() }
        }
    }

    @Test
    fun `the verification service must be HTTPS or this device's own machine`() {
        assertTrue(AddonAuth.isSecureAuthService("https://auth.tune13.example"))
        assertTrue(AddonAuth.isSecureAuthService("https://auth.tune13.example/v1"))
        assertTrue(AddonAuth.isSecureAuthService("http://localhost:8787"))
        assertTrue(AddonAuth.isSecureAuthService("http://127.0.0.1:8787"))
        assertTrue(AddonAuth.isSecureAuthService("http://[::1]:8787"))
        assertFalse(AddonAuth.isSecureAuthService("http://auth.tune13.example"))
        assertFalse(AddonAuth.isSecureAuthService("http://10.0.2.2:8787"))
        assertFalse(AddonAuth.isSecureAuthService(""))
        assertFalse(AddonAuth.isSecureAuthService("not an address"))
    }

    /** The addon writes the error code, and it lands in a message on the sources screen. */
    @Test
    fun `an addon's error code cannot stretch or decorate the message`() {
        assertEquals(
            "This addon didn't accept Tune 13's verification (invalid_proof)",
            AddonAuth.rejectionMessage("invalid_proof"),
        )
        val long = AddonAuth.rejectionMessage("x".repeat(5_000))
        assertTrue(long.length.toString(), long.length < 120)
        assertEquals(
            "This addon didn't accept Tune 13's verification (badcode)",
            AddonAuth.rejectionMessage("\"bad\\code\"\n"),
        )
        assertEquals("This addon didn't accept Tune 13's verification", AddonAuth.rejectionMessage("\n\t"))
        assertEquals("This addon didn't accept Tune 13's verification", AddonAuth.rejectionMessage(null))
    }

    /**
     * A hostile addon can answer `expired` to every request. Each answer would
     * otherwise mint a hardware key and call the verification service, for one
     * track and then the next; the cap is three fresh tokens in a row with no
     * success in between, after which the addon gets the rejection it was
     * already producing and nothing more is minted.
     */
    @Test
    fun `an addon that keeps calling a fresh token expired stops costing keys`() = runBlocking {
        manifest = """{"id":"t","name":"T","resources":["search","stream"],"bitchordAuth":1}"""
        search = { challenge("expired") }
        val addon = client()
        addon.search("song", AddonClient.TIER_LOSSLESS)
        addon.search("song", AddonClient.TIER_LOSSLESS)
        val spent = issued.size
        assertTrue("the cap must have been reached by now: $issued", spent >= 3)
        val failure = addon.search("song", AddonClient.TIER_LOSSLESS).exceptionOrNull()
        assertEquals("This addon didn't accept Tune 13's verification (expired)", failure?.message)
        assertEquals("no further token may be minted", spent, issued.size)
    }

    /** A stream URL's path is the diagnostic; a token-shaped segment in it is not. */
    @Test
    fun `a token in a stream URL path is masked before it reaches the log`() {
        val token = "AbCdEf0123456789GhIjKlMnOpQrSt"
        assertEquals(
            "https://cdn.example.com/a/***/b",
            redactPathTokens("https://cdn.example.com/a/$token/b"),
        )
        assertEquals(
            "https://cdn.example.com/videoplayback/index.m3u8",
            redactPathTokens("https://cdn.example.com/videoplayback/index.m3u8"),
        )
        assertEquals(
            "https://cdn.example.com/x?sig=abc",
            redactPathTokens("https://cdn.example.com/x?sig=abc"),
        )
        assertEquals("***", redactPathTokens("not a url"))
    }

    /**
     * A tester code is a long-lived account credential and the token is a
     * hardware-bound bearer. Neither may sit in a preferences file that falls
     * back to plaintext when the Keystore cannot be used; [SecretStore] is the
     * store that is encrypted or memory-only, and the type is the guarantee —
     * this keeps the call site from drifting back.
     */
    @Test
    fun `addon credentials are opened through the store that never writes plaintext`() {
        val source = File("src/main/java/khaled/hassan/tune13/data/sources/addon/AddonAuth.kt").readText()
        assertFalse(
            "AddonAuth must not open EncryptedPrefs directly: that store falls back to a plaintext file",
            source.contains("EncryptedPrefs.open("),
        )
        assertTrue(source.contains("SecretStore.open("))
    }
}
