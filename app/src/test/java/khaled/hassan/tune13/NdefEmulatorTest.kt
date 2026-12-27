package khaled.hassan.tune13

import khaled.hassan.tune13.data.listentogether.NdefTagEmulator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The emulated tag, driven the way a reader drives it.
 *
 * These are the command APDUs a phone sends at a Type 4 tag, in the order it
 * sends them, so what is under test is the wire protocol rather than this
 * class's own idea of it. A mistake here is a tap that does nothing on a real
 * device, which is not something a single phone can show you.
 */
class NdefEmulatorTest {

    private val emulator = NdefTagEmulator()

    private val invite = "tune13://party/ABC123?t=1700000000".toByteArray()

    /** The message the emulated tag carries, as the next tap would rebuild it. */
    private var message: ByteArray = invite

    @Test
    fun `a reader that follows the spec gets the whole message`() {
        assertEquals(0x9000, selectApplication(invite))

        assertEquals(0x9000, selectFile(NdefTagEmulator.CC_FILE_ID))
        assertEquals(15, body(readBinary(offset = 0, le = 15)).size)

        assertEquals(0x9000, selectFile(NdefTagEmulator.NDEF_FILE_ID))
        val length = readBinary(offset = 0, le = 2)
        assertEquals(0x9000, status(length))
        assertEquals(
            invite.size,
            ((body(length)[0].toInt() and 0xFF) shl 8) or (body(length)[1].toInt() and 0xFF),
        )

        // Chunked, the way a stack with a small maximum response reads it.
        val rebuilt = buildList {
            var offset = 2
            while (offset < 2 + invite.size) {
                val response = readBinary(offset = offset, le = 8)
                assertEquals(0x9000, status(response))
                addAll(body(response).toList())
                offset += body(response).size
            }
        }.toByteArray()
        assertArrayEquals(invite, rebuilt)
    }

    @Test
    fun `the capability container describes one read-only NDEF file`() {
        selectApplication(invite)
        selectFile(NdefTagEmulator.CC_FILE_ID)

        val cc = body(readBinary(offset = 0, le = 15))

        // CCLEN says how long the container is; a reader that trusts it reads
        // exactly that many bytes and no more.
        assertEquals(0x000F, ((cc[0].toInt() and 0xFF) shl 8) or (cc[1].toInt() and 0xFF))
        assertEquals(15, cc.size)
        // Mapping version 2.0.
        assertEquals(0x20, cc[2].toInt() and 0xFF)
        // The NDEF file control TLV: tag 0x04, length 6, file id 0xE104.
        assertEquals(0x04, cc[7].toInt() and 0xFF)
        assertEquals(0x06, cc[8].toInt() and 0xFF)
        assertEquals(0xE1, cc[9].toInt() and 0xFF)
        assertEquals(0x04, cc[10].toInt() and 0xFF)
        // Free to read, not writable.
        assertEquals(0x00, cc[13].toInt() and 0xFF)
        assertEquals(0xFF, cc[14].toInt() and 0xFF)
    }

    @Test
    fun `a write is refused as an instruction this tag does not have`() {
        selectApplication(invite)
        selectFile(NdefTagEmulator.NDEF_FILE_ID)

        val response = emulator.process(
            byteArrayOf(0x00, 0xD6.toByte(), 0x00, 0x02, 0x03, 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()),
            message,
        )

        assertEquals(0x6D00, status(response))
        assertEquals(0, body(response).size)
    }

    @Test
    fun `an instruction the tag does not have is refused, not hung on`() {
        val response = emulator.process(byteArrayOf(0x00, 0xCA.toByte(), 0x00, 0x00, 0x00), message)

        assertEquals(0x6D00, status(response))
    }

    @Test
    fun `a file cannot be selected before the application is`() {
        // A fresh session: no SELECT of the NDEF application has happened yet.
        assertEquals(0x6A82, selectFile(NdefTagEmulator.NDEF_FILE_ID))
        assertEquals(0x6A82, status(readBinary(offset = 0, le = 2)))
    }

    @Test
    fun `an unknown file and an unknown application are both not found`() {
        selectApplication(invite)

        assertEquals(0x6A82, selectFile(0xE105))
        assertEquals(
            0x6A82,
            status(
                emulator.process(
                    byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, 0x07, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x00),
                    message,
                ),
            ),
        )
    }

    @Test
    fun `a reading that starts past the end is refused`() {
        selectApplication(invite)
        selectFile(NdefTagEmulator.NDEF_FILE_ID)

        assertEquals(0x6B00, status(readBinary(offset = 3 + invite.size, le = 8)))
    }

    @Test
    fun `a length of zero asks for the whole short-APDU response`() {
        val long = ByteArray(300) { 'a'.code.toByte() }
        selectApplication(long)
        selectFile(NdefTagEmulator.NDEF_FILE_ID)

        val response = readBinary(offset = 2, le = 0)

        assertEquals(0x9000, status(response))
        assertEquals(256, body(response).size)
    }

    @Test
    fun `the next tap after a party ends carries no code`() {
        selectApplication(invite)
        selectFile(NdefTagEmulator.NDEF_FILE_ID)
        assertEquals(0x9000, status(readBinary(offset = 0, le = 2)))

        // The party ended between two taps: the reader went away, and the
        // message this phone answers with is rebuilt from its new state.
        emulator.reset()
        val idle = "tune13://party?t=1700000060".toByteArray()

        assertEquals(0x9000, selectApplication(idle))
        assertEquals(0x9000, selectFile(NdefTagEmulator.NDEF_FILE_ID))
        val length = body(readBinary(offset = 0, le = 2))
        assertEquals(idle.size, ((length[0].toInt() and 0xFF) shl 8) or (length[1].toInt() and 0xFF))
        assertArrayEquals(idle, body(readBinary(offset = 2, le = idle.size)))
    }

    // ---- the reader's side of the conversation ----

    private fun selectApplication(ndef: ByteArray): Int {
        message = ndef
        return status(
            emulator.process(
            byteArrayOf(
                    0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
                    0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
                    0x00,
                ),
                ndef,
            ),
        )
    }

    private fun selectFile(fileId: Int): Int = status(
        emulator.process(
            byteArrayOf(
                0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02,
                ((fileId shr 8) and 0xFF).toByte(), (fileId and 0xFF).toByte(),
            ),
            message,
        ),
    )

    private fun readBinary(offset: Int, le: Int): ByteArray = emulator.process(
        byteArrayOf(
            0x00, 0xB0.toByte(),
            ((offset shr 8) and 0xFF).toByte(), (offset and 0xFF).toByte(),
            le.toByte(),
        ),
        message,
    )

    private fun body(response: ByteArray): ByteArray =
        if (response.size <= 2) ByteArray(0) else response.copyOfRange(0, response.size - 2)

    private fun status(response: ByteArray): Int =
        if (response.size < 2) {
            -1
        } else {
            ((response[response.size - 2].toInt() and 0xFF) shl 8) or (response[response.size - 1].toInt() and 0xFF)
        }
}
