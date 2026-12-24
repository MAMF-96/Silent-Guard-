package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Log
import androidx.annotation.VisibleForTesting
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Device-bound key operations used for PIN verification:
 * - [pepper]: HMAC-SHA256 with a non-exportable key, applied to the PIN before PBKDF2.
 * - [seal]/[open]: AES-GCM for the single security record.
 */
interface PinKeyMaterial {
    fun pepper(input: ByteArray): ByteArray
    fun seal(plain: ByteArray): ByteArray
    fun open(sealed: ByteArray): ByteArray
}

/** Android Keystore implementation. Keys are StrongBox-backed when the device has StrongBox. */
class KeystorePinKeyMaterial : PinKeyMaterial {

    private companion object {
        const val TAG = "PinKeyMaterial"
        const val PROVIDER = "AndroidKeyStore"
        const val HMAC_ALIAS = "sg_k1"
        const val SEAL_ALIAS = "sg_k2"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }

    private val lock = Any()

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun existingKey(alias: String): SecretKey? =
        (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey

    private fun generate(
        alias: String,
        algorithm: String,
        purposes: Int,
        configure: (KeyGenParameterSpec.Builder) -> Unit
    ): SecretKey {
        fun build(strongBox: Boolean): KeyGenParameterSpec {
            val builder = KeyGenParameterSpec.Builder(alias, purposes)
            configure(builder)
            if (strongBox) builder.setIsStrongBoxBacked(true)
            return builder.build()
        }
        return try {
            KeyGenerator.getInstance(algorithm, PROVIDER).apply { init(build(strongBox = true)) }.generateKey()
        } catch (e: StrongBoxUnavailableException) {
            Log.i(TAG, "StrongBox unavailable, using TEE key")
            KeyGenerator.getInstance(algorithm, PROVIDER).apply { init(build(strongBox = false)) }.generateKey()
        }
    }

    private fun hmacKey(): SecretKey = synchronized(lock) {
        existingKey(HMAC_ALIAS) ?: generate(
            HMAC_ALIAS,
            KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
            KeyProperties.PURPOSE_SIGN
        ) { }
    }

    private fun sealKey(): SecretKey = synchronized(lock) {
        existingKey(SEAL_ALIAS) ?: generate(
            SEAL_ALIAS,
            KeyProperties.KEY_ALGORITHM_AES,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ) { builder ->
            builder.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
        }
    }

    override fun pepper(input: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(hmacKey())
        return mac.doFinal(input)
    }

    override fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, sealKey())
        val iv = cipher.iv
        require(iv.size == GCM_IV_BYTES) { "Unexpected IV size" }
        return iv + cipher.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        require(sealed.size > GCM_IV_BYTES) { "Sealed record too short" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            sealKey(),
            GCMParameterSpec(GCM_TAG_BITS, sealed, 0, GCM_IV_BYTES)
        )
        return cipher.doFinal(sealed, GCM_IV_BYTES, sealed.size - GCM_IV_BYTES)
    }
}

/** In-memory software keys. Unit tests only (Robolectric has no AndroidKeyStore). */
@VisibleForTesting
class SoftwarePinKeyMaterial(
    hmacKeyBytes: ByteArray = randomBytes(32),
    sealKeyBytes: ByteArray = randomBytes(32)
) : PinKeyMaterial {

    private val hmacKey = SecretKeySpec(hmacKeyBytes, "HmacSHA256")
    private val sealKey = SecretKeySpec(sealKeyBytes, "AES")
    private val random = SecureRandom()

    override fun pepper(input: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(hmacKey) }.doFinal(input)

    override fun seal(plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, sealKey, GCMParameterSpec(128, iv))
        return iv + cipher.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, sealKey, GCMParameterSpec(128, sealed, 0, 12))
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    private companion object {
        fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }
    }
}
