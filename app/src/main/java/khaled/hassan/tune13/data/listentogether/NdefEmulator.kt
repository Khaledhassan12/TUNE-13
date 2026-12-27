/*
 * Ported from Melo's TogetherNfc.kt (aarush-io/melo, GPL-3.0) — the NFC tag
 * emulation behind that app's tap-to-share — and restyled for Tune 13. The
 * protocol below is theirs, unchanged in substance; what differs is where the
 * message comes from and what happens when there is no party to name.
 */
package khaled.hassan.tune13.data.listentogether

/**
 * An NFC Forum Type 4 tag (mapping version 2.0) in software: the NDEF
 * application, its capability container, and one read-only NDEF file.
 *
 * This exists because Android has no way to push a message at the phone next to
 * it any more. Android Beam was deprecated in API 29 and is gone from Android
 * 14, so the only thing two phones can still do on contact is one of them
 * emulating a tag while the other reads it. This is the emulated half, written
 * to the wire protocol a reader walks every time: select the application,
 * select and read the capability container, select the NDEF file, read its
 * length, then read the message in chunks.
 *
 * Read-only: the file's write access byte says no write access, and a write is
 * refused with the status word for an unsupported instruction. A tag a
 * stranger's phone could rewrite is a way to put words in this phone's mouth.
 *
 * Bytes in, bytes out, with no Android types, which is what makes the whole
 * conversation testable without two phones in the room.
 */
internal class NdefTagEmulator {

    private enum class File { NONE, CC, NDEF }

    private var selectedApp = false
    private var file = File.NONE

    /** The reader has gone; the next one starts from a SELECT again. */
    fun reset() {
        selectedApp = false
        file = File.NONE
    }

    /**
     * The response to one command APDU, given the message to carry.
     *
     * [ndef] is passed in rather than held so the caller can rebuild it for
     * every tap: the party can have ended between two taps, and what this phone
     * answers with has to be what is true now.
     */
    fun process(apdu: ByteArray, ndef: ByteArray?): ByteArray {
        if (apdu.size < 4) return SW_WRONG_LENGTH
        val ins = apdu[1].toInt() and 0xFF
        val p1 = apdu[2].toInt() and 0xFF
        val p2 = apdu[3].toInt() and 0xFF
        return when (ins) {
            INS_SELECT -> select(apdu, p1, ndef)
            INS_READ_BINARY -> read(apdu, (p1 shl 8) or p2, ndef)
            else -> SW_INS_NOT_SUPPORTED
        }
    }

    private fun select(apdu: ByteArray, p1: Int, ndef: ByteArray?): ByteArray {
        val length = apdu.getOrNull(4)?.toInt()?.and(0xFF) ?: return SW_WRONG_LENGTH
        if (apdu.size < 5 + length) return SW_WRONG_LENGTH
        val data = apdu.copyOfRange(5, 5 + length)
        return when (p1) {
            SELECT_BY_NAME -> if (data.contentEquals(NDEF_AID) && ndef != null) {
                selectedApp = true
                file = File.NONE
                SW_OK
            } else {
                reset()
                SW_NOT_FOUND
            }

            SELECT_BY_ID -> {
                if (!selectedApp || data.size != 2) return SW_NOT_FOUND
                when (((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)) {
                    CC_FILE_ID -> {
                        file = File.CC
                        SW_OK
                    }

                    NDEF_FILE_ID -> {
                        file = File.NDEF
                        SW_OK
                    }

                    else -> SW_NOT_FOUND
                }
            }

            else -> SW_NOT_FOUND
        }
    }

    private fun read(apdu: ByteArray, offset: Int, ndef: ByteArray?): ByteArray {
        val content = when (file) {
            File.CC -> CAPABILITY_CONTAINER
            File.NDEF -> {
                val message = ndef ?: return SW_NOT_FOUND
                byteArrayOf((message.size shr 8).toByte(), message.size.toByte()) + message
            }

            File.NONE -> return SW_NOT_FOUND
        }
        // Le is the last byte of a short APDU, and a Le of zero means 256.
        val wanted = apdu.getOrNull(4)?.toInt()?.and(0xFF)?.let { if (it == 0) 256 else it } ?: 256
        if (offset > content.size) return SW_WRONG_OFFSET
        val end = minOf(content.size, offset + wanted)
        return content.copyOfRange(offset, end) + SW_OK
    }

    companion object {
        private const val INS_SELECT = 0xA4
        private const val INS_READ_BINARY = 0xB0
        private const val SELECT_BY_NAME = 0x04
        private const val SELECT_BY_ID = 0x00

        /** The NDEF application every reader of a Type 4 tag selects first. */
        val NDEF_AID = byteArrayOf(0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01)

        val CC_FILE_ID = 0xE103
        val NDEF_FILE_ID = 0xE104

        /** The largest NDEF file this tag claims; a party invite is a few dozen bytes. */
        const val MAX_NDEF_SIZE = 0x0400

        /**
         * Field by field: fifteen bytes in total; mapping version 2.0; the
         * largest response and command this tag accepts; then the one TLV that
         * matters, an NDEF file control naming file 0xE104, a kilobyte long,
         * free to read and never written.
         */
        private val CAPABILITY_CONTAINER = byteArrayOf(
            0x00, 0x0F, // CC length
            0x20, // mapping version 2.0
            0x00, 0xFF.toByte(), // largest R-APDU data
            0x00, 0xFF.toByte(), // largest C-APDU data
            0x04, 0x06, // NDEF file control TLV
            0xE1.toByte(), 0x04, // its file id
            (MAX_NDEF_SIZE shr 8).toByte(), MAX_NDEF_SIZE.toByte(),
            0x00, // read freely
            0xFF.toByte(), // never written
        )

        val SW_OK = byteArrayOf(0x90.toByte(), 0x00)
        val SW_NOT_FOUND = byteArrayOf(0x6A, 0x82.toByte())
        val SW_WRONG_LENGTH = byteArrayOf(0x67, 0x00)
        val SW_WRONG_OFFSET = byteArrayOf(0x6B, 0x00)
        val SW_INS_NOT_SUPPORTED = byteArrayOf(0x6D, 0x00)
    }
}
