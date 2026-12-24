package com.example.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Log
import java.io.IOException
import java.security.KeyStore
import java.security.Security
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Device-bound key operations for the vault. Production uses the Android Keystore; unit tests
 * (no AndroidKeyStore provider) use [InMemoryVaultKeyStore].
 */
interface VaultKeyStore {
    /** HMAC-SHA256 of [input] with a non-exportable key. Null when absent and [create] is false. */
    fun pepper(input: ByteArray, create: Boolean): ByteArray?

    /** AES-GCM cipher in encrypt mode for the device wrap key (created if missing). */
    fun deviceEncryptCipher(): Cipher

    /** AES-GCM cipher in decrypt mode for the device wrap key, or null when the key is missing. */
    fun deviceDecryptCipher(iv: ByteArray): Cipher?

    /** Recreates the biometric key and returns an encrypt cipher that needs user authentication. */
    fun biometricEncryptCipher(): Cipher?

    /** Decrypt cipher for the biometric key; null when missing or invalidated by a new enrollment. */
    fun biometricDecryptCipher(iv: ByteArray): Cipher?

    fun deleteBiometricKey()

    /** The AES key that protects version 1 sealed files, or null. Never created. */
    fun legacyVaultKey(): SecretKey?

    /** Deletes the version 1 key. Returns true when it is gone. */
    fun deleteLegacyVaultKey(): Boolean

    /** Deletes every vault key. Returns true only when all of them are verified gone. */
    fun deleteAll(): Boolean
}

class AndroidKeystoreVaultKeyStore : VaultKeyStore {

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun existing(alias: String): SecretKey? = keyStore().getKey(alias, null) as? SecretKey

    private fun generate(
        algorithm: String,
        strongBoxAllowed: Boolean,
        spec: (Boolean) -> KeyGenParameterSpec
    ): SecretKey {
        if (strongBoxAllowed) {
            try {
                return KeyGenerator.getInstance(algorithm, PROVIDER).apply { init(spec(true)) }.generateKey()
            } catch (_: StrongBoxUnavailableException) {
                // Fall through to the TEE.
            }
        }
        return KeyGenerator.getInstance(algorithm, PROVIDER).apply { init(spec(false)) }.generateKey()
    }

