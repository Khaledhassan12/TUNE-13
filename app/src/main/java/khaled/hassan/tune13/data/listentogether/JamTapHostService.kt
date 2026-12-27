/*
 * Ported from Melo's TogetherTagService (aarush-io/melo, GPL-3.0) and restyled
 * for Tune 13: the service answers the same protocol, but with the party this
 * phone is in rather than only while a share sheet is open.
 */
package khaled.hassan.tune13.data.listentogether

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.cardemulation.HostApduService
import android.os.Bundle

/**
 * This phone, as a tag the phone next to it can read.
 *
 * Declared in the manifest against the NDEF application id, so the system binds
 * it whenever a reader selects that application — which is what a phone held
 * against this one does. Nothing ever starts it: being in a party is the whole
 * of what makes it answer with an invite, and leaving one makes it answer with
 * "no party" instead of a code that no longer works.
 *
 * That is deliberate, and it is the one place this differs from the Melo
 * original, which only answers while its share sheet is open. A tap is offered
 * by holding a phone out, and the phone that is held out is often not the one
 * showing a sheet — a party page, the player behind it, or nothing at all. So
 * the answer follows the party rather than the screen, and the only thing that
 * stops it is the lock screen: requireDeviceUnlock in @xml/apduservice means a
 * phone in a pocket answers no reader.
 *
 * The message is rebuilt for every command rather than kept, so a tap always
 * carries what is true now.
 */
class JamTapHostService : HostApduService() {

    private val tag = NdefTagEmulator()

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        val apdu = commandApdu ?: return byteArrayOf(0x67, 0x00)
        return tag.process(apdu, currentMessage())
    }

    override fun onDeactivated(reason: Int) = tag.reset()

    /** One URI record, which every phone knows how to open. */
    private fun currentMessage(): ByteArray =
        NdefMessage(NdefRecord.createUri(currentInvite())).toByteArray()

    /**
     * The invite this tap carries: the party's code, the server it lives on when
     * that is not the built-in one, and the moment it was built.
     *
     * The server is left out for the built-in one so the payload stays short and
     * a tap never pins a joiner to an address they would not have used anyway. A
     * phone with no party writes the payload with no code, which the other side
     * reads as "not in a party" rather than as a failed tap.
     */
    private fun currentInvite(): String {
        val state = ListenTogether.state.value
        val server = ListenTogether.activePartyServerBase()?.takeIf { base ->
            base.isNotBlank() && !base.equals(ListenTogether.defaultServer, ignoreCase = true)
        }
        return JamTap.uri(
            code = state.code,
            serverUrl = server,
            issuedAtMs = System.currentTimeMillis(),
        )
    }
}
