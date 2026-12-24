package com.example.security

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.example.data.datastore.LegacySecurityValues
import com.example.data.datastore.PreferencesRepository
import com.example.storage.WipeResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.SecureRandom
import javax.crypto.Cipher

/**
 * Single entry point for app-lock state, PIN verification and the vault session.
 *
 * Authoritative storage is [SecurityStore] (one sealed record); everything held here is a cache
 * that is only updated after a verified write. PIN work is CPU heavy: call the PIN functions from
 * a background dispatcher.
 *
 * Panic PIN during a lockout: it is still evaluated and wipes the vault, but the screen answers
 * exactly like any other entry during the lockout (LockedOut), so the wipe is not revealed.
 */
object AppSecurityManager {

    private const val TAG = "AppSecurityManager"
    private const val LOCKOUT_PREFS = "security_lockout_state"
    private const val TOKEN_TTL_MS = 5 * 60_000L

    const val MIN_PIN_LENGTH = PinHasher.MIN_PIN_LENGTH
    const val MAX_PIN_LENGTH = PinHasher.MAX_PIN_LENGTH
    const val FREE_ATTEMPTS = LockoutPolicy.FREE_ATTEMPTS

    /** Shown wherever biometric unlock is offered or enabled. */
    const val BIOMETRIC_REAL_VAULT_WARNING =
        "Biometric unlock always opens the real vault, never the decoy. If you may be forced to unlock, keep it off and use the decoy PIN."

    /** Placed in UserSettings PIN fields when a PIN of that role exists. Never hash material. */
    const val PIN_PRESENT_MARKER = "configured"

    private const val MSG_UNAVAILABLE = "This setting is unavailable."
    private const val MSG_CONFIRM_PIN = "Confirm your current security PIN first."
    private const val MSG_NEED_PIN = "Set up a security PIN first."
    private const val MSG_PIN_FORMAT = "PIN must be 4 to 12 digits."
    private const val MSG_UNREADABLE = "Security settings could not be read. Changes are disabled."
    private const val MSG_NOT_LOADED = "Security settings are not loaded."

    private val secureRandom = SecureRandom()
    private val stateLock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // --- Pluggable dependencies (Keystore and VaultCrypto are unavailable under Robolectric) ---
    @Volatile
    private var keysOverride: PinKeyMaterial? = null
    private val keystoreKeys: PinKeyMaterial by lazy { KeystorePinKeyMaterial() }
    private fun keys(): PinKeyMaterial = keysOverride ?: keystoreKeys

    @Volatile
    private var vault: VaultBinding = VaultCryptoBinding

    @Volatile
    private var clockOverride: LockoutClock? = null

    @Volatile
    private var lockoutPolicy: LockoutPolicy? = null

    // --- Derived cache of the authoritative store ---
    @Volatile
    private var record: SecurityRecord? = null

    @Volatile
    private var unreadable = false

    /** True when this process found no stored record and may import old labelled values. */
    @Volatile
    private var legacyImportAllowed = false

    private val _securityState = MutableStateFlow(SecurityState())
    val securityState: StateFlow<SecurityState> = _securityState.asStateFlow()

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

    /**
     * True while the session was opened with the decoy or panic PIN. Storage pruning must not run
     * and protected settings are read-only while this is true.
     */
    val isDecoySession: StateFlow<Boolean> = isDecoyMode

    private val _isRealSession = MutableStateFlow(false)

    /** True after the real PIN or biometric opened this foreground session, or when no PIN exists. */
    val isRealSession: StateFlow<Boolean> = _isRealSession.asStateFlow()

    /** Vault-only lock mode: true while the vault has been unlocked in the current foreground session. */
    private val _isVaultSessionUnlocked = MutableStateFlow(false)
    val isVaultSessionUnlocked: StateFlow<Boolean> = _isVaultSessionUnlocked.asStateFlow()

    private val _lastWipeResult = MutableStateFlow<WipeResult?>(null)

    /**
     * Outcome of the last panic wipe in this process (null: none or still running). Not shown on the
     * lock screen, which must look the same as a decoy unlock; show it only in a real session.
     */
    val lastWipeResult: StateFlow<WipeResult?> = _lastWipeResult.asStateFlow()