    @Synchronized
    override fun pepper(input: ByteArray, create: Boolean): ByteArray? {
        val key = existing(PEPPER_ALIAS) ?: if (create) {
            generate(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, strongBoxAllowed = true) { strongBox ->
                KeyGenParameterSpec.Builder(PEPPER_ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .apply { if (strongBox) setIsStrongBoxBacked(true) }
                    .build()
            }
        } else {
            return null
        }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(input)
    }

    private fun aesSpec(alias: String, strongBox: Boolean, biometric: Boolean): KeyGenParameterSpec {
        val b = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (biometric) {
            b.setUserAuthenticationRequired(true)
            b.setInvalidatedByBiometricEnrollment(true)
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        if (strongBox) b.setIsStrongBoxBacked(true)
        return b.build()
    }

    @Synchronized
    override fun deviceEncryptCipher(): Cipher {
        val key = existing(WRAP_ALIAS) ?: generate(KeyProperties.KEY_ALGORITHM_AES, strongBoxAllowed = true) {
            aesSpec(WRAP_ALIAS, it, biometric = false)
        }
        return Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    @Synchronized
    override fun deviceDecryptCipher(iv: ByteArray): Cipher? {
        val key = existing(WRAP_ALIAS) ?: return null
        return Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }

    @Synchronized
    override fun biometricEncryptCipher(): Cipher? {
        return try {
            val ks = keyStore()
            if (ks.containsAlias(BIO_ALIAS)) ks.deleteEntry(BIO_ALIAS)
            // StrongBox is skipped: user-auth keys there are slow and not needed for this wrap.
            val key = generate(KeyProperties.KEY_ALGORITHM_AES, strongBoxAllowed = false) {
                aesSpec(BIO_ALIAS, it, biometric = true)
            }
            Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key) }
        } catch (e: Exception) {
            Log.w(TAG, "Biometric key unavailable", e)
            null
        }
    }

    @Synchronized
    override fun biometricDecryptCipher(iv: ByteArray): Cipher? {
        return try {
            val key = existing(BIO_ALIAS) ?: return null
            Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteBiometricKey()
            null
        } catch (e: Exception) {
            Log.w(TAG, "Biometric key unusable", e)
            null
        }
    }

    @Synchronized
    override fun deleteBiometricKey() {
        try {
            val ks = keyStore()
            if (ks.containsAlias(BIO_ALIAS)) ks.deleteEntry(BIO_ALIAS)
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete biometric key", e)
        }
    }

    @Synchronized
    override fun legacyVaultKey(): SecretKey? = existing(LEGACY_ALIAS)

    @Synchronized
    override fun deleteLegacyVaultKey(): Boolean = deleteAliases(listOf(LEGACY_ALIAS))

    @Synchronized
    override fun deleteAll(): Boolean = deleteAliases(listOf(LEGACY_ALIAS, WRAP_ALIAS, PEPPER_ALIAS, BIO_ALIAS))

    private fun deleteAliases(aliases: List<String>): Boolean {
        var ok = true
        val ks = try {
            keyStore()
        } catch (e: Exception) {
            Log.e(TAG, "Keystore unavailable; keys not destroyed", e)
            return false
        }
        for (alias in aliases) {
            try {
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
                if (keyStore().containsAlias(alias)) {
                    ok = false
                    Log.e(TAG, "Key still present after delete")
                }
            } catch (e: Exception) {
                ok = false
                Log.e(TAG, "Key delete failed", e)
            }
        }
        return ok
    }

    companion object {
        private const val TAG = "VaultKeyStore"
        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        const val LEGACY_ALIAS = "silent_guard_vault_key_v1"
        private const val WRAP_ALIAS = "silent_guard_vault_wrap_v2"
        private const val PEPPER_ALIAS = "silent_guard_vault_pepper_v2"
        private const val BIO_ALIAS = "silent_guard_vault_bio_v2"

        fun isAvailable(): Boolean = try {
            Security.getProvider(PROVIDER) != null
        } catch (_: Exception) {
            false
        }
    }
}

/** Software keys held in memory. For unit tests and environments without AndroidKeyStore. */
class InMemoryVaultKeyStore : VaultKeyStore {
    private var pepperKey: SecretKey? = null
    private var wrapKey: SecretKey? = null
    private var bioKey: SecretKey? = null

    /** Settable so tests can simulate version 1 files. */
    @Volatile
    var legacyKey: SecretKey? = null

    private fun aes(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Synchronized
    override fun pepper(input: ByteArray, create: Boolean): ByteArray? {
        val key = pepperKey ?: if (create) {
            KeyGenerator.getInstance("HmacSHA256").generateKey().also { pepperKey = it }
        } else {
            return null
        }
        return Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(input)
    }

    @Synchronized
    override fun deviceEncryptCipher(): Cipher {
        val key = wrapKey ?: aes().also { wrapKey = it }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, VaultKeyCodec.randomBytes(12)))
        }
    }

    @Synchronized
    override fun deviceDecryptCipher(iv: ByteArray): Cipher? {
        val key = wrapKey ?: return null
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }

    @Synchronized
    override fun biometricEncryptCipher(): Cipher? {
        val key = aes().also { bioKey = it }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, VaultKeyCodec.randomBytes(12)))
        }
    }

    @Synchronized
    override fun biometricDecryptCipher(iv: ByteArray): Cipher? {
        val key = bioKey ?: return null
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }

    @Synchronized
    override fun deleteBiometricKey() {
        bioKey = null
    }

    override fun legacyVaultKey(): SecretKey? = legacyKey

    override fun deleteLegacyVaultKey(): Boolean {
        legacyKey = null
        return true
    }

    @Synchronized
    override fun deleteAll(): Boolean {
        pepperKey = null
        wrapKey = null
        bioKey = null
        legacyKey = null
        return true
    }
}

/** Thrown when a key operation is refused because a panic wipe is in progress. */
class WipeInProgressException : IOException("Vault wipe in progress")
