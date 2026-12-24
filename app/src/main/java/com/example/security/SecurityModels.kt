package com.example.security

/** Which credential a PIN slot belongs to. Only ever stored inside the sealed security record. */
enum class PinRole(val code: Int) {
    REAL(1),
    DECOY(2),
    PANIC(3);

    companion object {
        fun fromCode(code: Int): PinRole? = entries.firstOrNull { it.code == code }
    }
}

/** A stored PIN verifier. */
sealed interface PinHash {

    /** Current format: PBKDF2 over a Keystore HMAC of the PIN, so guessing only works on this device. */
    class Peppered(val salt: ByteArray, val iterations: Int, val hash: ByteArray) : PinHash

    /** Older "pbkdf2$iterations$salt$hash" string without a hardware pepper. Re-hashed on next entry. */
    @JvmInline
    value class LegacyPbkdf2(val encoded: String) : PinHash

    /** Oldest unsalted SHA-256 hex digest. Re-hashed on next entry. */
    @JvmInline
    value class LegacySha256(val hex: String) : PinHash

    val needsMigration: Boolean get() = this !is Peppered

    companion object {
        /** Parses a hash string from the old labelled preference keys; null when absent. */
        fun parseLegacy(stored: String?): PinHash? {
            val value = stored?.trim().orEmpty()
            return when {
                value.isEmpty() -> null
                value.startsWith("pbkdf2$") -> LegacyPbkdf2(value)
                else -> LegacySha256(value.lowercase())
            }
        }
    }
}

/** App lock configuration. A lock can only exist together with a real PIN. */
sealed interface AppLock {
    data object Disabled : AppLock
    data class Enabled(val biometric: Boolean, val vaultOnly: Boolean) : AppLock
}

/** Non-secret snapshot of the security configuration, safe to expose to the UI. */
data class SecurityState(
    val appLock: AppLock = AppLock.Disabled,
    val hasRealPin: Boolean = false,
    val hasDecoyPin: Boolean = false,
    val hasPanicPin: Boolean = false,
    /** True when the stored record exists but could not be read; the app then stays locked. */
    val unreadable: Boolean = false
) {
    val appLockEnabled: Boolean get() = appLock is AppLock.Enabled
    val lockVaultOnly: Boolean get() = (appLock as? AppLock.Enabled)?.vaultOnly == true
    val biometricEnabled: Boolean get() = (appLock as? AppLock.Enabled)?.biometric == true
}

enum class UnlockMode { REAL, DECOY }

/** Outcome of a PIN entry on the lock screen or calculator. */
sealed interface PinResult {
    data class Unlocked(val mode: UnlockMode) : PinResult
    /** The panic PIN was entered: vault keys destroyed, UI behaves like the decoy. */
    data object PanicWiped : PinResult
    data class Failed(val attemptsBeforeLockout: Int) : PinResult
    data class LockedOut(val remainingMs: Long) : PinResult
}

/** Result of a change to the security configuration. */
sealed interface SecurityChange {
    data object Ok : SecurityChange
    /** The change was not allowed (wrong session, collision, invalid input). Nothing was written. */
    data class Refused(val message: String) : SecurityChange
    /** Storage or key failure. The previous configuration is still in force. */
    data class Failed(val message: String) : SecurityChange
}

/**
 * Opaque proof that the current real PIN was just verified. Issued by
 * [AppSecurityManager.verifyCurrentRealPin], single use, expires after a few minutes.
 * Carries no PIN material.
 */
class VerifiedPin internal constructor(internal val id: Long) {
    override fun toString(): String = "VerifiedPin(***)"

    companion object {
        /** Used when no real PIN is configured, so there is nothing to verify. */
        val NotRequired: VerifiedPin = VerifiedPin(0L)
    }
}
