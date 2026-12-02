package com.example.security

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.datastore.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.security.MessageDigest

object AppSecurityManager {

    private const val TAG = "AppSecurityManager"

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
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            val editor = sp.edit()
                .putBoolean("app_lock_enabled", appLockEnabled)
                .putBoolean("lock_vault_only", lockVaultOnly)
                .putBoolean("biometric_unlock_enabled", biometricEnabled)
            if (hash.isNotBlank()) {
                editor.putString("pin_code_hash", hash)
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
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            sp.edit()
                .putString("pin_code_hash", "")
                .putBoolean("app_lock_enabled", false)
                .commit()
        } catch (_: Exception) {}
    }

    fun getCachedPinHash(context: Context): String {
        inMemoryPinHash?.let { if (it.isNotBlank()) return it }
        return try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            val hash = sp.getString("pin_code_hash", "") ?: ""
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
        val cached = getCachedPinHash(context)
        if (cached.isNotBlank()) return true
        return try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            val hash = sp.getString("pin_code_hash", "") ?: ""
            hash.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun hasPinOrLockConfigured(context: Context): Boolean {
        return try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            val lockEnabled = sp.getBoolean("app_lock_enabled", false)
            if (!lockEnabled) return false

            val vaultOnly = sp.getBoolean("lock_vault_only", false)
            if (vaultOnly) return false

            val hash = sp.getString("pin_code_hash", "") ?: ""
            // Strict PIN tie: Lock cannot exist without a stored PIN
            hash.isNotBlank() || inMemoryPinHash?.isNotBlank() == true
        } catch (_: Exception) {
            false
        }
    }

    fun checkBiometricAvailability(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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

                val deviceCredResult = try {
                    bm.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } catch (se: SecurityException) {
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
                }

                if (strongResult == BiometricManager.BIOMETRIC_SUCCESS) {
                    _isBiometricAvailable.value = true
                    _biometricStatusMessage.value = "Biometric unlock ready (Fingerprint/Face)"
                } else if (deviceCredResult == BiometricManager.BIOMETRIC_SUCCESS) {
                    _isBiometricAvailable.value = true
                    _biometricStatusMessage.value = "Device Screen Lock / Biometrics ready"
                } else if (strongResult == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "No fingerprint enrolled in device Settings (use PIN below)"
                } else if (strongResult == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "No biometric hardware on device (use PIN below)"
                } else {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "Biometrics not configured in Android Settings"
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val bm = context.getSystemService(BiometricManager::class.java)
                @Suppress("DEPRECATION")
                val canAuth = try {
                    bm?.canAuthenticate()
                } catch (se: SecurityException) {
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
                }
                if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                    _isBiometricAvailable.value = true
                    _biometricStatusMessage.value = "Biometric unlock ready"
                } else if (canAuth == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "No fingerprint enrolled in Android Settings"
                } else {
                    _isBiometricAvailable.value = false
                    _biometricStatusMessage.value = "Biometrics unavailable on this device"
                }
            } else {
                _isBiometricAvailable.value = false
                _biometricStatusMessage.value = "Biometrics requires Android 10+"
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Biometric check exception", t)
            _isBiometricAvailable.value = false
            _biometricStatusMessage.value = "Biometric check unavailable"
        }
    }

    fun openBiometricEnrollment(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val enrollIntent = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                    putExtra(
                        Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(enrollIntent)
            } else {
                val secIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(secIntent)
            }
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
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            sp.edit().putString("decoy_pin_code_hash", hash).commit()
        } catch (_: Exception) {}
    }

    fun getCachedDecoyPinHash(context: Context): String {
        inMemoryDecoyPinHash?.let { if (it.isNotBlank()) return it }
        return try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            val hash = sp.getString("decoy_pin_code_hash", "") ?: ""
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
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            sp.edit().putString("panic_pin_code_hash", hash).commit()
        } catch (_: Exception) {}
    }

    fun getCachedPanicPinHash(context: Context): String {
        inMemoryPanicPinHash?.let { if (it.isNotBlank()) return it }
        return try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            val hash = sp.getString("panic_pin_code_hash", "") ?: ""
            if (hash.isNotBlank()) {
                inMemoryPanicPinHash = hash
            }
            hash
        } catch (_: Exception) {
            ""
        }
    }

    fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(("silent_guard_salt_" + pin).toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(enteredPin: String, storedHash: String): Boolean {
        if (enteredPin.isBlank() || storedHash.isBlank()) return false
        val computed = hashPin(enteredPin)
        return computed == storedHash
    }

    enum class UnlockType {
        REAL_UNLOCKED,
        DECOY_UNLOCKED,
        PANIC_WIPE_TRIGGERED,
        FAILED
    }

    fun evaluatePinEntry(enteredPin: String, storedHash: String, context: Context): UnlockType {
        if (enteredPin.isBlank()) return UnlockType.FAILED

        // 1. Check Panic Wipe PIN first
        val panicHash = getCachedPanicPinHash(context)
        if (panicHash.isNotBlank() && verifyPin(enteredPin, panicHash)) {
            try {
                val repo = com.example.storage.StorageRepository(context, PreferencesRepository(context))
                repo.panicWipeAll()
            } catch (e: Exception) {
                Log.e(TAG, "Panic wipe execution failed", e)
            }
            _isDecoyMode.value = true
            unlock()
            return UnlockType.PANIC_WIPE_TRIGGERED
        }

        // 2. Check Decoy PIN
        val decoyHash = getCachedDecoyPinHash(context)
        if (decoyHash.isNotBlank() && verifyPin(enteredPin, decoyHash)) {
            _isDecoyMode.value = true
            unlock()
            return UnlockType.DECOY_UNLOCKED
        }

        // 3. Check Real PIN
        if (storedHash.isNotBlank() && verifyPin(enteredPin, storedHash)) {
            _isDecoyMode.value = false
            unlock()
            return UnlockType.REAL_UNLOCKED
        }

        return UnlockType.FAILED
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

    fun cancelAuthentication() {
        try {
            cancellationSignal?.cancel()
            cancellationSignal = null
        } catch (_: Exception) {}
    }

    fun authenticateWithBiometrics(
        activity: Activity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometrics not supported on this Android version")
            return
        }

        try {
            cancellationSignal?.cancel()
            cancellationSignal = CancellationSignal()

            val executor = ContextCompat.getMainExecutor(activity)
            val promptBuilder = BiometricPrompt.Builder(activity)
                .setTitle("Unlock Silent Guard")
                .setSubtitle("Confirm identity to access secure application")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                promptBuilder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                promptBuilder.setNegativeButton("Use PIN", executor) { _, _ ->
                    onError("Cancelled by user")
                }
            }

            val prompt = promptBuilder.build()
            prompt.authenticate(
                cancellationSignal!!,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        super.onAuthenticationSucceeded(result)
                        Log.i(TAG, "Biometric authentication succeeded")
                        unlock()
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        super.onAuthenticationError(errorCode, errString)
                        Log.w(TAG, "Biometric error: $errorCode - $errString")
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
            onError("Biometric permission not available. Please unlock using your 4-digit PIN below.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch BiometricPrompt", e)
            onError("Biometrics unavailable. Please use your 4-digit PIN.")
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

    fun authenticateToDisableAppLock(
        activity: Activity,
        onSuccess: () -> Unit,
        onFallbackToAppPin: () -> Unit,
        onError: (String) -> Unit
    ) {
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        val isDeviceSecure = km?.isDeviceSecure == true

        if (!isDeviceSecure) {
            // Device has no PIN/Pattern/Password set -> use in-app PIN fallback
            onFallbackToAppPin()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                cancellationSignal?.cancel()
                cancellationSignal = CancellationSignal()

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
                    cancellationSignal!!,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            super.onAuthenticationSucceeded(result)
                            Log.i(TAG, "Device credential authentication succeeded for lock deactivation")
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            super.onAuthenticationError(errorCode, errString)
                            Log.w(TAG, "Device auth error: $errorCode - $errString")
                            onError(errString?.toString() ?: "Authentication cancelled")
                        }

                        override fun onAuthenticationFailed() {
                            super.onAuthenticationFailed()
                            Log.w(TAG, "Device auth verification failed")
                            onError("Verification failed. Please retry.")
                        }
                    }
                )
            } catch (e: Exception) {
                Log.w(TAG, "BiometricPrompt failed, falling back to Keyguard or App PIN", e)
                onFallbackToAppPin()
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            // Android 10 or below with Keyguard
            onFallbackToAppPin()
        } else {
            onFallbackToAppPin()
        }
    }
}

