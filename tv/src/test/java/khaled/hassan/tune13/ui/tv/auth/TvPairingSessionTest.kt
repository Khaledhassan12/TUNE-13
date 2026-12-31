package khaled.hassan.tune13.ui.tv.auth

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import khaled.hassan.tune13.ui.tv.auth.TvPairingSession.Admission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class TvPairingSessionTest {

    private val authority = "192.168.1.20:8765"
    private var now = 0L
    private val session = TvPairingSession(authority) { now }
    private val base = session.url.removePrefix("http://$authority")

    private fun admit(
        route: String,
        method: String = "GET",
        host: String? = authority,
        origin: String? = null,
    ) = session.admit(method, base + route, host, origin)

    private fun assertRefused(admission: Admission) = assertTrue("$admission", admission is Admission.Refused)

    @Test
    fun `the code in the address opens the pages`() {
        assertEquals(Admission.Route("/"), admit(""))
        assertEquals(Admission.Route("/api/status"), admit("api/status"))
        assertEquals(
            Admission.Route("/submit"),
            admit("submit", method = "POST", origin = "http://$authority"),
        )
    }

    @Test
    fun `no code or the wrong one opens nothing`() {
        for (path in listOf("/", "/submit", "/api/status", "/api/search", "/remote", "/p/", "/p/aaaaaaaa/")) {
            assertRefused(session.admit("POST", path, authority, null))
        }
    }

    @Test
    fun `actions refuse GET`() {
        for (route in listOf("submit", "api/action", "api/play")) {
            assertRefused(admit(route))
        }
    }

    @Test
    fun `another host or origin is refused`() {
        assertRefused(admit("", host = "tv.example.com:8765"))
        assertRefused(admit("", host = null))
        assertRefused(admit("submit", method = "POST", origin = "https://example.com"))
        assertRefused(admit("submit", method = "POST", origin = "null"))
    }

    @Test
    fun `the address without its slash is sent to the one with it`() {
        assertEquals(Admission.Redirect(base), session.admit("GET", base.dropLast(1), authority, null))
    }

    @Test
    fun `the code takes one sign-in`() {
        assertTrue(session.claim())
        assertTrue(!session.claim())
        assertRefused(admit(""))
    }

    @Test
    fun `the code expires`() {
        now = TimeUnit.MILLISECONDS.toNanos(TvPairingSession.LIFETIME_MS)
        assertRefused(admit(""))
    }

    @Test
    fun `every session has its own code`() {
        assertNotEquals(session.url, TvPairingSession(authority).url)
    }

    @Test
    fun `the longest address still scans`() {
        val url = TvPairingSession("192.168.100.100:65535").url
        val matrix = QrCodeGenerator.encode(url)
        val scale = 8
        val quiet = 4
        val side = (matrix.size + quiet * 2) * scale
        val pixels = IntArray(side * side) { i ->
            val row = i / side / scale - quiet
            val column = i % side / scale - quiet
            if (matrix.getOrNull(row)?.getOrNull(column) == true) 0xFF000000.toInt() else -1
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))
        val read = QRCodeReader().decode(bitmap, mapOf(DecodeHintType.TRY_HARDER to true))
        assertEquals(url, read.text)
    }
}
