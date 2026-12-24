package com.example.ui.viewmodel

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.datastore.CleanupPolicy
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import com.example.domain.usecase.SwitchLauncherAliasUseCase
import com.example.security.AppSecurityManager
import com.example.security.PinRole
import com.example.security.SecurityChange
import com.example.security.VerifiedPin
import com.example.service.HardwareTriggerService
import com.example.stealth.LauncherAlias
import com.example.trigger.HardwareSequenceType
import com.example.trigger.HardwareTriggerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The three hardware-button trigger sequences. */
enum class TriggerSlot { VIDEO, PHOTO, AUDIO }

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val switchLauncherAliasUseCase: SwitchLauncherAliasUseCase
) : ViewModel() {

    val userSettings: StateFlow<UserSettings> = preferencesRepository.userSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _aliasSwitchMessage = MutableStateFlow<String?>(null)
    val aliasSwitchMessage: StateFlow<String?> = _aliasSwitchMessage.asStateFlow()

    /** True in a decoy/panic session. The UI must show storage and trigger settings read-only. */
    val isDecoySession: StateFlow<Boolean> = AppSecurityManager.isDecoySession

    /** True while storage, auto-delete and trigger settings may not be changed (no real-PIN session). */
    val protectedSettingsReadOnly: StateFlow<Boolean> = AppSecurityManager.isRealSession
        .map { !it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, !AppSecurityManager.isRealSession.value)

    /** Biometrics never open the decoy. Show this next to the biometric switch. */
    val biometricWarning: String = AppSecurityManager.BIOMETRIC_REAL_VAULT_WARNING

    private fun securityContext() = preferencesRepository.context

    /**
     * Storage quota, auto-delete and triggers can delete evidence or disarm protection, so they
     * change only in a real-PIN session. Returns false (and says why) otherwise.
     */
    private fun protectedChangeAllowed(): Boolean {
        if (AppSecurityManager.isDecoySession.value) {
            _aliasSwitchMessage.value = "This setting is unavailable."
            return false
        }
        if (!AppSecurityManager.isRealSession.value) {
            _aliasSwitchMessage.value = "Unlock with your security PIN to change this setting."
            return false
        }
        return true
    }

    private fun reportWrite(ok: Boolean) {
        if (!ok) _aliasSwitchMessage.value = "Could not save the setting. Please try again."
    }

    private suspend fun currentSettings(): UserSettings = try {
        preferencesRepository.userSettingsFlow.first()
    } catch (e: Exception) {
        userSettings.value
    }

    /** Re-applies trigger settings through the controller (detectors and its fast cache). */
    private suspend fun reconfigureTriggers() {
        HardwareTriggerController.configureDetector(currentSettings(), securityContext())
        HardwareTriggerController.resetProgress()
    }

    fun updateSegmentDuration(seconds: Int) {
        viewModelScope.launch { reportWrite(preferencesRepository.setSegmentDuration(seconds)) }
    }

    fun updateRecordAudio(enabled: Boolean) {
        viewModelScope.launch { reportWrite(preferencesRepository.setRecordAudio(enabled)) }
    }

    fun updateStorageLimitMb(mb: Long) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch { reportWrite(preferencesRepository.setStorageLimitMb(mb)) }
    }

    fun updateCleanupPolicy(policy: CleanupPolicy) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch { reportWrite(preferencesRepository.setCleanupPolicy(policy)) }
    }

    fun updatePreferredLens(facing: String) {
        viewModelScope.launch { reportWrite(preferencesRepository.setPreferredLens(facing)) }
    }

    fun updateVideoQuality(quality: com.example.camera.VideoQualityOption) {
        viewModelScope.launch { reportWrite(preferencesRepository.setVideoQuality(quality)) }
    }

    fun updateVideoFps(fps: Int) {
        viewModelScope.launch { reportWrite(preferencesRepository.setVideoFps(fps)) }
    }

    fun updatePhotoQuality(quality: com.example.camera.PhotoQualityOption) {
        viewModelScope.launch { reportWrite(preferencesRepository.setPhotoQuality(quality)) }
    }

    fun updateJpegQuality(quality: Int) {
        viewModelScope.launch { reportWrite(preferencesRepository.setJpegQuality(quality)) }
    }

    fun updateAudioFormat(format: com.example.camera.AudioFormat) {
        viewModelScope.launch { reportWrite(preferencesRepository.setAudioFormat(format)) }
    }

    fun updateAudioBitrate(bitrate: com.example.camera.AudioBitrate) {
        viewModelScope.launch { reportWrite(preferencesRepository.setAudioBitrate(bitrate)) }
    }

    fun updateThemeMode(mode: com.example.data.datastore.AppThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun updateAccentTheme(accent: com.example.data.datastore.AppAccentTheme) {
        viewModelScope.launch {
            preferencesRepository.setAccentTheme(accent)
        }
    }

    fun applyCustomProfile(name: String, preferredAlias: com.example.stealth.LauncherAlias? = null) {
        viewModelScope.launch {
            preferencesRepository.setCustomMaskName(name)
            val targetAlias = preferredAlias ?: switchLauncherAliasUseCase.resolveAliasForName(name)
            val result = switchLauncherAliasUseCase.applyCustomProfile(name, targetAlias)
            if (result.isSuccess) {
                _aliasSwitchMessage.value = "Launcher app drawer updated: Disguise profile active as '${name.ifBlank { targetAlias.name }}' (${targetAlias.aliasName})."
            } else {
                _aliasSwitchMessage.value = "Disguise profile updated: $name"
            }
        }
    }

    fun updateCustomMaskName(name: String, preferredAlias: com.example.stealth.LauncherAlias? = null) {
        applyCustomProfile(name, preferredAlias)
    }

    fun resolveAliasForName(name: String): com.example.stealth.LauncherAlias {
        return switchLauncherAliasUseCase.resolveAliasForName(name)
    }

    fun pinCustomShortcut(
        context: android.content.Context,
        name: String,
        glyph: com.example.stealth.CustomIconGlyph,
        theme: com.example.stealth.CustomColorTheme
    ) {
        val success = com.example.stealth.CustomShortcutManager.pinCustomShortcut(context, name, glyph, theme)
        if (success) {
            _aliasSwitchMessage.value = "Pinned custom shortcut \"$name\" to home screen!"
            applyCustomProfile(name)
        } else {
            _aliasSwitchMessage.value = "Home screen launcher shortcut pinning not supported on this device/launcher."
        }
    }

    fun pinCustomShortcutWithCustomIcon(
        context: android.content.Context,
        name: String,
        bitmap: android.graphics.Bitmap
    ) {
        val formattedIcon = com.example.stealth.CustomShortcutManager.createCustomImageShortcutBitmap(bitmap)
        val success = com.example.stealth.CustomShortcutManager.pinShortcutWithBitmap(context, name, formattedIcon)
        if (success) {
            _aliasSwitchMessage.value = "Pinned shortcut \"$name\" with custom browsed icon to home screen!"
            viewModelScope.launch {
                val savedPath = com.example.stealth.CustomShortcutManager.saveCustomIconToDisk(context, formattedIcon)
                preferencesRepository.setCustomIconPath(savedPath)
                applyCustomProfile(name)
            }
        } else {
            _aliasSwitchMessage.value = "Home screen launcher shortcut pinning not supported on this device/launcher."
        }
    }

    fun setCustomIconBitmap(context: android.content.Context, bitmap: android.graphics.Bitmap) {
        viewModelScope.launch {
            val formattedIcon = com.example.stealth.CustomShortcutManager.createCustomImageShortcutBitmap(bitmap)
            val savedPath = com.example.stealth.CustomShortcutManager.saveCustomIconToDisk(context, formattedIcon)
            preferencesRepository.setCustomIconPath(savedPath)
            _aliasSwitchMessage.value = "Custom icon from file manager loaded and saved."
        }
    }

    fun clearCustomIcon() {
        viewModelScope.launch {
            preferencesRepository.setCustomIconPath("")
            _aliasSwitchMessage.value = "Custom browsed icon cleared."
        }
    }

    fun saveCustomNameAndIcon(
        context: android.content.Context,
        name: String,
        bitmap: android.graphics.Bitmap?
    ) {
        viewModelScope.launch {
            preferencesRepository.setCustomMaskName(name)
            if (bitmap != null) {
                val formattedIcon = com.example.stealth.CustomShortcutManager.createCustomImageShortcutBitmap(bitmap)
                val savedPath = com.example.stealth.CustomShortcutManager.saveCustomIconToDisk(context, formattedIcon)
                preferencesRepository.setCustomIconPath(savedPath)
            }
            switchLauncherAliasUseCase.applyCustomProfile(name)
            _aliasSwitchMessage.value = "Launcher disguise profile '$name' applied to app drawer."
        }
    }

    // --- App Security & PIN / Biometric ---
    // Every sensitive change needs a VerifiedPin from AppSecurityManager.verifyCurrentRealPin (the
    // PIN dialog), which applies the lockout. Decoy/panic PINs never yield one.

    private fun showResult(result: SecurityChange, success: String) {
        _aliasSwitchMessage.value = when (result) {
            SecurityChange.Ok -> success
            is SecurityChange.Refused -> result.message
            is SecurityChange.Failed -> result.message
        }
    }

    private inline fun <T> withPinChars(pin: String, block: (CharArray) -> T): T {
        val chars = pin.toCharArray()
        return try {
            block(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    /** Enabling needs an existing PIN; disabling removes the PIN and needs [verified]. */
    fun setAppLockEnabled(enabled: Boolean, verified: VerifiedPin = VerifiedPin.NotRequired) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                AppSecurityManager.setAppLockEnabled(securityContext(), enabled, verified)
            }
            showResult(result, if (enabled) "App lock enabled." else "App lock disabled. PIN code reset.")
        }
    }

    /** Sets a new 4-12 digit PIN. When a PIN already exists, [verified] must come from the PIN dialog. */
    fun setPinCode(pin: String, verified: VerifiedPin = VerifiedPin.NotRequired) {
        if (!AppSecurityManager.isValidPinFormat(pin)) {
            _aliasSwitchMessage.value = "PIN must be 4 to 12 digits."
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                withPinChars(pin) { AppSecurityManager.setRealPin(securityContext(), it, verified) }
            }
            showResult(result, "Security PIN code set successfully. App lock enabled.")
        }
    }

    fun removePinCode(verified: VerifiedPin) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                AppSecurityManager.removeRealPin(securityContext(), verified)
            }
            showResult(result, "PIN deleted. App lock automatically disabled.")
        }
    }

    /**
     * Enabling shows a BiometricPrompt bound to the vault key and needs [verified] and an [activity].
     * Disabling needs neither.
     */
    fun setBiometricUnlockEnabled(
        enabled: Boolean,
        verified: VerifiedPin = VerifiedPin.NotRequired,
        activity: Activity? = null
    ) {
        if (!enabled) {
            viewModelScope.launch {
                val result = withContext(Dispatchers.Default) { AppSecurityManager.disableBiometric(securityContext()) }
                showResult(result, "Biometric unlock disabled.")
            }
            return
        }
        if (activity == null) {
            _aliasSwitchMessage.value = "Biometric setup could not start. Please try again."
            return
        }
        AppSecurityManager.enrollBiometric(activity, verified) { result ->
            showResult(result, "Biometric unlock activated. $biometricWarning")
        }
    }

    fun setLockVaultOnly(enabled: Boolean, verified: VerifiedPin) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                AppSecurityManager.setLockVaultOnly(securityContext(), enabled, verified)
            }
            AppSecurityManager.setVaultSessionUnlocked(false)
            showResult(result, if (enabled) "Lock restricted to Vault only." else "Lock applied to entire app.")
        }
    }

    private fun updateRolePin(role: PinRole, pin: String?, verified: VerifiedPin, success: String) {
        if (pin != null && !AppSecurityManager.isValidPinFormat(pin)) {
            _aliasSwitchMessage.value = "PIN must be 4 to 12 digits."
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                if (pin == null) {
                    AppSecurityManager.setRolePin(securityContext(), role, null, verified)
                } else {
                    withPinChars(pin) { AppSecurityManager.setRolePin(securityContext(), role, it, verified) }
                }
            }
            showResult(result, success)
        }
    }

    /** A blank [pin] disables the panic PIN. */
    fun updatePanicPin(pin: String, verified: VerifiedPin) {
        if (pin.isBlank()) {
            updateRolePin(PinRole.PANIC, null, verified, "Panic Wipe PIN disabled.")
        } else {
            updateRolePin(PinRole.PANIC, pin, verified, "Panic Wipe PIN configured.")
        }
    }

    fun clearPanicPin(verified: VerifiedPin) = updateRolePin(PinRole.PANIC, null, verified, "Panic Wipe PIN cleared.")

    /** A blank [pin] disables the decoy PIN. */
    fun updateDecoyPin(pin: String, verified: VerifiedPin) {
        if (pin.isBlank()) {
            updateRolePin(PinRole.DECOY, null, verified, "Decoy PIN disabled.")
        } else {
            updateRolePin(PinRole.DECOY, pin, verified, "Decoy PIN configured.")
        }
    }

    fun clearDecoyPin(verified: VerifiedPin) = updateRolePin(PinRole.DECOY, null, verified, "Decoy PIN cleared.")

    fun switchLauncherAlias(alias: LauncherAlias) {
        viewModelScope.launch {
            preferencesRepository.setCustomMaskName("")
            preferencesRepository.setCustomIconPath("")
            val result = switchLauncherAliasUseCase(alias)
            if (result.isSuccess) {
                _aliasSwitchMessage.value = "Launcher app drawer updated: Active profile switched to ${alias.aliasName}."
            } else {
                _aliasSwitchMessage.value = "Failed to switch alias: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun clearAliasMessage() {
        _aliasSwitchMessage.value = null
    }

    // --- Hardware Trigger Service Controls ---

    fun toggleHardwareTriggerService(context: android.content.Context, enabled: Boolean) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            if (!preferencesRepository.setHardwareTriggerServiceEnabled(enabled)) {
                reportWrite(false)
                return@launch
            }
            reconfigureTriggers()
            if (enabled) {
                HardwareTriggerService.start(context)
                _aliasSwitchMessage.value = "Hardware button listener service armed."
            } else {
                HardwareTriggerService.stop(context)
                _aliasSwitchMessage.value = "Hardware button listener service stopped."
            }
        }
    }

    private fun sequenceOf(settings: UserSettings, slot: TriggerSlot): HardwareSequenceType = when (slot) {
        TriggerSlot.VIDEO -> settings.hardwareSequenceType
        TriggerSlot.PHOTO -> settings.photoSequenceType
        TriggerSlot.AUDIO -> settings.audioSequenceType
    }

    private suspend fun persistSequence(slot: TriggerSlot, type: HardwareSequenceType): Boolean = when (slot) {
        TriggerSlot.VIDEO -> preferencesRepository.setHardwareSequenceType(type) &&
            preferencesRepository.setHardwareSequenceClicks(type.defaultClicks)
        TriggerSlot.PHOTO -> preferencesRepository.setPhotoSequenceType(type) &&
            preferencesRepository.setPhotoSequenceClicks(type.defaultClicks)
        TriggerSlot.AUDIO -> preferencesRepository.setAudioSequenceType(type)
    }

    /**
     * Assigns [type] to [slot]. Any other slot that used the same sequence moves to a free one, so
     * the three triggers always stay distinct. Applied through HardwareTriggerController.configureDetector.
     */
    fun updateSequence(slot: TriggerSlot, type: HardwareSequenceType) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            val settings = currentSettings()
            val assigned = TriggerSlot.entries.associateWith { sequenceOf(settings, it) }.toMutableMap()
            assigned[slot] = type
            for (other in TriggerSlot.entries) {
                if (other == slot || assigned.getValue(other) != type) continue
                val taken = assigned.filterKeys { it != other }.values.toSet()
                val free = HardwareSequenceType.entries.firstOrNull { it !in taken } ?: continue
                assigned[other] = free
            }
            var ok = true
            for (s in TriggerSlot.entries) {
                val newType = assigned.getValue(s)
                if (newType != sequenceOf(settings, s) || s == slot) {
                    ok = persistSequence(s, newType) && ok
                }
            }
            reportWrite(ok)
            reconfigureTriggers()
        }
    }

    fun updateHardwareSequenceType(type: HardwareSequenceType) = updateSequence(TriggerSlot.VIDEO, type)

    fun updatePhotoSequenceType(type: HardwareSequenceType) = updateSequence(TriggerSlot.PHOTO, type)

    fun updateAudioSequenceType(type: HardwareSequenceType) = updateSequence(TriggerSlot.AUDIO, type)

    fun updateHardwareSequenceClicks(clicks: Int) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            reportWrite(preferencesRepository.setHardwareSequenceClicks(clicks))
            reconfigureTriggers()
        }
    }

    /** One timeout for all sequences; persisted and re-applied through the controller. */
    fun updateHardwareSequenceTimeout(timeoutMs: Long) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            reportWrite(preferencesRepository.setHardwareSequenceTimeout(timeoutMs))
            reconfigureTriggers()
        }
    }

    // --- Emergency Photo Capture (Sequence B) Settings ---

    fun updateEmergencyPhotosEnabled(enabled: Boolean) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            if (!enabled) {
                com.example.camera.EmergencyPhotoCaptureController.stopPhotoCapture(
                    preferencesRepository.context,
                    "Emergency photos toggled off"
                )
            }
            val ok = preferencesRepository.setEmergencyPhotosEnabled(enabled)
            reconfigureTriggers()
            if (!ok) {
                reportWrite(false)
            } else {
                _aliasSwitchMessage.value = if (enabled) "Emergency photo capture enabled." else "Emergency photo capture disabled."
            }
        }
    }

    fun updatePhotoSequenceClicks(clicks: Int) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            reportWrite(preferencesRepository.setPhotoSequenceClicks(clicks))
            reconfigureTriggers()
        }
    }

    fun updatePhotoSequenceTimeout(timeoutMs: Long) = updateHardwareSequenceTimeout(timeoutMs)

    // --- Emergency Audio Capture (Sequence C) Settings ---

    fun updateEmergencyAudioEnabled(enabled: Boolean) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            if (!enabled) {
                com.example.audio.EmergencyAudioRecordingController.stopRecording(preferencesRepository.context)
            }
            val ok = preferencesRepository.setEmergencyAudioEnabled(enabled)
            reconfigureTriggers()
            if (!ok) {
                reportWrite(false)
            } else {
                _aliasSwitchMessage.value = if (enabled) "Emergency audio recording enabled." else "Emergency audio recording disabled."
            }
        }
    }

    fun updateDiscreetVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { reportWrite(preferencesRepository.setDiscreetVibrationEnabled(enabled)) }
    }

    fun updateStartAtBootEnabled(enabled: Boolean) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch { reportWrite(preferencesRepository.setStartAtBootEnabled(enabled)) }
    }

    fun updateStealthNotificationMode(enabled: Boolean) {
        viewModelScope.launch { reportWrite(preferencesRepository.setStealthNotificationMode(enabled)) }
    }

    fun toggleShakeTrigger(enabled: Boolean) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            if (!preferencesRepository.setShakeTriggerEnabled(enabled)) {
                reportWrite(false)
                return@launch
            }
            // The controller refreshes the trigger cache the service reads before deciding to run.
            reconfigureTriggers()
            val context = securityContext()
            if (enabled) HardwareTriggerService.start(context) else HardwareTriggerService.stop(context)
            _aliasSwitchMessage.value = if (enabled) "Shake gesture trigger armed." else "Shake gesture trigger disabled."
        }
    }

    fun updateShakeSensitivity(sensitivity: Float) {
        if (!protectedChangeAllowed()) return
        viewModelScope.launch {
            reportWrite(preferencesRepository.setShakeSensitivity(sensitivity))
            reconfigureTriggers()
        }
    }

    fun toggleFakeCrashOnWrongPin(enabled: Boolean) {
        viewModelScope.launch {
            val ok = preferencesRepository.setFakeCrashOnWrongPin(enabled)
            if (!ok) {
                reportWrite(false)
            } else {
                _aliasSwitchMessage.value = if (enabled) "Fake crash disguise active." else "Standard PIN error active."
            }
        }
    }

    fun toggleCalculatorDisguise(enabled: Boolean) {
        viewModelScope.launch {
            val hasPin = AppSecurityManager.hasPinConfigured(securityContext())
            if (enabled && !hasPin) {
                _aliasSwitchMessage.value = "Security PIN required! Set up a PIN first in Security & Options."
                preferencesRepository.setCalculatorDisguiseEnabled(false)
                return@launch
            }
            val ok = preferencesRepository.setCalculatorDisguiseEnabled(enabled)
            if (!ok) {
                reportWrite(false)
            } else {
                _aliasSwitchMessage.value = if (enabled) "Calculator Disguise Launch active." else "Calculator Disguise disabled."
            }
        }
    }
}
