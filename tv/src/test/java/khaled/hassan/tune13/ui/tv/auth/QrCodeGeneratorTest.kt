package khaled.hassan.tune13.ui.tv.auth

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Test

class QrCodeGeneratorTest {

    @Test
    fun `a release page address scans`() =
        assertScans("https://github.com/Khaledhassan12/TUNE-13/releases/tag/release-latest")

    @Test
    fun `a long address scans`() =
        assertScans("https://example.com/releases/download?build=" + "0123456789".repeat(20))

    private fun assertScans(text: String) {
        val matrix = QrCodeGenerator.encode(text)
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
        assertEquals(text, read.text)
    }
}
