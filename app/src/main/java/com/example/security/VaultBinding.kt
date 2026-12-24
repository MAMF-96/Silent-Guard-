package com.example.security

import android.content.Context
import android.util.Log
import com.example.storage.VaultCrypto
import javax.crypto.Cipher

/** The vault key operations the security layer drives. Pluggable so tests run without the Keystore. */
interface VaultBinding {
    fun isUnlocked(): Boolean
    fun unlockWithPin(context: Context, pin: CharArray): Boolean
    fun unlockWithoutPin(context: Context): Boolean
    fun lock()
    fun onPinChanged(context: Context, newPin: CharArray?): Boolean
    fun createBiometricEnrollCipher(context: Context): Cipher?
    fun completeBiometricEnroll(context: Context, cipher: Cipher): Boolean
    fun createBiometricUnlockCipher(context: Context): Cipher?
    fun unlockWithBiometricCipher(context: Context, cipher: Cipher): Boolean
    fun clearBiometric(context: Context)
}

/** Delegates to [VaultCrypto]. Any exception is logged and reported as failure. */
object VaultCryptoBinding : VaultBinding {
    private const val TAG = "VaultBinding"

    private inline fun <T> guard(fallback: T, what: String, block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        Log.w(TAG, "$what failed: ${e.javaClass.simpleName}")
        fallback
    }

    override fun isUnlocked(): Boolean = guard(false, "isUnlocked") { VaultCrypto.isUnlocked() }
    override fun unlockWithPin(context: Context, pin: CharArray): Boolean =
        guard(false, "unlockWithPin") { VaultCrypto.unlockWithPin(context, pin) }
    override fun unlockWithoutPin(context: Context): Boolean =
        guard(false, "unlockWithoutPin") { VaultCrypto.unlockWithoutPin(context) }
    override fun lock() = guard(Unit, "lock") { VaultCrypto.lock() }
    override fun onPinChanged(context: Context, newPin: CharArray?): Boolean =
        guard(false, "onPinChanged") { VaultCrypto.onPinChanged(context, newPin) }
    override fun createBiometricEnrollCipher(context: Context): Cipher? =
        guard(null, "createBiometricEnrollCipher") { VaultCrypto.createBiometricEnrollCipher(context) }
    override fun completeBiometricEnroll(context: Context, cipher: Cipher): Boolean =
        guard(false, "completeBiometricEnroll") { VaultCrypto.completeBiometricEnroll(context, cipher) }
    override fun createBiometricUnlockCipher(context: Context): Cipher? =
        guard(null, "createBiometricUnlockCipher") { VaultCrypto.createBiometricUnlockCipher(context) }
    override fun unlockWithBiometricCipher(context: Context, cipher: Cipher): Boolean =
        guard(false, "unlockWithBiometricCipher") { VaultCrypto.unlockWithBiometricCipher(context, cipher) }
    override fun clearBiometric(context: Context) = guard(Unit, "clearBiometric") { VaultCrypto.clearBiometric(context) }
}
