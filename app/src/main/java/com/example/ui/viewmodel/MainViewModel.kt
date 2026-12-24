package com.example.ui.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
}