    @Volatile
    private var cancellationSignal: CancellationSignal? = null

    private val issuedTokens = HashMap<Long, Long>()

    // ---------------------------------------------------------------------
    // Loading and state
    // ---------------------------------------------------------------------

    private fun app(context: Context): Context = context.applicationContext ?: context

    private fun storeFor(context: Context): SecurityStore {
        val app = app(context)
        return SecurityStore(
            prefs = { app.getSharedPreferences(SecurityStore.PREFS_NAME, Context.MODE_PRIVATE) },
            keys = { keys() }
        )
    }

    private fun lockout(context: Context): LockoutPolicy {
        lockoutPolicy?.let { return it }
        synchronized(stateLock) {
            lockoutPolicy?.let { return it }
            val app = app(context)
            val policy = LockoutPolicy(
                prefs = { app.getSharedPreferences(LOCKOUT_PREFS, Context.MODE_PRIVATE) },
                clock = clockOverride ?: SystemLockoutClock(app)
            )
            lockoutPolicy = policy
            return policy
        }
    }

    /** Loads the security record once per process, migrating the old labelled keys if needed. */
    fun ensureLoaded(context: Context) {
        if (record != null) return
        synchronized(stateLock) {
            if (record != null) return
            val app = app(context)
            val store = storeFor(app)
            when (val loaded = store.load()) {
                is SecurityStore.Loaded.Present -> {
                    // Old labelled keys may survive a failed cleanup: never re-import them.
                    store.clearLegacyFastCache(app)
                    publish(loaded.record)
                }
                SecurityStore.Loaded.Unreadable -> publishUnreadable()
                SecurityStore.Loaded.Absent -> {
                    legacyImportAllowed = true
                    val legacy = store.readLegacyFastCache(app)
                    if (legacy == null) {
                        publish(SecurityRecord.EMPTY)
                    } else {
                        if (store.save(legacy)) {
                            store.clearLegacyFastCache(app)
                        } else {
                            Log.w(TAG, "Legacy security values kept in place; migration will retry")
                        }
                        publish(legacy)
                    }
                }
            }
        }
    }

    private fun publish(r: SecurityRecord) {
        record = r
        unreadable = false
        val state = r.toState()
        _securityState.value = state
        _pinConfiguredState.value = state.hasRealPin
        if (!state.hasRealPin) {
            _isRealSession.value = true
            _isLocked.value = false
        } else if (state.lockVaultOnly) {
            _isLocked.value = false
        }
    }

    private fun publishUnreadable() {
        Log.e(TAG, "Security record unreadable; staying locked")
        unreadable = true
        val lock = AppLock.Enabled(biometric = false, vaultOnly = false)
        record = SecurityRecord(lock, SecurityRecord.normalize(emptyList()))
        _securityState.value = SecurityState(appLock = lock, hasRealPin = true, unreadable = true)
        _pinConfiguredState.value = true
        _isRealSession.value = false
    }

    private fun protectedByPin(): Boolean = unreadable || _securityState.value.hasRealPin

    /** Startup: decides the lock synchronously, then finishes migration in the background. */
    fun initLockState(context: Context, preferencesRepository: PreferencesRepository) {
        val app = app(context)
        ensureLoaded(app)
        _isLocked.value = hasPinOrLockConfigured(app)
        val noPin = !protectedByPin()
        if (noPin) _isRealSession.value = true
        ioScope.launch {
            if (noPin && !vault.isUnlocked() && !vault.unlockWithoutPin(app)) {
                Log.w(TAG, "Vault could not be opened without a PIN")
            }
            importLegacyDataStore(app, preferencesRepository)
        }
    }

