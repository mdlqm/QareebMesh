package com.qareeb.mesh.crypto

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class KeyPairData(
    val publicKeyBase64: String,
    val privateKeyBase64: String
)

/**
 * End-to-End Encryption engine using ECDH (secp256r1 / P-256) + SHA-256 KDF + AES-256-GCM.
 * Works identically on Android API 26+ and JVM unit tests with zero native library issues.
 */
object CryptoManager {
    private const val EC_CURVE = "secp256r1"
    private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128
    private const val KDF_DOMAIN = "QAREEB-MESH-E2EE-V1:"

    private val secureRandom = SecureRandom()

    fun generateKeyPair(): KeyPairData {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(EC_CURVE), secureRandom)
        val pair = generator.generateKeyPair()
        return KeyPairData(
            publicKeyBase64 = Base64.getEncoder().encodeToString(pair.public.encoded),
            privateKeyBase64 = Base64.getEncoder().encodeToString(pair.private.encoded)
        )
    }

    fun publicKeyFingerprint(publicKeyBase64: String): String {
        val raw = runCatching { Base64.getDecoder().decode(publicKeyBase64) }
            .getOrDefault(publicKeyBase64.toByteArray())
        val digest = MessageDigest.getInstance("SHA-256").digest(raw)
        val hex = digest.take(8).joinToString("") { "%02X".format(it) }
        return hex.chunked(4).joinToString("-")
    }

    fun encryptText(
        plaintext: String,
        myPrivateKeyBase64: String,
        peerPublicKeyBase64: String
    ): String {
        val encrypted = encryptBytes(
            plainBytes = plaintext.toByteArray(Charsets.UTF_8),
            myPrivateKeyBase64 = myPrivateKeyBase64,
            peerPublicKeyBase64 = peerPublicKeyBase64
        )
        return Base64.getEncoder().encodeToString(encrypted)
    }

    fun decryptText(
        cipherBase64: String,
        myPrivateKeyBase64: String,
        peerPublicKeyBase64: String
    ): String {
        val raw = Base64.getDecoder().decode(cipherBase64)
        val plain = decryptBytes(
            cipherWithIv = raw,
            myPrivateKeyBase64 = myPrivateKeyBase64,
            peerPublicKeyBase64 = peerPublicKeyBase64
        )
        return plain.toString(Charsets.UTF_8)
    }

    fun encryptBytes(
        plainBytes: ByteArray,
        myPrivateKeyBase64: String,
        peerPublicKeyBase64: String
    ): ByteArray {
        val secretKey = deriveAesKey(myPrivateKeyBase64, peerPublicKeyBase64)
        val iv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherText = cipher.doFinal(plainBytes)
        return ByteArray(iv.size + cipherText.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(cipherText, 0, this, iv.size, cipherText.size)
        }
    }

    fun decryptBytes(
        cipherWithIv: ByteArray,
        myPrivateKeyBase64: String,
        peerPublicKeyBase64: String
    ): ByteArray {
        require(cipherWithIv.size > GCM_IV_LENGTH) { "Invalid encrypted payload length" }
        val iv = cipherWithIv.copyOfRange(0, GCM_IV_LENGTH)
        val cipherText = cipherWithIv.copyOfRange(GCM_IV_LENGTH, cipherWithIv.size)
        val secretKey = deriveAesKey(myPrivateKeyBase64, peerPublicKeyBase64)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    private fun deriveAesKey(
        myPrivateKeyBase64: String,
        peerPublicKeyBase64: String
    ): SecretKeySpec {
        val privateKey = decodePrivateKey(myPrivateKeyBase64)
        val peerPublicKey = decodePublicKey(peerPublicKeyBase64)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(privateKey)
        agreement.doPhase(peerPublicKey, true)
        val sharedSecret = agreement.generateSecret()

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(KDF_DOMAIN.toByteArray(Charsets.UTF_8))
        digest.update(sharedSecret)
        return SecretKeySpec(digest.digest(), "AES")
    }

    private fun decodePrivateKey(base64: String): PrivateKey {
        val bytes = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }

    private fun decodePublicKey(base64: String): PublicKey {
        val bytes = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }
}
