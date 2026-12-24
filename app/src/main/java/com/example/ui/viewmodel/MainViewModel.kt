package com.example.ui.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.datastore.AppAccentTheme
import com.example.data.datastore.AppThemeMode
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import com.example.domain.usecase.StartRecordingUseCase
import com.example.domain.usecase.StopRecordingUseCase
import com.example.permissions.PermissionManager
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.storage.StorageRepository
import com.example.storage.StorageStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val storageRepository: StorageRepository,
    private val startRecordingUseCase: StartRecordingUseCase,
    private val stopRecordingUseCase: StopRecordingUseCase
) : ViewModel() {

    val recordingState: StateFlow<RecordingState> = RecordingSessionController.recordingState

    /** What is actually armed; drives the protection status surfaces. */
    val protectionState: StateFlow<com.example.trigger.ProtectionState> =
        com.example.trigger.ProtectionStatus.state

    fun refreshProtectionStatus() {
        com.example.trigger.ProtectionStatus.refresh(context)
    }

    // K6: settings are collected eagerly into a MutableStateFlow; [settingsLoaded] flips to true only
    // after the first real emission so the empty default UserSettings() never drives unlocked UI.
    private val _userSettings = MutableStateFlow(UserSettings())
    val userSettings: StateFlow<UserSettings> = _userSettings.asStateFlow()

    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

    val vaultPhotoCount: StateFlow<Int> = storageRepository.vaultPhotoCountFlow

    private val _storageStatus = MutableStateFlow<StorageStatus?>(null)
    val storageStatus: StateFlow<StorageStatus?> = _storageStatus.asStateFlow()

    private val _batteryPercentage = MutableStateFlow(100)
    val batteryPercentage: StateFlow<Int> = _batteryPercentage.asStateFlow()

    private val _currentScreen = MutableStateFlow(com.example.ui.navigation.ScreenDestination.DASHBOARD)
    val currentScreen: StateFlow<com.example.ui.navigation.ScreenDestination> = _currentScreen.asStateFlow()

    /** The slice of settings the activity shell needs, so other changes don't recompose the tree (P9). */
    data class ShellState(
        val loaded: Boolean,
        val themeMode: AppThemeMode,
        val accentTheme: AppAccentTheme,
        val calculatorDisguiseEnabled: Boolean = false,
        val hasPinHash: Boolean = false
    )

    private val uiPrefs = context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)

    // P10: theme is seeded from the last known value so the first frame already has the right colors.
    private val _shellState = MutableStateFlow(
        ShellState(
            loaded = false,
            themeMode = AppThemeMode.entries.firstOrNull { it.name == uiPrefs.getString(KEY_THEME, null) }
                ?: AppThemeMode.SYSTEM,
            accentTheme = AppAccentTheme.entries.firstOrNull { it.name == uiPrefs.getString(KEY_ACCENT, null) }
                ?: AppAccentTheme.CYAN
        )
    )
    val shellState: StateFlow<ShellState> = _shellState.asStateFlow()

    // First-run setup wizard (D7/F19). The step lives here so it survives the lock screen and rotation.
    private val _onboardingDone = MutableStateFlow(uiPrefs.getBoolean(KEY_ONBOARDING_DONE, false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    /** Null while the wizard is closed. */
    private val _onboardingStep = MutableStateFlow(
        if (uiPrefs.getBoolean(KEY_ONBOARDING_DONE, false) || uiPrefs.getBoolean(KEY_ONBOARDING_SEEN, false)) null else 0
    )
    val onboardingStep: StateFlow<Int?> = _onboardingStep.asStateFlow()

    fun showOnboardingStep(step: Int) {
        _onboardingStep.value = step
    }

    /** "Finish later": don't reopen on every launch; the dashboard keeps showing the banner. */
    fun dismissOnboarding() {
        uiPrefs.edit().putBoolean(KEY_ONBOARDING_SEEN, true).apply()
        _onboardingStep.value = null
    }

    fun finishOnboarding() {
        uiPrefs.edit().putBoolean(KEY_ONBOARDING_SEEN, true).putBoolean(KEY_ONBOARDING_DONE, true).apply()
        _onboardingDone.value = true
        _onboardingStep.value = null
    }

    private val announcedResults = mutableSetOf<String>()

    /** True the first time a result is seen, so a snackbar isn't repeated when returning to a screen. */
    fun shouldAnnounce(resultKey: String): Boolean = announcedResults.add(resultKey)

    fun selectScreen(screen: com.example.ui.navigation.ScreenDestination) {
        _currentScreen.value = screen
    }

    // Emergency Audio Pipeline (Sequence C)
    val isAudioRecording: StateFlow<Boolean> = com.example.audio.EmergencyAudioRecordingController.isRecording
    val audioDuration: StateFlow<String> = com.example.audio.EmergencyAudioRecordingController.formattedDuration

    fun toggleAudioRecording() {
        com.example.audio.EmergencyAudioRecordingController.toggleRecording(context)
        refreshStorage()
    }


    init {
        refreshStorage()
        readBatteryLevel()
        viewModelScope.launch {
            preferencesRepository.userSettingsFlow.collect { settings ->
                // Detector config and its fast cache first: observers of the values below rely on it.
                com.example.trigger.HardwareTriggerController.configureDetector(settings, context)
                _userSettings.value = settings
                _settingsLoaded.value = true
                _shellState.value = ShellState(
                    loaded = true,
                    themeMode = settings.themeMode,
                    accentTheme = settings.accentTheme,
                    calculatorDisguiseEnabled = settings.calculatorDisguiseEnabled,
                    hasPinHash = settings.pinCodeHash.isNotBlank()
                )
                uiPrefs.edit()
                    .putString(KEY_THEME, settings.themeMode.name)
                    .putString(KEY_ACCENT, settings.accentTheme.name)
                    .apply()
                com.example.trigger.ProtectionStatus.refresh(context)
            }
        }
    }

    fun refreshStorage() {
        viewModelScope.launch {
            _storageStatus.value = storageRepository.getStorageStatus()
            storageRepository.refreshPhotoCount()
        }
    }

    private fun readBatteryLevel() {
        try {
            val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = context.registerReceiver(null, batteryFilter)
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) {
                _batteryPercentage.value = (level * 100 / scale)
            }
        } catch (_: Exception) {
            _batteryPercentage.value = 100
        }
    }

    fun toggleRecording() {
        viewModelScope.launch {
            when (recordingState.value) {
                is RecordingState.Active -> {
                    stopRecordingUseCase("User pressed stop on Dashboard")
                }
                else -> {
                    val settings = userSettings.value
                    startRecordingUseCase(
                        audioEnabled = settings.recordAudio,
                        facing = settings.preferredLens
                    )
                }
            }
            refreshStorage()
        }
    }

    fun retryRecording() {
        resetRecordingError()
        toggleRecording()
    }

    val audioError: StateFlow<String?> = com.example.audio.EmergencyAudioRecordingController.lastError
    val lastSavedAudio = com.example.audio.EmergencyAudioRecordingController.lastSavedFile

    fun stopRecording(reason: String = "User requested") {
        stopRecordingUseCase(reason)
        refreshStorage()
    }



    fun resetRecordingError() {
        com.example.recording.RecordingSessionController.resetToIdle()
    }

    // Emergency Photo Capture (Sequence B)
    val photoCaptureState = com.example.camera.EmergencyPhotoCaptureController.photoCaptureState
    val isPhotoServiceRunning = com.example.camera.EmergencyPhotoCaptureController.isServiceRunning
    val sequenceResultB = com.example.trigger.HardwareTriggerController.lastResultB

    fun captureSinglePhoto() {
        com.example.camera.EmergencyPhotoCaptureController.captureSinglePhoto(context, "Main Screen Single-Shot Button")
    }

    private companion object {
        const val UI_PREFS = "ui_prefs"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_ONBOARDING_SEEN = "onboarding_seen"
        const val KEY_THEME = "theme_mode"
        const val KEY_ACCENT = "accent_theme"
    }
}
