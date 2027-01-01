package khaled.hassan.tune13.connect

import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.interfaces.ECPublicKey
import java.security.spec.ECPrivateKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Connect's crypto pinned to one vector: these inputs and TUNE 13's own
 * key-derivation strings, which the desktop port must use too. A difference here
 * is a phone and a PC that can never pair, so both tests change together or not
 * at all. The numbers were produced with Node's crypto (P-256 ECDH,
 * HKDF-SHA256, AES-256-GCM) from the same inputs.
 */
class ConnectCryptoTest {

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private val clientPriv = hex("11".repeat(32))
    private val clientPub = hex(
        "040217e617f0b6443928278f96999e69a23a4f2c152bdf6d6cdf66e5b80282d4ed" +
            "194a7debcb97712d2dda3ca85aa8765a56f45fc758599652f2897c65306e5794",
    )
    private val serverPub = hex(
        "04d65a93977caa3d1b081852ff57a79e465f1660577304baead505dd3a48589cf3" +
            "50185e895372df6221ea3a137557e473fddb6755f05bd507c3c533fce9c91285",
    )
    private val clientNonce = hex("000102030405060708090a0b0c0d0e0f")
    private val serverNonce = hex("101112131415161718191a1b1c1d1e1f")

    @Test
    fun matchesTheDesktopVector() {
        val template = ConnectCrypto.generateKeyPair().public as ECPublicKey
        val clientPublic = ConnectCrypto.decodePublic(clientPub, template)
        assertArrayEquals(clientPub, ConnectCrypto.encodePublic(clientPublic))
        val clientPrivate = KeyFactory.getInstance("EC")
            .generatePrivate(ECPrivateKeySpec(BigInteger(1, clientPriv), template.params))
        val shared = ConnectCrypto.agree(KeyPair(clientPublic, clientPrivate), ConnectCrypto.decodePublic(serverPub, template))
        assertArrayEquals(hex("ccfc261f58193c98ca4ad4a53bbac6f0ee29bc4d48438090446908622ca79af6"), shared)

        val transcript = ConnectCrypto.transcript("pc-1", "phone-1", clientNonce, serverNonce, clientPub, serverPub)
        assertArrayEquals(hex("65d1a9bb8f6f1e6568eeb4da8acf59a1ffdba662c006a4e0847ef6b67fd12f32"), transcript)
        assertEquals("351941", ConnectCrypto.pairingCode(shared, transcript))

        val key = ConnectCrypto.pairingKey(shared, transcript)
        assertArrayEquals(hex("d0b7a79083f9839f752cd8b1f1093b838583335fb59fe46dba2b755777305f62"), key)

        val (c2s, s2c) = ConnectCrypto.sessionKeys(key, clientNonce, serverNonce)
        assertArrayEquals(hex("d876677dea4838096cb474d43de40b0b5077dbd9c0fcbe224dc8c31a9f055e68"), c2s)
        assertArrayEquals(hex("02eb255ec5c5863299451cde1cbff440458f932ea5872d65ee0c3936dee4206c"), s2c)

        // The desktop's first sealed frame, opened by the phone's side of the channel.
        val frame = hex("0000000000000001efe863c758c877057fe6621febf476669c54e1321372eb1a483acb17bf")
        val phone = ConnectCrypto.Channel(sendKey = s2c, receiveKey = c2s)
        assertEquals("{\"t\":\"ready\"}", phone.open(frame)?.decodeToString())
        // And never twice.
        assertNull(phone.open(frame))

        val desktop = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
        assertArrayEquals(frame, desktop.seal("{\"t\":\"ready\"}".toByteArray()))
    }

    @Test
    fun forgedFramesAreRefused() {
        val key = ByteArray(32) { 7 }
        val (c2s, s2c) = ConnectCrypto.sessionKeys(key, clientNonce, serverNonce)
        val sealed = ConnectCrypto.Channel(c2s, s2c).seal("hello".toByteArray())
        sealed[sealed.size - 1] = (sealed.last() + 1).toByte()
        assertNull(ConnectCrypto.Channel(s2c, c2s).open(sealed))
    }

    @Test
    fun durationsRoundTrip() {
        assertEquals(225_000L, parseDurationMs("3:45"))
        assertEquals(3_723_000L, parseDurationMs("1:02:03"))
        assertEquals("3:45", formatDuration(225_000L))
        assertEquals("1:02:03", formatDuration(3_723_000L))
    }
}