    private suspend fun importLegacyDataStore(app: Context, repo: PreferencesRepository) {
        val legacy: LegacySecurityValues = (try {
            repo.readLegacySecurityValues()
        } catch (e: Exception) {
            Log.w(TAG, "Legacy security values unreadable")
            null
        }) ?: return
        var keepLegacy = false
        synchronized(stateLock) {
            val current = record
            if (legacyImportAllowed && !unreadable && current != null && current.slot(PinRole.REAL) == null) {
                val imported = fromLegacy(
                    real = legacy.realHash,
                    decoy = legacy.decoyHash,
                    panic = legacy.panicHash,
                    lockEnabled = legacy.appLockEnabled,
                    vaultOnly = legacy.lockVaultOnly,
                    biometric = legacy.biometricEnabled
                )
                if (imported != null) {
                    if (storeFor(app).save(imported)) {
                        publish(imported)
                        _isRealSession.value = false
                        _isLocked.value = hasPinOrLockConfigured(app)
                    } else {
                        keepLegacy = true
                    }
                }
            }
            legacyImportAllowed = false
        }
        if (!keepLegacy && !repo.clearLegacySecurityKeys()) {
            Log.w(TAG, "Legacy security keys not removed yet")
        }
    }

    fun hasPinConfigured(context: Context): Boolean {
        ensureLoaded(context)
        return protectedByPin()
    }

    /** True when the whole app (not only the vault) must show the lock screen. */
    fun hasPinOrLockConfigured(context: Context): Boolean {
        ensureLoaded(context)
        if (unreadable) return true
        val state = _securityState.value
        return state.hasRealPin && state.appLockEnabled && !state.lockVaultOnly
    }

    // ---------------------------------------------------------------------
    // PIN format
    // ---------------------------------------------------------------------

