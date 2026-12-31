package khaled.hassan.tune13.ui.tv.auth

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/** The modules of a QR code, for [TvQrCodeView] to draw in the TV's own style. */
object QrCodeGenerator {

    /** True is a dark module. The quiet zone is the caller's to add. */
    fun encode(text: String): Array<BooleanArray> {
        val modules = Encoder.encode(text, ErrorCorrectionLevel.M).matrix
        return Array(modules.height) { row ->
            BooleanArray(modules.width) { column -> modules.get(column, row).toInt() == 1 }
        }
    }
}
