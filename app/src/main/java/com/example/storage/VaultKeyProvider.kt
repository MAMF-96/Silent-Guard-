package com.example.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Supplies the AES-256 key that protects vault media. */
interface VaultKeyProvider {
    fun getOrCreateKey(): SecretKey

    /** Irrevocably destroys the key (crypto-shredding). Must never throw. */
    fun destroyKey()
}

/** Key lives in the Android Keystore (hardware-backed where available); it never leaves it. */
class AndroidKeystoreKeyProvider : VaultKeyProvider {

    @Synchronized
    override fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        gen.init(spec)
        return gen.generateKey()
    }

    @Synchronized
    override fun destroyKey() {
        try {
            val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
        } catch (_: Exception) {
            // Keystore unavailable (e.g. unit tests): nothing to destroy.
        }
    }

    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val ALIAS = "silent_guard_vault_key_v1"
    }
}