    fun isValidPinFormat(pin: String): Boolean {
        val chars = pin.toCharArray()
        return try {
            PinHasher.isValidFormat(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    fun isValidPinFormat(pin: CharArray): Boolean = PinHasher.isValidFormat(pin)

    // ---------------------------------------------------------------------
    // Lockout
    // ---------------------------------------------------------------------

    fun lockoutDurationForFailures(failures: Int): Long = LockoutPolicy.durationForFailures(failures)

    fun getFailedAttemptCount(context: Context): Int = lockout(context).failedAttempts

    /** Milliseconds until PIN entry is allowed again; 0 when not locked out. Survives restarts. */
    fun getLockoutRemainingMs(context: Context): Long = lockout(context).remainingMs()

    fun resetFailedAttempts(context: Context) = lockout(context).reset()

    // ---------------------------------------------------------------------
    // Verification
    // ---------------------------------------------------------------------

    /** Checks [pin] against every slot (equal work per role) and returns the matching role. */
    private fun matchRole(r: SecurityRecord, pin: CharArray): PinRole? {
        var found: PinRole? = null
        val material = keys()
        for (slot in r.slots) {
            val ok = try {
                PinHasher.matches(material, pin, slot.hash)
            } catch (e: Exception) {
                Log.w(TAG, "PIN check error")
                false
            }
            if (ok && found == null && slot.role != null) found = slot.role
        }
        return found
    }

    /** Re-hashes a legacy slot with the peppered format after a successful match. */
    private fun migrateIfNeeded(context: Context, role: PinRole, pin: CharArray) {
        synchronized(stateLock) {
            if (unreadable) return
            val r = record ?: return
            val slot = r.slot(role) ?: return
            if (!slot.hash.needsMigration) return
            val fresh = try {
                PinHasher.create(keys(), pin)
            } catch (e: Exception) {
                Log.w(TAG, "PIN migration postponed: key unavailable")
                return
            }
            val updated = r.withRole(role, fresh)
            if (storeFor(context).save(updated)) {
                publish(updated)
                Log.i(TAG, "PIN verifier upgraded")
            } else {
                Log.w(TAG, "PIN migration postponed: write failed")
            }
        }
    }

    /**
     * Evaluates a lock-screen PIN entry. The real PIN opens the vault; decoy and panic never do.
     * Enforces and feeds the persistent lockout.
     */
    fun evaluatePinEntry(context: Context, pin: CharArray): PinResult {
        ensureLoaded(context)
        val policy = lockout(context)
        if (!PinHasher.isValidFormat(pin)) return PinResult.Failed(policy.attemptsBeforeLockout())
        val r = record ?: return PinResult.Failed(policy.attemptsBeforeLockout())
        val lockedOutMs = policy.remainingMs()
        val matched = matchRole(r, pin)

        if (matched == PinRole.PANIC) {
            triggerPanic(context)
            if (lockedOutMs > 0L) return PinResult.LockedOut(lockedOutMs)
            migrateIfNeeded(context, PinRole.PANIC, pin)
            policy.reset()
            unlock()
            return PinResult.PanicWiped
        }
        if (lockedOutMs > 0L) return PinResult.LockedOut(lockedOutMs)

        return when (matched) {
            PinRole.REAL -> {
                migrateIfNeeded(context, PinRole.REAL, pin)
                policy.reset()
                enterRealSession(context, pin)
                PinResult.Unlocked(UnlockMode.REAL)
            }
            PinRole.DECOY -> {
                migrateIfNeeded(context, PinRole.DECOY, pin)
                policy.reset()
                enterDecoySession()
                PinResult.Unlocked(UnlockMode.DECOY)
            }
            else -> {
                policy.registerFailure()
                PinResult.Failed(policy.attemptsBeforeLockout())
            }
        }
    }

    /**
     * Verifies the REAL PIN for a sensitive settings change (decoy and panic never pass) and returns
     * a single-use [VerifiedPin], or null. Honors and feeds the same lockout.
     */
    fun verifyCurrentRealPin(context: Context, pin: CharArray): VerifiedPin? {
        ensureLoaded(context)
        val policy = lockout(context)
        val r = record ?: return null
        if (!PinHasher.isValidFormat(pin)) return null
        val lockedOutMs = policy.remainingMs()
        val matched = matchRole(r, pin)
        if (lockedOutMs > 0L) return null
        if (matched != PinRole.REAL) {
            policy.registerFailure()
            return null
        }
        migrateIfNeeded(context, PinRole.REAL, pin)
        policy.reset()
        if (!vault.isUnlocked() && !vault.unlockWithPin(app(context), pin)) {
            Log.w(TAG, "Vault did not unlock")
        }
        if (!_isDecoyMode.value) _isRealSession.value = true
        return issueToken()
    }

    private fun enterRealSession(context: Context, pin: CharArray) {
        if (!vault.unlockWithPin(app(context), pin)) Log.w(TAG, "Vault did not unlock")
        _isDecoyMode.value = false
        _isRealSession.value = true
        unlock()
    }

    private fun enterDecoySession() {
        vault.lock()
        clearTokens()
        _isDecoyMode.value = true
        _isRealSession.value = false
        unlock()
    }

    private fun triggerPanic(context: Context) {
        vault.lock()
        clearTokens()
        _isDecoyMode.value = true
        _isRealSession.value = false
        try {
            val app = app(context)
            val repo = com.example.storage.StorageRepository(app, PreferencesRepository(app))
            // Fast and synchronous: makes vault content unreadable immediately.
            repo.destroyEncryptionKey()
            _lastWipeResult.value = null
            ioScope.launch {
                try {
                    val result = repo.panicWipeSuspend()
                    if (!result.complete) Log.e(TAG, "Panic wipe incomplete: ${result.remainingFiles.size} entries left")
                    _lastWipeResult.value = result
                } catch (e: Exception) {
                    Log.e(TAG, "Panic wipe failed")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Panic wipe failed")
        }
    }

    // ---------------------------------------------------------------------
    // Verified-PIN tokens
    // ---------------------------------------------------------------------

    private fun issueToken(): VerifiedPin {
        var id = 0L
        while (id == 0L) id = secureRandom.nextLong()
        synchronized(issuedTokens) {
            val now = SystemClock.elapsedRealtime()
            issuedTokens.entries.removeAll { now - it.value > TOKEN_TTL_MS }
            issuedTokens[id] = now
        }
        return VerifiedPin(id)
    }

    private fun consumeToken(token: VerifiedPin): Boolean {
        if (token.id == 0L) return false
        synchronized(issuedTokens) {
            val issuedAt = issuedTokens.remove(token.id) ?: return false
            val age = SystemClock.elapsedRealtime() - issuedAt
            return age in 0L..TOKEN_TTL_MS
        }
    }

    private fun clearTokens() {
        synchronized(issuedTokens) { issuedTokens.clear() }
    }

    /** Null when allowed; otherwise the refusal. Consumes [auth]. */
    private fun authorize(auth: VerifiedPin): SecurityChange? {
        if (unreadable) return SecurityChange.Refused(MSG_UNREADABLE)
        if (_isDecoyMode.value) return SecurityChange.Refused(MSG_UNAVAILABLE)
        if (!_securityState.value.hasRealPin) return null
        return if (consumeToken(auth)) null else SecurityChange.Refused(MSG_CONFIRM_PIN)
    }

    private fun collides(pin: CharArray, slot: PinSlot): Boolean = try {
        PinHasher.matches(keys(), pin, slot.hash)
    } catch (_: Exception) {
        false
    }

    // ---------------------------------------------------------------------
    // Configuration changes: persist and verify first, then update the cache.
    // ---------------------------------------------------------------------

    /** Sets or changes the real PIN and enables the app lock. */
    fun setRealPin(context: Context, newPin: CharArray, auth: VerifiedPin): SecurityChange {
        ensureLoaded(context)
        if (!PinHasher.isValidFormat(newPin)) return SecurityChange.Refused(MSG_PIN_FORMAT)
        authorize(auth)?.let { return it }
        val app = app(context)
        synchronized(stateLock) {
            val r = record ?: return SecurityChange.Failed(MSG_NOT_LOADED)
            if (r.slots.any { it.role != null && it.role != PinRole.REAL && collides(newPin, it) }) {
                return SecurityChange.Refused("Security PIN must differ from the decoy and panic PINs.")
            }
            val fresh = try {
                PinHasher.create(keys(), newPin)
            } catch (e: Exception) {
                return SecurityChange.Failed("Secure key storage is unavailable. PIN not changed.")
            }
            val oldLock = r.appLock as? AppLock.Enabled
            val updated = r.withRole(PinRole.REAL, fresh).withLock(
                AppLock.Enabled(biometric = oldLock?.biometric ?: false, vaultOnly = oldLock?.vaultOnly ?: false)
            )
            if (r.slot(PinRole.REAL) == null && !vault.isUnlocked() && !vault.unlockWithoutPin(app)) {
                return SecurityChange.Failed("The vault could not be opened. PIN not set.")
            }
            if (!vault.isUnlocked()) {
                return SecurityChange.Refused("Unlock the vault with your PIN first.")
            }
            val store = storeFor(app)
            if (!store.save(updated)) return SecurityChange.Failed("Could not save the PIN. Nothing was changed.")
            if (!vault.onPinChanged(app, newPin)) {
                return if (store.save(r)) {
                    SecurityChange.Failed("Could not protect the vault with the new PIN. Your previous PIN is still active.")
                } else {
                    publish(updated)
                    SecurityChange.Failed("PIN saved, but the vault still opens with your previous PIN. Set the PIN again.")
                }
            }
            publish(updated)
            _isRealSession.value = true
            return SecurityChange.Ok
        }
    }

    /** Removes the real PIN. This also removes decoy/panic PINs and biometrics and disables the lock. */
    fun removeRealPin(context: Context, auth: VerifiedPin): SecurityChange {
        ensureLoaded(context)
        authorize(auth)?.let { return it }
        val app = app(context)
        synchronized(stateLock) {
            val r = record ?: return SecurityChange.Failed(MSG_NOT_LOADED)
            if (r.slot(PinRole.REAL) == null) return SecurityChange.Ok
            if (!vault.isUnlocked()) return SecurityChange.Refused("Unlock the vault with your PIN first.")
            val updated = SecurityRecord.EMPTY
            val store = storeFor(app)
            if (!store.save(updated)) return SecurityChange.Failed("Could not remove the PIN. Nothing was changed.")
            if (!vault.onPinChanged(app, null)) {
                return if (store.save(r)) {
                    SecurityChange.Failed("Could not re-protect the vault. The PIN was not removed.")
                } else {
                    publish(updated)
                    SecurityChange.Failed("PIN removed, but the vault could not be re-protected.")
                }
            }
            vault.clearBiometric(app)
            publish(updated)
            _isVaultSessionUnlocked.value = false
            clearTokens()
            return SecurityChange.Ok
        }
    }

    /** Enabling needs an existing PIN (the lock is always on while one exists); disabling removes it. */
    fun setAppLockEnabled(context: Context, enabled: Boolean, auth: VerifiedPin): SecurityChange {
        ensureLoaded(context)
        if (!enabled) return removeRealPin(context, auth)
        if (_isDecoyMode.value) return SecurityChange.Refused(MSG_UNAVAILABLE)
        return if (_securityState.value.hasRealPin) {
            SecurityChange.Ok
        } else {
            SecurityChange.Refused("PIN required: configure a security PIN before enabling App Lock.")
        }
    }

    /** Sets ([pin] non-null) or clears the decoy or panic PIN. */
    fun setRolePin(context: Context, role: PinRole, pin: CharArray?, auth: VerifiedPin): SecurityChange {
        require(role != PinRole.REAL) { "Use setRealPin for the real PIN" }
        ensureLoaded(context)
        if (pin != null && !PinHasher.isValidFormat(pin)) return SecurityChange.Refused(MSG_PIN_FORMAT)
        if (!_securityState.value.hasRealPin) return SecurityChange.Refused(MSG_NEED_PIN)
        authorize(auth)?.let { return it }
        synchronized(stateLock) {
            val r = record ?: return SecurityChange.Failed(MSG_NOT_LOADED)
            if (r.slot(PinRole.REAL) == null) return SecurityChange.Refused(MSG_NEED_PIN)
            val fresh: PinHash? = if (pin == null) {
                null
            } else {
                if (r.slots.any { it.role != null && it.role != role && collides(pin, it) }) {
                    return SecurityChange.Refused(
                        if (role == PinRole.DECOY) {
                            "Decoy PIN must differ from the security and panic PINs."
                        } else {
                            "Panic PIN must differ from the security and decoy PINs."
                        }
                    )
                }
                try {
                    PinHasher.create(keys(), pin)
                } catch (e: Exception) {
                    return SecurityChange.Failed("Secure key storage is unavailable. PIN not changed.")
                }
            }
            val updated = r.withRole(role, fresh)
            if (!storeFor(context).save(updated)) return SecurityChange.Failed("Could not save the change. Nothing was changed.")
            publish(updated)
            return SecurityChange.Ok
        }
    }

    fun setLockVaultOnly(context: Context, vaultOnly: Boolean, auth: VerifiedPin): SecurityChange {
        ensureLoaded(context)
        authorize(auth)?.let { return it }
        synchronized(stateLock) {
            val r = record ?: return SecurityChange.Failed(MSG_NOT_LOADED)
            val lock = r.appLock as? AppLock.Enabled ?: return SecurityChange.Refused(MSG_NEED_PIN)
            val updated = r.withLock(lock.copy(vaultOnly = vaultOnly))
            if (!storeFor(context).save(updated)) return SecurityChange.Failed("Could not save the change. Nothing was changed.")
            publish(updated)
            _isVaultSessionUnlocked.value = false
            return SecurityChange.Ok
        }
    }

    /** Turns biometric unlock off and drops the biometric vault key. No PIN needed. */
    fun disableBiometric(context: Context): SecurityChange {
        ensureLoaded(context)
        if (unreadable) return SecurityChange.Refused(MSG_UNREADABLE)
        if (_isDecoyMode.value) return SecurityChange.Refused(MSG_UNAVAILABLE)
        synchronized(stateLock) {
            val r = record ?: return SecurityChange.Failed(MSG_NOT_LOADED)
            val lock = r.appLock as? AppLock.Enabled
            if (lock == null || !lock.biometric) {
                vault.clearBiometric(app(context))
                return SecurityChange.Ok
            }
            val updated = r.withLock(lock.copy(biometric = false))
            if (!storeFor(context).save(updated)) return SecurityChange.Failed("Could not save the change. Nothing was changed.")
            vault.clearBiometric(app(context))
            publish(updated)
            return SecurityChange.Ok
        }
    }

    /**
     * Binds biometric unlock to the vault: shows a BiometricPrompt with a CryptoObject whose key is
     * invalidated by new enrollments. [onResult] runs on the main thread.
     */
    fun enrollBiometric(activity: Activity, auth: VerifiedPin, onResult: (SecurityChange) -> Unit) {
        ensureLoaded(activity)
        authorize(auth)?.let {
            onResult(it)
            return
        }
        if (record?.appLock !is AppLock.Enabled) {
            onResult(SecurityChange.Refused(MSG_NEED_PIN))
            return
        }
        if (!vault.isUnlocked()) {
            onResult(SecurityChange.Refused("Unlock the vault with your PIN first."))
            return
        }
        val cipher = vault.createBiometricEnrollCipher(activity)
        if (cipher == null) {
            onResult(SecurityChange.Refused("Strong biometrics are unavailable. Use your PIN."))
            return
        }
        showCryptoPrompt(
            activity = activity,
            title = "Enable biometric unlock",
            subtitle = "Confirm your fingerprint or face",
            cipher = cipher,
            onAuthenticated = { authenticated -> onResult(finishBiometricEnroll(activity, authenticated)) },
            onError = { message -> onResult(SecurityChange.Refused(message)) }
        )
    }

    private fun finishBiometricEnroll(context: Context, cipher: Cipher): SecurityChange {
        val app = app(context)
        if (!vault.completeBiometricEnroll(app, cipher)) {
            return SecurityChange.Failed("Could not bind biometrics to the vault.")
        }
        synchronized(stateLock) {
            val r = record
            val lock = r?.appLock as? AppLock.Enabled
            if (r == null || lock == null) {
                vault.clearBiometric(app)
                return SecurityChange.Refused(MSG_NEED_PIN)
            }
            val updated = r.withLock(lock.copy(biometric = true))
            if (!storeFor(app).save(updated)) {
                vault.clearBiometric(app)
                return SecurityChange.Failed("Could not save the change. Biometric unlock stays off.")
            }
            publish(updated)
            return SecurityChange.Ok
        }
    }

    // ---------------------------------------------------------------------
    // Session
    // ---------------------------------------------------------------------

    fun setDecoyMode(isDecoy: Boolean) {
        _isDecoyMode.value = isDecoy
        if (isDecoy) _isRealSession.value = false
    }

    fun unlock() {
        _isLocked.value = false
    }

    /** Shows the lock screen again and closes the vault. */
    fun lock() {
        if (protectedByPin()) endProtectedSession()
        _isLocked.value = true
    }

    fun setVaultSessionUnlocked(unlocked: Boolean) {
        _isVaultSessionUnlocked.value = unlocked
    }

    /** Called when the app leaves the foreground. Closes the vault when a PIN protects it. */
    fun onAppBackgrounded() {
        _isVaultSessionUnlocked.value = false
        if (protectedByPin()) endProtectedSession()
    }

    private fun endProtectedSession() {
        _isRealSession.value = false
        clearTokens()
        vault.lock()
    }

    // ---------------------------------------------------------------------
    // Biometrics
    // ---------------------------------------------------------------------

    /** Only Class 3 / BIOMETRIC_STRONG sensors count. */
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
            } catch (_: SecurityException) {
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
            }
            when (strongResult) {
                BiometricManager.BIOMETRIC_SUCCESS -> {
                    _isBiometricAvailable.value = true
                    _biometricStatusMessage.value = "Strong biometric unlock ready. Opens the real vault only."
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
        } catch (_: Exception) {
            Log.w(TAG, "Biometric check failed")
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
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            } catch (_: Exception) {
                Log.w(TAG, "Could not open security settings")
            }
        }
    }

    fun cancelAuthentication() {
        try {
            cancellationSignal?.cancel()
        } catch (_: Exception) {
        }
        cancellationSignal = null
    }

    private fun showCryptoPrompt(
        activity: Activity,
        title: String,
        subtitle: String,
        cipher: Cipher,
        onAuthenticated: (Cipher) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            cancellationSignal?.cancel()
            val signal = CancellationSignal()
            cancellationSignal = signal
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton("Use PIN", executor) { _, _ -> onError("Cancelled. Use your PIN.") }
                .build()
            prompt.authenticate(
                BiometricPrompt.CryptoObject(cipher),
                signal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        val authenticated = result?.cryptoObject?.cipher
                        if (authenticated != null) {
                            onAuthenticated(authenticated)
                        } else {
                            onError("Biometric unlock failed. Use your PIN.")
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onError(errString?.toString() ?: "Authentication cancelled")
                    }
                    // A non-matching finger keeps the prompt open for another try.
                }
            )
        } catch (_: SecurityException) {
            Log.w(TAG, "Biometric permission unavailable")
            onError("Biometric permission not available. Use your PIN.")
        } catch (_: Exception) {
            Log.w(TAG, "BiometricPrompt failed")
            onError("Biometrics unavailable. Use your PIN.")
        }
    }

    /**
     * Unlocks the real session with a key-bound biometric. Without a valid biometric key (not enrolled,
     * or invalidated by a new fingerprint) biometrics are unavailable and the PIN is required.
     */
    fun authenticateWithBiometrics(
        activity: Activity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        ensureLoaded(activity)
        if (!_securityState.value.biometricEnabled) {
            onError("Biometric unlock is disabled. Use your PIN.")
            return
        }
        val cipher = vault.createBiometricUnlockCipher(activity)
        if (cipher == null) {
            onError("Biometric unlock is unavailable. Use your PIN.")
            return
        }
        showCryptoPrompt(
            activity = activity,
            title = "Unlock",
            subtitle = "Confirm your identity",
            cipher = cipher,
            onAuthenticated = { authenticated ->
                if (vault.unlockWithBiometricCipher(app(activity), authenticated)) {
                    lockout(activity).reset()
                    _isDecoyMode.value = false
                    _isRealSession.value = true
                    unlock()
                    onSuccess()
                } else {
                    onError("Biometric unlock failed. Use your PIN.")
                }
            },
            onError = onError
        )
    }

    // ---------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------

    /** Replaces Keystore, VaultCrypto and the clock. Unit tests only. */
    @VisibleForTesting
    fun installForTesting(keys: PinKeyMaterial, vaultBinding: VaultBinding, clock: LockoutClock? = null) {
        keysOverride = keys
        vault = vaultBinding
        clockOverride = clock
        lockoutPolicy = null
    }

    /** Drops every in-memory cache, as a process restart would. Unit tests only. */
    @VisibleForTesting
    fun simulateRestartForTesting() {
        synchronized(stateLock) {
            record = null
            unreadable = false
            lockoutPolicy = null
        }
        clearTokens()
        _isRealSession.value = false
        _isDecoyMode.value = false
    }

    @VisibleForTesting
    internal fun slotNeedsMigrationForTesting(role: PinRole): Boolean? = record?.slot(role)?.hash?.needsMigration

    /** Resets all in-memory and persisted security state. Unit tests only. */
    @VisibleForTesting
    fun resetForTesting(context: Context) {
        cancelAuthentication()
        val app = app(context)
        synchronized(stateLock) {
            record = null
            unreadable = false
            legacyImportAllowed = false
            lockoutPolicy = null
        }
        clearTokens()
        _securityState.value = SecurityState()
        _isLocked.value = false
        _isDecoyMode.value = false
        _isRealSession.value = false
        _pinConfiguredState.value = false
        _isVaultSessionUnlocked.value = false
        try {
            app.getSharedPreferences(SecurityStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
            app.getSharedPreferences(LOCKOUT_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
            val legacy = app.getSharedPreferences(SecurityStore.LEGACY_PREFS, Context.MODE_PRIVATE).edit()
            SecurityStore.LEGACY_KEYS.forEach { legacy.remove(it) }
            legacy.commit()
        } catch (_: Exception) {
        }
    }
}
