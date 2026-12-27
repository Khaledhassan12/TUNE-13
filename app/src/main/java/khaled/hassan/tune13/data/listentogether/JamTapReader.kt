/*
 * Ported from Melo's TogetherNfc object (aarush-io/melo, GPL-3.0), which does
 * the reading half of tap-to-share, and restyled for Tune 13: the same reader
 * mode, the same preferred-service call, the same NDEF read — with the invite
 * handed back as a URI for Tune 13's own parser rather than parsed here.
 */
package khaled.hassan.tune13.data.listentogether

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.nfc.Tag
import android.nfc.cardemulation.CardEmulation
import android.nfc.tech.Ndef
import android.os.Bundle
import android.provider.Settings

/** Whether this phone can join a party by being tapped against another. */
sealed interface NfcState {
    /** Hardware, switched on, and ready to be held against another phone. */
    data object Ready : NfcState

    /** Hardware, but the radio is switched off. */
    data object Off : NfcState

    /** No NFC at all. */
    data object Unsupported : NfcState
}

/**
 * The radio, as this feature uses it: two directions, one object.
 *
 * Listening is reader mode, which hands over the tag itself so a tap carrying
 * something other than an invite can be answered with what actually went wrong
 * instead of leaving the screen untouched. It works only while the app is in
 * front, and it suppresses the system's own tag dispatch on this device while
 * it is on, so a tap cannot arrive twice — once in the app, once through the
 * intent filter that answers a tap with the app closed.
 *
 * Hosting is the manifest's HCE service, which needs nothing switched on. What
 * this object adds there is [prefer]: while the invite sheet is open, this app
 * asks to be the service a reader talks to, which is the documented way to win
 * a tap in the foreground.
 */
object JamTapRadio {

    fun state(context: Context): NfcState {
        val adapter = adapter(context) ?: return NfcState.Unsupported
        return if (adapter.isEnabled) NfcState.Ready else NfcState.Off
    }

    /**
     * Whether this phone can act as a tag at all.
     *
     * A phone can have NFC and still not emulate: the radio reads tags, but
     * there is no card-emulation controller to answer as one. That is a
     * different answer from "no NFC", and it is the host's problem rather than
     * the joiner's, so it is asked separately.
     */
    fun canEmulate(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)

    /**
     * The system's NFC switch, wherever this build of Android keeps it.
     *
     * `ACTION_NFC_SETTINGS` is the right page, but a few OEM skins answer it
     * with nothing at all, so the fallback is the wireless page one level up
     * rather than a dead tap.
     */
    fun openSettings(context: Context) {
        val flag = Intent.FLAG_ACTIVITY_NEW_TASK
        val opened = runCatching {
            context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS).addFlags(flag))
        }.isSuccess
        if (!opened) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(flag))
            }
        }
    }

    /** Reads tags while [activity] is in front, handing each one's URI to [onUri]. */
    fun listen(activity: Activity, onUri: (String?) -> Unit) {
        val adapter = adapter(activity) ?: return
        if (!adapter.isEnabled) return
        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V
        // Throws if the activity is not resumed, which is why the caller ties
        // this to the screen being in front rather than to it existing.
        runCatching { adapter.enableReaderMode(activity, { tag -> onUri(readUri(tag)) }, flags, Bundle()) }
    }

    fun stopListening(activity: Activity) {
        runCatching { adapter(activity)?.disableReaderMode(activity) }
    }

    /** Asks to be the tag a reader talks to while this activity is in front. */
    fun prefer(activity: Activity) {
        val adapter = adapter(activity) ?: return
        runCatching {
            CardEmulation.getInstance(adapter).setPreferredService(
                activity,
                ComponentName(activity, JamTapHostService::class.java),
            )
        }
    }

    fun stopPreferring(activity: Activity) {
        val adapter = adapter(activity) ?: return
        runCatching { CardEmulation.getInstance(adapter).unsetPreferredService(activity) }
    }

    /**
     * The first URI on a tag, read off its NDEF message.
     *
     * Null covers the ways a tap can carry nothing useful: a tag with no NDEF at
     * all (a door card, a travel pass), an NDEF that will not parse, and a
     * message whose records are all something other than a link. They are one
     * answer here because the screen says the same thing for all of them: that
     * tap was not a TUNE 13 party.
     */
    fun readUri(tag: Tag): String? {
        val ndef = Ndef.get(tag) ?: return null
        return runCatching {
            ndef.connect()
            try {
                val message = ndef.ndefMessage ?: ndef.cachedNdefMessage ?: return@runCatching null
                message.records.firstNotNullOfOrNull { record -> record.toUri()?.toString() }
            } finally {
                runCatching { ndef.close() }
            }
        }.getOrNull()
    }

    private fun adapter(context: Context): NfcAdapter? =
        // NfcManager is an interface with no public constructor: the adapter comes
        // from the system service, and a device without one hands back null.
        runCatching { (context.getSystemService(Context.NFC_SERVICE) as? NfcManager)?.defaultAdapter }
            .getOrNull()
}
