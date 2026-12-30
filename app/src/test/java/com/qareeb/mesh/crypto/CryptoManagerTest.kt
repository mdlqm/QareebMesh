package com.qareeb.mesh.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CryptoManagerTest {

    @Test
    fun encryptAndDecryptText_roundTripWorksAcrossPeers() {
        val alice = CryptoManager.generateKeyPair()
        val bob = CryptoManager.generateKeyPair()
        val secretArabic = "السلام عليكم، حنا عند المخيم الشمالي 🏕️"

        val cipher = CryptoManager.encryptText(
            plaintext = secretArabic,
            myPrivateKeyBase64 = alice.privateKeyBase64,
            peerPublicKeyBase64 = bob.publicKeyBase64
        )
        assertNotEquals(secretArabic, cipher)

        val decrypted = CryptoManager.decryptText(
            cipherBase64 = cipher,
            myPrivateKeyBase64 = bob.privateKeyBase64,
            peerPublicKeyBase64 = alice.publicKeyBase64
        )
        assertEquals(secretArabic, decrypted)
    }

    @Test(expected = Exception::class)
    fun intermediateRelayNode_cannotDecryptPrivateMessage() {
        val alice = CryptoManager.generateKeyPair()
        val bob = CryptoManager.generateKeyPair()
        val relay = CryptoManager.generateKeyPair()

        val cipher = CryptoManager.encryptText(
            plaintext = "رسالة خاصة مشفرة",
            myPrivateKeyBase64 = alice.privateKeyBase64,
            peerPublicKeyBase64 = bob.publicKeyBase64
        )

        // Relay phone trying to decrypt with its own private key must fail GCM auth!
        CryptoManager.decryptText(
            cipherBase64 = cipher,
            myPrivateKeyBase64 = relay.privateKeyBase64,
            peerPublicKeyBase64 = alice.publicKeyBase64
        )
    }

    @Test
    fun encryptAndDecryptVoiceBytes_roundTripMatches() {
        val alice = CryptoManager.generateKeyPair()
        val bob = CryptoManager.generateKeyPair()
        val fakeM4a = ByteArray(2048) { (it % 251).toByte() }

        val encrypted = CryptoManager.encryptBytes(fakeM4a, alice.privateKeyBase64, bob.publicKeyBase64)
        val decrypted = CryptoManager.decryptBytes(encrypted, bob.privateKeyBase64, alice.publicKeyBase64)
        assertArrayEquals(fakeM4a, decrypted)
    }

    @Test
    fun fingerprintFormat_isDeterministicAndReadable() {
        val keys = CryptoManager.generateKeyPair()
        val fp1 = CryptoManager.publicKeyFingerprint(keys.publicKeyBase64)
        val fp2 = CryptoManager.publicKeyFingerprint(keys.publicKeyBase64)
        assertEquals(fp1, fp2)
        assertEquals(19, fp1.length) // XXXX-XXXX-XXXX-XXXX
    }
}
