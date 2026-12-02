package com.example.security

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.provider.Settings
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object AppSecurityManager {

    private const val TAG = "AppSecurityManager"

    private const val FAST_CACHE_PREFS = "security_fast_cache"
    private const val LOCKOUT_PREFS = "security_lockout_state"

    private const val KEY_PIN_HASH = "pin_code_hash"
    private const val KEY_DECOY_HASH = "decoy_pin_code_hash"
    private const val KEY_PANIC_HASH = "panic_pin_code_hash"

    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKOUT_UNTIL = "lockout_until_ms"
    private const val KEY_LOCKOUT_SET_AT = "lockout_set_at_ms"

    // --- PIN hashing parameters (S5) ---
    private const val HASH_PREFIX = "pbkdf2"
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val PBKDF2_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val DERIVED_KEY_BITS = 256
    private const val LEGACY_SALT = "silent_guard_salt_"

    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 8

    // --- Failed-attempt lockout policy (S3) ---
    /** Number of wrong PINs tolerated before the first lockout. */
    const val FREE_ATTEMPTS = 5
    private const val BASE_LOCKOUT_MS = 30_000L
    private const val MAX_LOCKOUT_MS = 15 * 60_000L

    private val secureRandom = SecureRandom()
    private val lockoutLock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _isBiometricAvailable = MutableStateFlow(false)
    val isBiometricAvailable: StateFlow<Boolean> = _isBiometricAvailable.asStateFlow()

    private val _biometricStatusMessage = MutableStateFlow("Checking biometric availability...")
    val biometricStatusMessage: StateFlow<String> = _biometricStatusMessage.asStateFlow()

    private val _pinConfiguredState = MutableStateFlow(false)
    val pinConfiguredState: StateFlow<Boolean> = _pinConfiguredState.asStateFlow()

    private val _isDecoyMode = MutableStateFlow(false)
    val isDecoyMode: StateFlow<Boolean> = _isDecoyMode.asStateFlow()

    /** Vault-only lock mode: true while the vault has been unlocked in the current foreground session. */
    private val _isVaultSessionUnlocked = MutableStateFlow(false)
    val isVaultSessionUnlocked: StateFlow<Boolean> = _isVaultSessionUnlocked.asStateFlow()

    private var cancellationSignal: CancellationSignal? = null

    // Immediate in-memory fast cache
    @Volatile
    private var inMemoryPinHash: String? = null
    @Volatile
    private var inMemoryDecoyPinHash: String? = null
    @Volatile
    private var inMemoryPanicPinHash: String? = null
    @Volatile
    private var inMemoryLockConfigured: Boolean? = null

    private fun fastCache(context: Context) =
        context.getSharedPreferences(FAST_CACHE_PREFS, Context.MODE_PRIVATE)

    private fun lockoutPrefs(context: Context) =
        context.getSharedPreferences(LOCKOUT_PREFS, Context.MODE_PRIVATE)

    fun setCachedPin(
        context: Context,
        hash: String,
        appLockEnabled: Boolean,
        lockVaultOnly: Boolean = false,
        biometricEnabled: Boolean = false
    ) {
        val existingHash = getCachedPinHash(context)
        val finalHash = if (hash.isNotBlank()) hash else existingHash
        if (finalHash.isNotBlank()) {
            inMemoryPinHash = finalHash
        }
        _pinConfiguredState.value = finalHash.isNotBlank()
        val configured = appLockEnabled && (finalHash.isNotBlank() || biometricEnabled) && !lockVaultOnly
        inMemoryLockConfigured = configured
        if (!configured) {
            _isLocked.value = false
        }
        try {
            val editor = fastCache(context).edit()
                .putBoolean("app_lock_enabled", appLockEnabled)
                .putBoolean("lock_vault_only", lockVaultOnly)
                .putBoolean("biometric_unlock_enabled", biometricEnabled)
            if (hash.isNotBlank()) {
                editor.putString(KEY_PIN_HASH, hash)
            }
            editor.commit()
        } catch (_: Exception) {}
    }

    fun clearPin(context: Context) {
        inMemoryPinHash = ""
        _pinConfiguredState.value = false
        _isLocked.value = false
        inMemoryLockConfigured = false
        try {
            fastCache(context).edit()
                .putString(KEY_PIN_HASH, "")
                .putBoolean("app_lock_enabled", false)
                .commit()
        } catch (_: Exception) {}
    }

    fun getCachedPinHash(context: Context): String {
        inMemoryPinHash?.let { if (it.isNotBlank()) return it }
        return try {
            val hash = fastCache(context).getString(KEY_PIN_HASH, "") ?: ""
            if (hash.isNotBlank()) {
                inMemoryPinHash = hash
            }
            hash
        } catch (_: Exception) {
            ""
        }
    }

    fun hasPinConfigured(context: Context): Boolean {
        if (!inMemoryPinHash.isNullOrBlank()) return true
        return getCachedPinHash(context).isNotBlank()
    }

    fun hasPinOrLockConfigured(context: Context): Boolean {
        return try {
            val sp = fastCache(context)
            val lockEnabled = sp.getBoolean("app_lock_enabled", false)
            if (!lockEnabled) return false

            val vaultOnly = sp.getBoolean("lock_vault_only", false)
            if (vaultOnly) return false

            val hash = sp.getString(KEY_PIN_HASH, "") ?: ""
            // Strict PIN tie: Lock cannot exist without a stored PIN
            hash.isNotBlank() || inMemoryPinHash?.isNotBlank() == true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Biometric availability (S2): only Class 3 / BIOMETRIC_STRONG sensors count.
     * Device credential (screen lock PIN/pattern) and weak biometrics are never accepted.
     */
    fun checkBiometricAvailability(context: Context) {
        try {
            val bm = context.getSystemService(BiometricManager::class.java)
            if (bm == null) {
                _isBiometricAvailable.value = false
                _biometricStatusMessage.value = "Biometric service unavailable"
                return
            }

            val strongResult = try {
                bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            } catch (se: SecurityException) {
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
            }

            when (strongResult) {
                BiometricManager.BIOMETRIC_SUCCESS -> {
                    _isBiometricAvailable.value = true
                    _biometricStatusMessage.value = "Strong biometric unlock ready (Fingerprint/Face)"
                }
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "No strong biometric enrolled in device Settings (use PIN)"
                }
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "No strong biometric hardware available (use PIN)"
                }
                else -> {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "Strong biometrics not available on this device"
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Biometric check exception", t)
            _isBiometricAvailable.value = false
            _biometricStatusMessage.value = "Biometric check unavailable"
        }
    }

    fun openBiometricEnrollment(context: Context) {
        try {
            val enrollIntent = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                )
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(enrollIntent)
        } catch (_: Exception) {
            try {
                val fallbackIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(fallbackIntent)
            } catch (e: Exception) {
                Log.w(TAG, "Could not open security settings", e)
            }
        }
    }

    fun initLockState(context: Context, preferencesRepository: PreferencesRepository) {
        // Immediate synchronous fast-cache check
        val configured = hasPinOrLockConfigured(context)
        _isLocked.value = configured
        _pinConfiguredState.value = hasPinConfigured(context)

        // Asynchronous DataStore sync & cache backfill
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = preferencesRepository.userSettingsFlow.first()
                val cached = getCachedPinHash(context)
                val effectiveHash = if (settings.pinCodeHash.isNotBlank()) settings.pinCodeHash else cached

                if (effectiveHash.isBlank()) {
                    // Bypass lock screen on launch if no PIN exists
                    _isLocked.value = false
                    _pinConfiguredState.value = false
                    if (settings.appLockEnabled) {
                        preferencesRepository.setAppLockEnabled(false)
                    }
                    setCachedPin(
                        context = context,
                        hash = "",
                        appLockEnabled = false,
                        lockVaultOnly = false,
                        biometricEnabled = false
                    )
                } else {
                    setCachedPin(
                        context = context,
                        hash = effectiveHash,
                        appLockEnabled = settings.appLockEnabled,
                        lockVaultOnly = settings.lockVaultOnly,
                        biometricEnabled = settings.biometricUnlockEnabled
                    )
                    if (settings.decoyPinCodeHash.isNotBlank()) {
                        setCachedDecoyPin(context, settings.decoyPinCodeHash)
                    }
                    if (settings.panicPinCodeHash.isNotBlank()) {
                        setCachedPanicPin(context, settings.panicPinCodeHash)
                    }
                    _isLocked.value = settings.appLockEnabled && !settings.lockVaultOnly
                    _pinConfiguredState.value = true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed reading settings for lock state", e)
            }
        }
    }

    fun setCachedDecoyPin(context: Context, hash: String) {
        inMemoryDecoyPinHash = hash
        try {
            fastCache(context).edit().putString(KEY_DECOY_HASH, hash).commit()
        } catch (_: Exception) {}
    }

    fun getCachedDecoyPinHash(context: Context): String {
        inMemoryDecoyPinHash?.let { if (it.isNotBlank()) return it }
        return try {
            val hash = fastCache(context).getString(KEY_DECOY_HASH, "") ?: ""
            if (hash.isNotBlank()) {
                inMemoryDecoyPinHash = hash
            }
            hash
        } catch (_: Exception) {
            ""
        }
    }

    fun setCachedPanicPin(context: Context, hash: String) {
        inMemoryPanicPinHash = hash
        try {
            fastCache(context).edit().putString(KEY_PANIC_HASH, hash).commit()
        } catch (_: Exception) {}
    }

    fun getCachedPanicPinHash(context: Context): String {
        inMemoryPanicPinHash?.let { if (it.isNotBlank()) return it }
        return try {
            val hash = fastCache(context).getString(KEY_PANIC_HASH, "") ?: ""
            if (hash.isNotBlank()) {
                inMemoryPanicPinHash = hash
            }
            hash
        } catch (_: Exception) {
            ""
        }
    }

    // ---------------------------------------------------------------------
    // PIN hashing (S5): PBKDF2WithHmacSHA256, random per-PIN salt.
    // Stored format: "pbkdf2$<iterations>$<saltB64>$<hashB64>"
    // ---------------------------------------------------------------------

    /** True for a 4-8 digit numeric PIN. */
    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }

    /** Produces a new salted PBKDF2 hash string. Slow by design (120k iterations): call off the main thread. */
    fun hashPin(pin: String): String {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = pbkdf2(pin, salt, PBKDF2_ITERATIONS, DERIVED_KEY_BITS)
        val encoder = Base64.getEncoder()
        return HASH_PREFIX + "$" + PBKDF2_ITERATIONS + "$" +
            encoder.encodeToString(salt) + "$" + encoder.encodeToString(derived)
    }

    /** True when [storedHash] uses the old unsalted SHA-256 format and should be re-hashed. */
    fun isLegacyHash(storedHash: String): Boolean =
        storedHash.isNotBlank() && !storedHash.startsWith(HASH_PREFIX + "$")

    /** Constant-time verification against either the PBKDF2 format or the legacy SHA-256 format. */
    fun verifyPin(enteredPin: String, storedHash: String): Boolean {
        if (enteredPin.isBlank() || storedHash.isBlank()) return false
        return try {
            if (storedHash.startsWith(HASH_PREFIX + "$")) {
                val parts = storedHash.split('$')
                if (parts.size != 4) return false
                val iterations = parts[1].toIntOrNull() ?: return false
                if (iterations < 1 || iterations > 5_000_000) return false
                val decoder = Base64.getDecoder()
                val salt = decoder.decode(parts[2])
                val expected = decoder.decode(parts[3])
                if (salt.isEmpty() || expected.isEmpty()) return false
                val actual = pbkdf2(enteredPin, salt, iterations, expected.size * 8)
                MessageDigest.isEqual(actual, expected)
            } else {
                val computed = legacyHash(enteredPin)
                MessageDigest.isEqual(
                    computed.toByteArray(Charsets.US_ASCII),
                    storedHash.lowercase().toByteArray(Charsets.US_ASCII)
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "PIN verification error")
            false
        }
    }

    private fun pbkdf2(pin: String, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, keyBits)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun legacyHash(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest((LEGACY_SALT + pin).toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }

    private enum class PinSlot(val prefKey: String) {
        REAL(KEY_PIN_HASH),
        DECOY(KEY_DECOY_HASH),
        PANIC(KEY_PANIC_HASH)
    }

    /**
     * Re-hashes a legacy SHA-256 hash with PBKDF2 after a successful match and persists it
     * to the in-memory cache, the SharedPreferences fast cache and DataStore.
     */
    private fun migrateLegacyHashIfNeeded(context: Context, slot: PinSlot, pin: String, oldHash: String) {
        if (!isLegacyHash(oldHash)) return
        try {
            val newHash = hashPin(pin)
            when (slot) {
                PinSlot.REAL -> inMemoryPinHash = newHash
                PinSlot.DECOY -> inMemoryDecoyPinHash = newHash
                PinSlot.PANIC -> inMemoryPanicPinHash = newHash
            }
            fastCache(context).edit().putString(slot.prefKey, newHash).commit()
            val appContext = context.applicationContext ?: context
            ioScope.launch {
                try {
                    val key = stringPreferencesKey(slot.prefKey)
                    appContext.dataStore.edit { prefs ->
                        val current = prefs[key] ?: ""
                        if (current.isBlank() || current == oldHash) {
                            prefs[key] = newHash
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to persist migrated PIN hash", e)
                }
            }
            Log.i(TAG, "Legacy PIN hash migrated to PBKDF2")
        } catch (e: Exception) {
            Log.w(TAG, "Legacy PIN hash migration failed", e)
        }
    }

    // ---------------------------------------------------------------------
    // Persistent failed-attempt counter & escalating lockout (S3)
    // ---------------------------------------------------------------------

    /** Lockout duration applied after [failures] consecutive wrong PINs (0 = no lockout). */
    fun lockoutDurationForFailures(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0L
        val exponent = (failures - FREE_ATTEMPTS).coerceAtMost(10)
        return (BASE_LOCKOUT_MS shl exponent).coerceAtMost(MAX_LOCKOUT_MS)
    }

    fun getFailedAttemptCount(context: Context): Int = try {
        lockoutPrefs(context).getInt(KEY_FAILED_ATTEMPTS, 0)
    } catch (_: Exception) {
        0
    }

    /** Milliseconds until PIN entry is allowed again; 0 when not locked out. Survives restarts. */
    fun getLockoutRemainingMs(context: Context): Long = synchronized(lockoutLock) {
        try {
            val sp = lockoutPrefs(context)
            var until = sp.getLong(KEY_LOCKOUT_UNTIL, 0L)
            if (until <= 0L) {
                0L
            } else {
                val setAt = sp.getLong(KEY_LOCKOUT_SET_AT, 0L)
                val now = System.currentTimeMillis()
                if (now < setAt) {
                    // Wall clock moved backwards: re-anchor so the full remaining window still applies.
                    val window = (until - setAt).coerceIn(0L, MAX_LOCKOUT_MS)
                    until = now + window
                    sp.edit().putLong(KEY_LOCKOUT_UNTIL, until).putLong(KEY_LOCKOUT_SET_AT, now).commit()
                }
                (until - now).coerceIn(0L, MAX_LOCKOUT_MS)
            }
        } catch (_: Exception) {
            0L
        }
    }

    /** Records a wrong PIN and returns the lockout (ms) now in force (0 if none). */
    fun registerFailedAttempt(context: Context): Long = synchronized(lockoutLock) {
        try {
            val sp = lockoutPrefs(context)
            val failures = sp.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
            val duration = lockoutDurationForFailures(failures)
            val now = System.currentTimeMillis()
            val editor = sp.edit().putInt(KEY_FAILED_ATTEMPTS, failures)
            if (duration > 0L) {
                editor.putLong(KEY_LOCKOUT_UNTIL, now + duration).putLong(KEY_LOCKOUT_SET_AT, now)
            }
            editor.commit()
            duration
        } catch (_: Exception) {
            0L
        }
    }

    /** Clears the failed-attempt counter. Only call after a successful credential check. */
    fun resetFailedAttempts(context: Context) {
        synchronized(lockoutLock) {
            try {
                lockoutPrefs(context).edit().clear().commit()
            } catch (_: Exception) {}
        }
    }

    // ---------------------------------------------------------------------
    // Unlock evaluation
    // ---------------------------------------------------------------------

    enum class UnlockType {
        REAL_UNLOCKED,
        DECOY_UNLOCKED,
        PANIC_WIPE_TRIGGERED,
        FAILED,
        /** Too many wrong PINs; nothing was evaluated. See [getLockoutRemainingMs]. */
        LOCKED_OUT
    }

    /**
     * Evaluates a full PIN entry against panic, decoy and real PINs. Enforces the persistent lockout
     * and records failures. CPU heavy (PBKDF2): call from a background dispatcher.
     */
    fun evaluatePinEntry(enteredPin: String, storedHash: String, context: Context): UnlockType {
        if (enteredPin.isBlank()) return UnlockType.FAILED
        if (getLockoutRemainingMs(context) > 0L) return UnlockType.LOCKED_OUT

        // 1. Check Panic Wipe PIN first
        val panicHash = getCachedPanicPinHash(context)
        if (panicHash.isNotBlank() && verifyPin(enteredPin, panicHash)) {
            try {
                val repo = com.example.storage.StorageRepository(context, PreferencesRepository(context))
                // Fast & synchronous: makes all vault content unreadable immediately.
                repo.destroyEncryptionKey()
                // Slow file deletion runs off the calling thread.
                ioScope.launch {
                    try {
                        repo.panicWipeAllSuspend()
                    } catch (e: Exception) {
                        Log.e(TAG, "Panic wipe execution failed", e)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Panic wipe execution failed", e)
            }
            migrateLegacyHashIfNeeded(context, PinSlot.PANIC, enteredPin, panicHash)
            resetFailedAttempts(context)
            _isDecoyMode.value = true
            unlock()
            return UnlockType.PANIC_WIPE_TRIGGERED
        }

        // 2. Check Decoy PIN
        val decoyHash = getCachedDecoyPinHash(context)
        if (decoyHash.isNotBlank() && verifyPin(enteredPin, decoyHash)) {
            migrateLegacyHashIfNeeded(context, PinSlot.DECOY, enteredPin, decoyHash)
            resetFailedAttempts(context)
            _isDecoyMode.value = true
            unlock()
            return UnlockType.DECOY_UNLOCKED
        }

        // 3. Check Real PIN
        val realHash = storedHash.ifBlank { getCachedPinHash(context) }
        if (realHash.isNotBlank() && verifyPin(enteredPin, realHash)) {
            migrateLegacyHashIfNeeded(context, PinSlot.REAL, enteredPin, realHash)
            resetFailedAttempts(context)
            _isDecoyMode.value = false
            unlock()
            return UnlockType.REAL_UNLOCKED
        }

        registerFailedAttempt(context)
        return UnlockType.FAILED
    }

    /**
     * Verifies [pin] against the REAL PIN only (decoy/panic PINs never pass) for sensitive settings
     * changes. Honors and feeds the same persistent lockout. Returns false when no real PIN exists.
     * CPU heavy (PBKDF2): call from a background dispatcher.
     */
    fun verifyCurrentRealPin(context: Context, pin: String, storedHashHint: String = ""): Boolean {
        if (getLockoutRemainingMs(context) > 0L) return false
        val realHash = storedHashHint.ifBlank { getCachedPinHash(context) }
        if (realHash.isBlank() || pin.isBlank()) return false
        return if (verifyPin(pin, realHash)) {
            migrateLegacyHashIfNeeded(context, PinSlot.REAL, pin, realHash)
            resetFailedAttempts(context)
            true
        } else {
            registerFailedAttempt(context)
            false
        }
    }

    fun setDecoyMode(isDecoy: Boolean) {
        _isDecoyMode.value = isDecoy
    }

    fun unlock() {
        _isLocked.value = false
    }

    fun lock() {
        _isLocked.value = true
    }

    // ---------------------------------------------------------------------
    // Vault-only session (S6)
    // ---------------------------------------------------------------------

    fun setVaultSessionUnlocked(unlocked: Boolean) {
        _isVaultSessionUnlocked.value = unlocked
    }

    /** Called when the app leaves the foreground (MainActivity.onStop). Re-locks the vault-only session. */
    fun onAppBackgrounded() {
        _isVaultSessionUnlocked.value = false
    }

    fun cancelAuthentication() {
        try {
            cancellationSignal?.cancel()
            cancellationSignal = null
        } catch (_: Exception) {}
    }

    private fun isBiometricUnlockEnabledFast(context: Context): Boolean = try {
        fastCache(context).getBoolean("biometric_unlock_enabled", false)
    } catch (_: Exception) {
        false
    }

    /** BIOMETRIC_STRONG only; refuses to run when biometric unlock is disabled in app settings. */
    fun authenticateWithBiometrics(
        activity: Activity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (!isBiometricUnlockEnabledFast(activity)) {
            onError("Biometric unlock is disabled. Use your PIN.")
            return
        }

        try {
            cancellationSignal?.cancel()
            val signal = CancellationSignal()
            cancellationSignal = signal

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle("Unlock Silent Guard")
                .setSubtitle("Confirm identity to access secure application")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton("Use PIN", executor) { _, _ ->
                    onError("Cancelled by user")
                }
                .build()

            prompt.authenticate(
                signal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        super.onAuthenticationSucceeded(result)
                        Log.i(TAG, "Biometric authentication succeeded")
                        resetFailedAttempts(activity)
                        _isDecoyMode.value = false
                        unlock()
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        super.onAuthenticationError(errorCode, errString)
                        Log.w(TAG, "Biometric error: $errorCode")
                        onError(errString?.toString() ?: "Authentication cancelled")
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        Log.w(TAG, "Biometric verification failed")
                        onError("Biometric not recognized. Please retry.")
                    }
                }
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "USE_BIOMETRIC permission not granted by system", e)
            onError("Biometric permission not available. Please unlock using your PIN.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch BiometricPrompt", e)
            onError("Biometrics unavailable. Please use your PIN.")
        }
    }

    fun isDeviceCredentialConfigured(context: Context): Boolean {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
            km?.isDeviceSecure == true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Legacy helper kept for API compatibility. Settings no longer uses it: disabling the app lock
     * now requires the current REAL app PIN (see [verifyCurrentRealPin]).
     */
    fun authenticateToDisableAppLock(
        activity: Activity,
        onSuccess: () -> Unit,
        onFallbackToAppPin: () -> Unit,
        onError: (String) -> Unit
    ) {
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        val isDeviceSecure = km?.isDeviceSecure == true

        if (!isDeviceSecure) {
            onFallbackToAppPin()
            return
        }

        try {
            cancellationSignal?.cancel()
            val signal = CancellationSignal()
            cancellationSignal = signal

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle("Deactivate App Security Lock")
                .setSubtitle("Confirm phone PIN, password, or biometric to deactivate lock")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()

            prompt.authenticate(
                signal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        super.onAuthenticationSucceeded(result)
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        super.onAuthenticationError(errorCode, errString)
                        onError(errString?.toString() ?: "Authentication cancelled")
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        onError("Verification failed. Please retry.")
                    }
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "BiometricPrompt failed, falling back to App PIN", e)
            onFallbackToAppPin()
        }
    }

    /** Resets all in-memory and persisted security state. Unit tests only. */
    @VisibleForTesting
    fun resetForTesting(context: Context) {
        cancelAuthentication()
        inMemoryPinHash = null
        inMemoryDecoyPinHash = null
        inMemoryPanicPinHash = null
        inMemoryLockConfigured = null
        _isLocked.value = false
        _isDecoyMode.value = false
        _pinConfiguredState.value = false
        _isVaultSessionUnlocked.value = false
        try {
            fastCache(context).edit().clear().commit()
        } catch (_: Exception) {}
        resetFailedAttempts(context)
    }
}
