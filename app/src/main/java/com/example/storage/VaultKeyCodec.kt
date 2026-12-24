package com.example.storage

import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Wrapped per-file key: ECIES (ephemeral ECDH P-256, HKDF-SHA256, AES-256-GCM). */
class WrappedFileKey(val ephemeralPublic: ByteArray, val iv: ByteArray, val wrapped: ByteArray)

/**
 * Pure javax.crypto helpers for the vault key model. No Android dependencies so it is unit-testable.
 */
object VaultKeyCodec {
    private const val CURVE = "secp256r1"
    const val IV_LEN = 12
    const val TAG_BITS = 128
    const val FILE_KEY_BYTES = 32
    const val SALT_BYTES = 16
    private val FILE_KEY_INFO = "SGSEAL02 file key".toByteArray(Charsets.US_ASCII)

    val random: SecureRandom by lazy { SecureRandom() }

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    fun generateKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec(CURVE), random)
        return gen.generateKeyPair()
    }

    fun decodePublic(bytes: ByteArray): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))

    fun decodePrivate(bytes: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))

    /** Short identifier of a public key, stored in sealed headers. */
    fun keyId(publicEncoded: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(publicEncoded).copyOf(8)

    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int = 32): ByteArray {
        require(length in 1..255 * 32)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(if (salt.isEmpty()) ByteArray(32) else salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val out = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val n = minOf(t.size, length - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n
            counter++
        }
        prk.fill(0)
        return out
    }

    fun pbkdf2(pin: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** AES-256-GCM with a fresh random IV. Returns iv || ciphertext+tag. */
    fun aesGcmEncrypt(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val iv = randomBytes(IV_LEN)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plain)
        return iv + ct
    }

    @Throws(IOException::class)
    fun aesGcmDecrypt(key: ByteArray, blob: ByteArray, aad: ByteArray): ByteArray {
        if (blob.size < IV_LEN + TAG_BITS / 8) throw IOException("Corrupt key blob")
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, blob, 0, IV_LEN)
            )
            cipher.updateAAD(aad)
            return cipher.doFinal(blob, IV_LEN, blob.size - IV_LEN)
        } catch (e: GeneralSecurityException) {
            throw IOException("Key blob authentication failed", e)
        }
    }

    /**
     * Encrypts [fileKey] to [recipient]. [aadFor] receives the encoded ephemeral public key and
     * returns the AAD that binds the wrap to the sealed header.
     */
    fun wrapFileKey(fileKey: ByteArray, recipient: PublicKey, aadFor: (ByteArray) -> ByteArray): WrappedFileKey {
        val eph = generateKeyPair()
        val ephPublic = eph.public.encoded
        val aad = aadFor(ephPublic)
        val kek = deriveKek(eph.private, recipient, ephPublic, recipient.encoded)
        try {
            val iv = randomBytes(IV_LEN)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(aad)
            return WrappedFileKey(ephPublic, iv, cipher.doFinal(fileKey))
        } finally {
            kek.fill(0)
        }
    }

    @Throws(IOException::class)
    fun unwrapFileKey(
        wrapped: WrappedFileKey,
        privateKey: PrivateKey,
        recipientPublicEncoded: ByteArray,
        aad: ByteArray
    ): ByteArray {
        try {
            val ephPublic = decodePublic(wrapped.ephemeralPublic)
            val kek = deriveKek(privateKey, ephPublic, wrapped.ephemeralPublic, recipientPublicEncoded)
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(TAG_BITS, wrapped.iv))
                cipher.updateAAD(aad)
                val key = cipher.doFinal(wrapped.wrapped)
                if (key.size != FILE_KEY_BYTES) throw IOException("Corrupt file key")
                return key
            } finally {
                kek.fill(0)
            }
        } catch (e: GeneralSecurityException) {
            throw IOException("File key unwrap failed", e)
        }
    }

    private fun deriveKek(
        ownPrivate: PrivateKey,
        peerPublic: PublicKey,
        ephPublicEncoded: ByteArray,
        recipientPublicEncoded: ByteArray
    ): ByteArray {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(ownPrivate)
        ka.doPhase(peerPublic, true)
        val shared = ka.generateSecret()
        val info = ByteBuffer.allocate(FILE_KEY_INFO.size + 8)
            .put(FILE_KEY_INFO)
            .put(keyId(recipientPublicEncoded))
            .array()
        try {
            return hkdfSha256(shared, ephPublicEncoded, info)
        } finally {
            shared.fill(0)
        }
    }
}
