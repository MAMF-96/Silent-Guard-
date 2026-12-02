package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.datastore.CleanupPolicy
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import com.example.domain.usecase.SwitchLauncherAliasUseCase
import com.example.security.AppSecurityManager
import com.example.stealth.LauncherAlias
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val switchLauncherAliasUseCase: SwitchLauncherAliasUseCase
) : ViewModel() {

    val userSettings: StateFlow<UserSettings> = preferencesRepository.userSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _aliasSwitchMessage = MutableStateFlow<String?>(null)
    val aliasSwitchMessage: StateFlow<String?> = _aliasSwitchMessage.asStateFlow()

    fun updateSegmentDuration(seconds: Int) {
        viewModelScope.launch {
            preferencesRepository.setSegmentDuration(seconds)
        }
    }

    fun updateRecordAudio(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setRecordAudio(enabled)
        }
    }

    fun updateStorageLimitMb(mb: Long) {
        viewModelScope.launch {
            preferencesRepository.setStorageLimitMb(mb)
        }
    }

    fun updateCleanupPolicy(policy: CleanupPolicy) {
        viewModelScope.launch {
            preferencesRepository.setCleanupPolicy(policy)
        }
    }

    fun updatePreferredLens(facing: String) {
        viewModelScope.launch {
            preferencesRepository.setPreferredLens(facing)
        }
    }

    fun updateVideoQuality(quality: com.example.camera.VideoQualityOption) {
        viewModelScope.launch {
            preferencesRepository.setVideoQuality(quality)
        }
    }

    fun updateVideoFps(fps: Int) {
        viewModelScope.launch {
            preferencesRepository.setVideoFps(fps)
        }
    }

    fun updatePhotoQuality(quality: com.example.camera.PhotoQualityOption) {
        viewModelScope.launch {
            preferencesRepository.setPhotoQuality(quality)
        }
    }

    fun updateJpegQuality(quality: Int) {
        viewModelScope.launch {
            preferencesRepository.setJpegQuality(quality)
        }
    }

    fun updateAudioFormat(format: com.example.camera.AudioFormat) {
        viewModelScope.launch {
            preferencesRepository.setAudioFormat(format)
        }
    }

    fun updateAudioBitrate(bitrate: com.example.camera.AudioBitrate) {
        viewModelScope.launch {
            preferencesRepository.setAudioBitrate(bitrate)
        }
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

    // --- App Security & PIN / Biometric Methods ---
    // Every sensitive change re-verifies the current REAL PIN here (defense in depth: the UI also
    // gates these actions behind a PIN dialog). Decoy/panic PINs never authorize a change.

    private fun securityContext() = preferencesRepository.context

    private fun currentRealHash(): String =
        userSettings.value.pinCodeHash.ifBlank { AppSecurityManager.getCachedPinHash(securityContext()) }

    /** Returns true when the change may proceed. No real PIN configured means nothing to protect. */
    private suspend fun authorizeSensitiveChange(currentPin: String): Boolean {
        if (AppSecurityManager.isDecoyMode.value) {
            _aliasSwitchMessage.value = "This setting is unavailable."
            return false
        }
        val realHash = currentRealHash()
        if (realHash.isBlank()) return true
        val ok = withContext(Dispatchers.Default) { AppSecurityManager.verifyPin(currentPin, realHash) }
        if (!ok) {
            _aliasSwitchMessage.value = "Current PIN incorrect. Change rejected."
        }
        return ok
    }

    /** True if [pin] matches any of the given stored hashes (used to keep real/decoy/panic PINs distinct). */
    private suspend fun pinCollides(pin: String, vararg hashes: String): Boolean =
        withContext(Dispatchers.Default) {
            hashes.any { it.isNotBlank() && AppSecurityManager.verifyPin(pin, it) }
        }

    private fun decoyHash(): String =
        userSettings.value.decoyPinCodeHash.ifBlank { AppSecurityManager.getCachedDecoyPinHash(securityContext()) }

    private fun panicHash(): String =
        userSettings.value.panicPinCodeHash.ifBlank { AppSecurityManager.getCachedPanicPinHash(securityContext()) }

    /** Enabling needs no PIN; disabling (which also resets the PIN) requires the current real PIN. */
    fun setAppLockEnabled(enabled: Boolean, currentPin: String = "") {
        viewModelScope.launch {
            val hasPin = currentRealHash().isNotBlank()
            if (enabled && !hasPin) {
                _aliasSwitchMessage.value = "PIN required: Configure a security PIN before enabling App Lock."
                preferencesRepository.setAppLockEnabled(false)
                return@launch
            }
            if (!enabled) {
                if (!authorizeSensitiveChange(currentPin)) return@launch
                // Disabling app security lock resets the PIN code
                AppSecurityManager.clearPin(securityContext())
                preferencesRepository.setPinCodeHash("")
                preferencesRepository.setAppLockEnabled(false)
                AppSecurityManager.unlock()
                _aliasSwitchMessage.value = "App lock disabled. PIN code reset."
            } else {
                if (AppSecurityManager.isDecoyMode.value) return@launch
                preferencesRepository.setAppLockEnabled(true)
                _aliasSwitchMessage.value = "App lock enabled."
            }
        }
    }

    /** Sets a new 4-8 digit PIN. When a PIN already exists, [currentPin] must be the current real PIN. */
    fun setPinCode(pin: String, currentPin: String = "") {
        if (!AppSecurityManager.isValidPinFormat(pin)) {
            _aliasSwitchMessage.value = "PIN must be 4 to 8 digits."
            return
        }
        viewModelScope.launch {
            if (!authorizeSensitiveChange(currentPin)) return@launch
            if (pinCollides(pin, decoyHash(), panicHash())) {
                _aliasSwitchMessage.value = "Security PIN must differ from the decoy and panic PINs."
                return@launch
            }
            val hash = withContext(Dispatchers.Default) { AppSecurityManager.hashPin(pin) }
            AppSecurityManager.setCachedPin(
                context = securityContext(),
                hash = hash,
                appLockEnabled = true,
                lockVaultOnly = userSettings.value.lockVaultOnly,
                biometricEnabled = userSettings.value.biometricUnlockEnabled
            )
            preferencesRepository.setPinCodeHash(hash)
            preferencesRepository.setAppLockEnabled(true)
            _aliasSwitchMessage.value = "Security PIN code set successfully. App lock enabled."
        }
    }

    fun removePinCode(currentPin: String) {
        viewModelScope.launch {
            if (!authorizeSensitiveChange(currentPin)) return@launch
            AppSecurityManager.clearPin(securityContext())
            preferencesRepository.setPinCodeHash("")
            preferencesRepository.setAppLockEnabled(false)
            AppSecurityManager.unlock()
            _aliasSwitchMessage.value = "PIN deleted. App lock automatically disabled."
        }
    }

    /** Enabling biometric unlock requires the current real PIN; disabling does not. */
    fun setBiometricUnlockEnabled(enabled: Boolean, currentPin: String = "") {
        viewModelScope.launch {
            if (enabled && !authorizeSensitiveChange(currentPin)) return@launch
            if (AppSecurityManager.isDecoyMode.value) return@launch
            preferencesRepository.setBiometricUnlockEnabled(enabled)
            if (enabled) {
                preferencesRepository.setAppLockEnabled(true)
                _aliasSwitchMessage.value = "Biometric unlock activated."
            } else {
                _aliasSwitchMessage.value = "Biometric unlock disabled."
            }
        }
    }

    fun setLockVaultOnly(enabled: Boolean, currentPin: String) {
        viewModelScope.launch {
            if (!authorizeSensitiveChange(currentPin)) return@launch
            preferencesRepository.setLockVaultOnly(enabled)
            AppSecurityManager.setVaultSessionUnlocked(false)
            _aliasSwitchMessage.value = if (enabled) "Lock restricted to Vault only." else "Lock applied to entire app."
        }
    }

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
        viewModelScope.launch {
            preferencesRepository.setHardwareTriggerServiceEnabled(enabled)
            if (enabled) {
                com.example.service.HardwareTriggerService.start(context)
                _aliasSwitchMessage.value = "Hardware button listener service armed."
            } else {
                com.example.service.HardwareTriggerService.stop(context)
                _aliasSwitchMessage.value = "Hardware button listener service stopped."
            }
        }
    }

    fun updateHardwareSequenceType(type: com.example.trigger.HardwareSequenceType) {
        viewModelScope.launch {
            val currentPhotoSeq = userSettings.value.photoSequenceType
            val currentAudioSeq = userSettings.value.audioSequenceType
            if (currentPhotoSeq == type) {
                val alternatePhotoSeq = com.example.trigger.HardwareSequenceType.entries.firstOrNull { it != type && it != currentAudioSeq }
                    ?: com.example.trigger.HardwareSequenceType.UP_DOWN_UP
                preferencesRepository.setPhotoSequenceType(alternatePhotoSeq)
                preferencesRepository.setPhotoSequenceClicks(alternatePhotoSeq.defaultClicks)
                com.example.trigger.HardwareTriggerController.detectorB.sequenceType = alternatePhotoSeq
            }
            if (currentAudioSeq == type) {
                val alternateAudioSeq = com.example.trigger.HardwareSequenceType.entries.firstOrNull { it != type && it != currentPhotoSeq }
                    ?: com.example.trigger.HardwareSequenceType.UP_UP_DOWN
                preferencesRepository.setAudioSequenceType(alternateAudioSeq)
                com.example.trigger.HardwareTriggerController.detectorC.sequenceType = alternateAudioSeq
            }
            preferencesRepository.setHardwareSequenceType(type)
            preferencesRepository.setHardwareSequenceClicks(type.defaultClicks)
            com.example.trigger.HardwareTriggerController.detectorA.sequenceType = type
            com.example.trigger.HardwareTriggerController.resetProgress()
        }
    }

    fun updateHardwareSequenceClicks(clicks: Int) {
        viewModelScope.launch {
            preferencesRepository.setHardwareSequenceClicks(clicks)
            com.example.trigger.HardwareTriggerController.resetProgress()
        }
    }

    fun updateHardwareSequenceTimeout(timeoutMs: Long) {
        viewModelScope.launch {
            preferencesRepository.setHardwareSequenceTimeout(timeoutMs)
            com.example.trigger.HardwareTriggerController.detectorA.sequenceWindowTimeoutMs = timeoutMs
            com.example.trigger.HardwareTriggerController.detectorB.sequenceWindowTimeoutMs = timeoutMs
            com.example.trigger.HardwareTriggerController.detectorC.sequenceWindowTimeoutMs = timeoutMs
            com.example.trigger.HardwareTriggerController.resetProgress()
        }
    }

    // --- Emergency Photo Capture (Sequence B) Settings ---

    fun updateEmergencyPhotosEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (!enabled) {
                com.example.camera.EmergencyPhotoCaptureController.stopPhotoCapture(
                    preferencesRepository.context,
                    "Emergency photos toggled off"
                )
            }
            preferencesRepository.setEmergencyPhotosEnabled(enabled)
            com.example.trigger.HardwareTriggerController.configureDetector(
                userSettings.value.copy(emergencyPhotosEnabled = enabled)
            )
            _aliasSwitchMessage.value = if (enabled) "Emergency photo capture enabled." else "Emergency photo capture disabled."
        }
    }

    fun updatePhotoSequenceType(type: com.example.trigger.HardwareSequenceType) {
        viewModelScope.launch {
            val currentVideoSeq = userSettings.value.hardwareSequenceType
            val currentAudioSeq = userSettings.value.audioSequenceType
            if (currentVideoSeq == type) {
                val alternateVideoSeq = com.example.trigger.HardwareSequenceType.entries.firstOrNull { it != type && it != currentAudioSeq }
                    ?: com.example.trigger.HardwareSequenceType.DOWN_UP_DOWN
                preferencesRepository.setHardwareSequenceType(alternateVideoSeq)
                preferencesRepository.setHardwareSequenceClicks(alternateVideoSeq.defaultClicks)
                com.example.trigger.HardwareTriggerController.detectorA.sequenceType = alternateVideoSeq
            }
            if (currentAudioSeq == type) {
                val alternateAudioSeq = com.example.trigger.HardwareSequenceType.entries.firstOrNull { it != type && it != currentVideoSeq }
                    ?: com.example.trigger.HardwareSequenceType.UP_UP_DOWN
                preferencesRepository.setAudioSequenceType(alternateAudioSeq)
                com.example.trigger.HardwareTriggerController.detectorC.sequenceType = alternateAudioSeq
            }
            preferencesRepository.setPhotoSequenceType(type)
            preferencesRepository.setPhotoSequenceClicks(type.defaultClicks)
            com.example.trigger.HardwareTriggerController.detectorB.sequenceType = type
            com.example.trigger.HardwareTriggerController.resetProgress()
        }
    }

    fun updatePhotoSequenceClicks(clicks: Int) {
        viewModelScope.launch {
            preferencesRepository.setPhotoSequenceClicks(clicks)
            com.example.trigger.HardwareTriggerController.resetProgress()
        }
    }

    fun updatePhotoSequenceTimeout(timeoutMs: Long) {
        viewModelScope.launch {
            updateHardwareSequenceTimeout(timeoutMs)
        }
    }

    // --- Emergency Audio Capture (Sequence C) Settings ---

    fun updateEmergencyAudioEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (!enabled) {
                com.example.audio.EmergencyAudioRecordingController.stopRecording(preferencesRepository.context)
            }
            preferencesRepository.setEmergencyAudioEnabled(enabled)
            com.example.trigger.HardwareTriggerController.configureDetector(
                userSettings.value.copy(emergencyAudioEnabled = enabled)
            )
            _aliasSwitchMessage.value = if (enabled) "Emergency audio recording enabled." else "Emergency audio recording disabled."
        }
    }

    fun updateAudioSequenceType(type: com.example.trigger.HardwareSequenceType) {
        viewModelScope.launch {
            val currentVideoSeq = userSettings.value.hardwareSequenceType
            val currentPhotoSeq = userSettings.value.photoSequenceType
            if (currentVideoSeq == type) {
                val alternateVideoSeq = com.example.trigger.HardwareSequenceType.entries.firstOrNull { it != type && it != currentPhotoSeq }
                    ?: com.example.trigger.HardwareSequenceType.DOWN_UP_DOWN
                preferencesRepository.setHardwareSequenceType(alternateVideoSeq)
                preferencesRepository.setHardwareSequenceClicks(alternateVideoSeq.defaultClicks)
                com.example.trigger.HardwareTriggerController.detectorA.sequenceType = alternateVideoSeq
            }
            if (currentPhotoSeq == type) {
                val alternatePhotoSeq = com.example.trigger.HardwareSequenceType.entries.firstOrNull { it != type && it != currentVideoSeq }
                    ?: com.example.trigger.HardwareSequenceType.UP_DOWN_UP
                preferencesRepository.setPhotoSequenceType(alternatePhotoSeq)
                preferencesRepository.setPhotoSequenceClicks(alternatePhotoSeq.defaultClicks)
                com.example.trigger.HardwareTriggerController.detectorB.sequenceType = alternatePhotoSeq
            }
            preferencesRepository.setAudioSequenceType(type)
            com.example.trigger.HardwareTriggerController.detectorC.sequenceType = type
            com.example.trigger.HardwareTriggerController.resetProgress()
        }
    }

    fun updateDiscreetVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDiscreetVibrationEnabled(enabled)
        }
    }

    fun updateStartAtBootEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setStartAtBootEnabled(enabled)
        }
    }

    fun updateStealthNotificationMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setStealthNotificationMode(enabled)
        }
    }

    fun toggleShakeTrigger(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setShakeTriggerEnabled(enabled)
            _aliasSwitchMessage.value = if (enabled) "Shake gesture trigger armed." else "Shake gesture trigger disabled."
        }
    }

    fun updateShakeSensitivity(sensitivity: Float) {
        viewModelScope.launch {
            preferencesRepository.setShakeSensitivity(sensitivity)
        }
    }

    fun toggleFakeCrashOnWrongPin(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setFakeCrashOnWrongPin(enabled)
            _aliasSwitchMessage.value = if (enabled) "Fake crash disguise active." else "Standard PIN error active."
        }
    }

    fun toggleCalculatorDisguise(enabled: Boolean) {
        viewModelScope.launch {
            val hasPin = userSettings.value.pinCodeHash.isNotBlank() || com.example.security.AppSecurityManager.hasPinConfigured(preferencesRepository.context)
            if (enabled && !hasPin) {
                _aliasSwitchMessage.value = "Security PIN required! Set up a PIN first in Security & Options."
                preferencesRepository.setCalculatorDisguiseEnabled(false)
                return@launch
            }
            preferencesRepository.setCalculatorDisguiseEnabled(enabled)
            _aliasSwitchMessage.value = if (enabled) "Calculator Disguise Launch active." else "Calculator Disguise disabled."
        }
    }

    /** Requires the current real PIN. A blank [pin] disables the panic PIN. */
    fun updatePanicPin(pin: String, currentPin: String) {
        viewModelScope.launch {
            if (currentRealHash().isBlank()) {
                _aliasSwitchMessage.value = "Set up a security PIN first."
                return@launch
            }
            if (!authorizeSensitiveChange(currentPin)) return@launch
            if (pin.isBlank()) {
                preferencesRepository.setPanicPinCodeHash("")
                _aliasSwitchMessage.value = "Panic Wipe PIN disabled."
                return@launch
            }
            if (!AppSecurityManager.isValidPinFormat(pin)) {
                _aliasSwitchMessage.value = "PIN must be 4 to 8 digits."
                return@launch
            }
            if (pinCollides(pin, currentRealHash(), decoyHash())) {
                _aliasSwitchMessage.value = "Panic PIN must differ from the security and decoy PINs."
                return@launch
            }
            val hash = withContext(Dispatchers.Default) { AppSecurityManager.hashPin(pin) }
            preferencesRepository.setPanicPinCodeHash(hash)
            _aliasSwitchMessage.value = "Panic Wipe PIN configured."
        }
    }

    fun clearPanicPin(currentPin: String) {
        viewModelScope.launch {
            if (!authorizeSensitiveChange(currentPin)) return@launch
            preferencesRepository.setPanicPinCodeHash("")
            _aliasSwitchMessage.value = "Panic Wipe PIN cleared."
        }
    }

    /** Requires the current real PIN. A blank [pin] disables the decoy PIN. */
    fun updateDecoyPin(pin: String, currentPin: String) {
        viewModelScope.launch {
            if (currentRealHash().isBlank()) {
                _aliasSwitchMessage.value = "Set up a security PIN first."
                return@launch
            }
            if (!authorizeSensitiveChange(currentPin)) return@launch
            if (pin.isBlank()) {
                preferencesRepository.setDecoyPinCodeHash("")
                _aliasSwitchMessage.value = "Decoy PIN disabled."
                return@launch
            }
            if (!AppSecurityManager.isValidPinFormat(pin)) {
                _aliasSwitchMessage.value = "PIN must be 4 to 8 digits."
                return@launch
            }
            if (pinCollides(pin, currentRealHash(), panicHash())) {
                _aliasSwitchMessage.value = "Decoy PIN must differ from the security and panic PINs."
                return@launch
            }
            val hash = withContext(Dispatchers.Default) { AppSecurityManager.hashPin(pin) }
            preferencesRepository.setDecoyPinCodeHash(hash)
            _aliasSwitchMessage.value = "Decoy PIN configured."
        }
    }

    fun clearDecoyPin(currentPin: String) {
        viewModelScope.launch {
            if (!authorizeSensitiveChange(currentPin)) return@launch
            preferencesRepository.setDecoyPinCodeHash("")
            _aliasSwitchMessage.value = "Decoy PIN cleared."
        }
    }
}
