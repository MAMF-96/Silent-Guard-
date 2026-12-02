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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val storageRepository: StorageRepository,
    private val startRecordingUseCase: StartRecordingUseCase,
    private val stopRecordingUseCase: StopRecordingUseCase
) : ViewModel() {

    val recordingState: StateFlow<RecordingState> = RecordingSessionController.recordingState

    val emergencyAlertState: StateFlow<com.example.emergency.EmergencyAlertState> =
        com.example.emergency.EmergencyAlertManager.alertState

    val isHardwareTriggerServiceRunning: StateFlow<Boolean> =
        com.example.trigger.HardwareTriggerController.isServiceRunning

    val hardwareSequenceResult: StateFlow<com.example.trigger.SequenceResult> =
        com.example.trigger.HardwareTriggerController.lastResult

    val hardwareTriggerCount: StateFlow<Int> =
        com.example.trigger.HardwareTriggerController.triggerCount

    val userSettings: StateFlow<UserSettings> = preferencesRepository.userSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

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
    val audioTriggerCount: StateFlow<Int> = com.example.trigger.HardwareTriggerController.audioTriggerCount
    val sequenceResultC: StateFlow<com.example.trigger.SequenceResult> = com.example.trigger.HardwareTriggerController.lastResultC

    fun toggleAudioRecording() {
        com.example.audio.EmergencyAudioRecordingController.toggleRecording(context)
        refreshStorage()
    }


    init {
        refreshStorage()
        readBatteryLevel()
        viewModelScope.launch {
            preferencesRepository.userSettingsFlow.collect { settings ->
                com.example.trigger.HardwareTriggerController.configureDetector(settings)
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



    fun triggerEmergencySOS() {
        toggleRecording()
    }

    fun dismissEmergencyAlert() {
        com.example.emergency.EmergencyAlertManager.dismissAlert(context)
    }

    fun resetRecordingError() {
        com.example.recording.RecordingSessionController.resetToIdle()
    }

    fun simulateHardwareTestClick(direction: com.example.trigger.VolumeKeyDirection, triggerRealAction: Boolean = false) {
        val step = if (direction == com.example.trigger.VolumeKeyDirection.UP) com.example.trigger.HardwareKeyStep.UP else com.example.trigger.HardwareKeyStep.DOWN
        com.example.trigger.HardwareTriggerController.onHardwareKeyPressed(
            context = context,
            step = step,
            preferencesRepository = preferencesRepository
        )
    }

    // Emergency Photo Capture (Sequence B)
    val photoCaptureState = com.example.camera.EmergencyPhotoCaptureController.photoCaptureState
    val isPhotoServiceRunning = com.example.camera.EmergencyPhotoCaptureController.isServiceRunning
    val photoTriggerCount = com.example.trigger.HardwareTriggerController.photoTriggerCount
    val sequenceResultB = com.example.trigger.HardwareTriggerController.lastResultB

    fun captureSinglePhoto() {
        com.example.camera.EmergencyPhotoCaptureController.captureSinglePhoto(context, "Main Screen Single-Shot Button")
    }

    fun toggleEmergencyPhotos() {
        captureSinglePhoto()
    }

    fun startEmergencyPhotos() {
        captureSinglePhoto()
    }

    fun stopEmergencyPhotos() {
        com.example.camera.EmergencyPhotoCaptureController.stopPhotoCapture(context, "Main Screen Stop")
    }

    fun simulateHardwareTestPhotoClick(direction: com.example.trigger.VolumeKeyDirection, triggerRealAction: Boolean = false) {
        val step = if (direction == com.example.trigger.VolumeKeyDirection.UP) com.example.trigger.HardwareKeyStep.UP else com.example.trigger.HardwareKeyStep.DOWN
        com.example.trigger.HardwareTriggerController.onHardwareKeyPressed(
            context = context,
            step = step,
            preferencesRepository = preferencesRepository
        )
    }

    fun resetSequenceTest() {
        com.example.trigger.HardwareTriggerController.resetProgress()
    }
}
