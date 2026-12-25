package com.example.ui.viewmodel

import android.app.Activity
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import com.example.R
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

    /** Localised message text (the app context follows the per-app locale). */
    private fun str(@StringRes id: Int, vararg args: Any): String = securityContext().getString(id, *args)

    /**
     * Storage quota, auto-delete and triggers can delete evidence or disarm protection, so they
     * change only in a real-PIN session. Returns false (and says why) otherwise.
     */
    private fun protectedChangeAllowed(): Boolean {
        if (AppSecurityManager.isDecoySession.value) {
            _aliasSwitchMessage.value = str(R.string.settings_msg_unavailable)
            return false
        }
        if (!AppSecurityManager.isRealSession.value) {
            _aliasSwitchMessage.value = str(R.string.settings_msg_unlock_to_change)
            return false
        }
        return true
    }

    private fun reportWrite(ok: Boolean) {
        if (!ok) _aliasSwitchMessage.value = str(R.string.settings_msg_save_failed)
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
                _aliasSwitchMessage.value = str(R.string.settings_msg_profile_applied, name.ifBlank { targetAlias.name })
            } else {
                _aliasSwitchMessage.value = str(R.string.settings_msg_profile_updated, name)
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
            _aliasSwitchMessage.value = str(R.string.settings_msg_shortcut_pinned, name)
            applyCustomProfile(name)
        } else {
            _aliasSwitchMessage.value = str(R.string.settings_msg_shortcut_unsupported)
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
            _aliasSwitchMessage.value = str(R.string.settings_msg_shortcut_pinned, name)
            viewModelScope.launch {
                val savedPath = com.example.stealth.CustomShortcutManager.saveCustomIconToDisk(context, formattedIcon)
                preferencesRepository.setCustomIconPath(savedPath)
                applyCustomProfile(name)
            }
        } else {
            _aliasSwitchMessage.value = str(R.string.settings_msg_shortcut_unsupported)
        }
    }

    fun setCustomIconBitmap(context: android.content.Context, bitmap: android.graphics.Bitmap) {
        viewModelScope.launch {
            val formattedIcon = com.example.stealth.CustomShortcutManager.createCustomImageShortcutBitmap(bitmap)
            val savedPath = com.example.stealth.CustomShortcutManager.saveCustomIconToDisk(context, formattedIcon)
            preferencesRepository.setCustomIconPath(savedPath)
            _aliasSwitchMessage.value = str(R.string.settings_msg_icon_saved)
        }
    }

    fun clearCustomIcon() {
        viewModelScope.launch {
            preferencesRepository.setCustomIconPath("")
            _aliasSwitchMessage.value = str(R.string.settings_msg_icon_cleared)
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
            _aliasSwitchMessage.value = str(R.string.settings_msg_profile_applied, name)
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
            showResult(result, if (enabled) str(R.string.settings_msg_lock_on) else str(R.string.settings_msg_lock_off))
        }
    }

    /** Sets a new 4-12 digit PIN. When a PIN already exists, [verified] must come from the PIN dialog. */
    fun setPinCode(pin: String, verified: VerifiedPin = VerifiedPin.NotRequired) {
        if (!AppSecurityManager.isValidPinFormat(pin)) {
            _aliasSwitchMessage.value = str(R.string.settings_pin_format_error, AppSecurityManager.MIN_PIN_LENGTH, AppSecurityManager.MAX_PIN_LENGTH)
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                withPinChars(pin) { AppSecurityManager.setRealPin(securityContext(), it, verified) }
            }
            showResult(result, str(R.string.settings_msg_pin_set))
        }
    }

    fun removePinCode(verified: VerifiedPin) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                AppSecurityManager.removeRealPin(securityContext(), verified)
            }
            showResult(result, str(R.string.settings_msg_pin_removed))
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
                showResult(result, str(R.string.settings_msg_bio_off))
            }
            return
        }
        if (activity == null) {
            _aliasSwitchMessage.value = str(R.string.settings_msg_bio_failed)
            return
        }
        AppSecurityManager.enrollBiometric(activity, verified) { result ->
            showResult(result, str(R.string.settings_msg_bio_on))
        }
    }

    fun setLockVaultOnly(enabled: Boolean, verified: VerifiedPin) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                AppSecurityManager.setLockVaultOnly(securityContext(), enabled, verified)
            }
            AppSecurityManager.setVaultSessionUnlocked(false)
            showResult(result, if (enabled) str(R.string.settings_msg_scope_vault) else str(R.string.settings_msg_scope_app))
        }
    }

    private fun updateRolePin(role: PinRole, pin: String?, verified: VerifiedPin, success: String) {
        if (pin != null && !AppSecurityManager.isValidPinFormat(pin)) {
            _aliasSwitchMessage.value = str(R.string.settings_pin_format_error, AppSecurityManager.MIN_PIN_LENGTH, AppSecurityManager.MAX_PIN_LENGTH)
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
            updateRolePin(PinRole.PANIC, null, verified, str(R.string.settings_msg_panic_off))
        } else {
            updateRolePin(PinRole.PANIC, pin, verified, str(R.string.settings_msg_panic_set))
        }
    }

    fun clearPanicPin(verified: VerifiedPin) = updateRolePin(PinRole.PANIC, null, verified, str(R.string.settings_msg_panic_off))

    /** A blank [pin] disables the decoy PIN. */
    fun updateDecoyPin(pin: String, verified: VerifiedPin) {
        if (pin.isBlank()) {
            updateRolePin(PinRole.DECOY, null, verified, str(R.string.settings_msg_decoy_off))
        } else {
            updateRolePin(PinRole.DECOY, pin, verified, str(R.string.settings_msg_decoy_set))
        }
    }

    fun clearDecoyPin(verified: VerifiedPin) = updateRolePin(PinRole.DECOY, null, verified, str(R.string.settings_msg_decoy_off))

    fun switchLauncherAlias(alias: LauncherAlias) {
        viewModelScope.launch {
            preferencesRepository.setCustomMaskName("")
            preferencesRepository.setCustomIconPath("")
            val result = switchLauncherAliasUseCase(alias)
            if (result.isSuccess) {
                _aliasSwitchMessage.value = str(R.string.settings_msg_alias_switched)
            } else {
                _aliasSwitchMessage.value = str(R.string.settings_msg_alias_failed)
            }
        }
    }

    /** Icon pack matching this device's brand; what "Automatic" uses. */
    val detectedIconPack: com.example.stealth.IconPack
        get() = switchLauncherAliasUseCase.detectedIconPack

    /** Pack the disguise icons use for [settings] (Automatic resolved to [detectedIconPack]). */
    fun effectiveIconPack(settings: UserSettings): com.example.stealth.IconPack =
        com.example.stealth.IconPack.resolve(settings.iconPack, detectedIconPack)

    /** [preference] is [com.example.stealth.IconPack.AUTO_KEY] or a pack name. Re-applies the active disguise in the new style. */
    fun setIconPack(preference: String) {
        viewModelScope.launch {
            val result = switchLauncherAliasUseCase.setIconPack(preference)
            _aliasSwitchMessage.value = if (result.isSuccess) {
                val pack = com.example.stealth.IconPack.resolve(preference, detectedIconPack)
                str(R.string.settings_msg_icon_style_applied, str(pack.labelRes))
            } else {
                str(R.string.settings_msg_icon_style_failed)
            }
        }
    }

    /** Pack of the launcher icon actually enabled for [alias] (null if none / branded profile). Binder calls: call off the main thread. */
    fun appliedIconPack(alias: LauncherAlias): com.example.stealth.IconPack? =
        switchLauncherAliasUseCase.appliedIconPack(alias)

    /** Pins a home-screen shortcut named [name] with [alias]'s icon in the current icon style. */
    fun pinDisguiseShortcut(context: android.content.Context, name: String, alias: LauncherAlias) {
        val pack = effectiveIconPack(userSettings.value)
        val success = com.example.stealth.CustomShortcutManager.pinAliasShortcut(context, name, alias, pack)
        _aliasSwitchMessage.value = if (success) {
            str(R.string.settings_msg_shortcut_pinned, name)
        } else {
            str(R.string.settings_msg_shortcut_unsupported)
        }
    }

    /** Restarts the background trigger service (fix button in Settings → Triggers). Not a settings change. */
    fun restartBackgroundService(context: android.content.Context) {
        HardwareTriggerService.start(context)
        com.example.trigger.ProtectionStatus.refresh(context)
    }

    /** In-app simulator for the trigger sequence. The controller makes binder calls, so stay off the main thread. */
    fun simulateTriggerKey(context: android.content.Context, step: com.example.trigger.HardwareKeyStep) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.Default) {
            HardwareTriggerController.onHardwareKeyPressed(appContext, step)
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
                _aliasSwitchMessage.value = str(R.string.settings_msg_listener_on)
            } else {
                HardwareTriggerService.stop(context)
                _aliasSwitchMessage.value = str(R.string.settings_msg_listener_off)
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
                _aliasSwitchMessage.value = if (enabled) str(R.string.settings_msg_photos_on) else str(R.string.settings_msg_photos_off)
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
                _aliasSwitchMessage.value = if (enabled) str(R.string.settings_msg_audio_on) else str(R.string.settings_msg_audio_off)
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
            _aliasSwitchMessage.value = if (enabled) str(R.string.settings_msg_shake_on) else str(R.string.settings_msg_shake_off)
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
                _aliasSwitchMessage.value = if (enabled) str(R.string.settings_msg_fake_crash_on) else str(R.string.settings_msg_fake_crash_off)
            }
        }
    }

    fun toggleCalculatorDisguise(enabled: Boolean) {
        viewModelScope.launch {
            val hasPin = AppSecurityManager.hasPinConfigured(securityContext())
            if (enabled && !hasPin) {
                _aliasSwitchMessage.value = str(R.string.settings_calculator_need_pin)
                preferencesRepository.setCalculatorDisguiseEnabled(false)
                return@launch
            }
            val ok = preferencesRepository.setCalculatorDisguiseEnabled(enabled)
            if (!ok) {
                reportWrite(false)
            } else {
                _aliasSwitchMessage.value = if (enabled) str(R.string.settings_msg_calc_on) else str(R.string.settings_msg_calc_off)
            }
        }
    }
}
