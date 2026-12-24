package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera.CameraCapabilities
import com.example.camera.CameraFacing
import com.example.camera.LensInfo
import com.example.data.datastore.PreferencesRepository
import com.example.domain.usecase.StartRecordingUseCase
import com.example.domain.usecase.StopRecordingUseCase
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CameraViewModel(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val startRecordingUseCase: StartRecordingUseCase,
    private val stopRecordingUseCase: StopRecordingUseCase
) : ViewModel() {

    private val cameraCapabilities = CameraCapabilities(context)
    private val fallbackLenses = cameraCapabilities.getDefaultFallbackLenses()

    private val _availableLenses = MutableStateFlow<List<LensInfo>>(fallbackLenses)
    val availableLenses: StateFlow<List<LensInfo>> = _availableLenses.asStateFlow()

    private val _selectedLens = MutableStateFlow<LensInfo?>(fallbackLenses.first())
    val selectedLens: StateFlow<LensInfo?> = _selectedLens.asStateFlow()

    private val _zoomRatio = MutableStateFlow(1.0f)
    val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    private val _audioEnabled = MutableStateFlow(true)
    val audioEnabled: StateFlow<Boolean> = _audioEnabled.asStateFlow()

    private val _videoQuality = MutableStateFlow(com.example.camera.VideoQualityOption.HD_720P)
    val videoQuality: StateFlow<com.example.camera.VideoQualityOption> = _videoQuality.asStateFlow()

    private val _userSettings = MutableStateFlow(com.example.data.datastore.UserSettings())
    val userSettings: StateFlow<com.example.data.datastore.UserSettings> = _userSettings.asStateFlow()

    val photoCaptureState = com.example.camera.EmergencyPhotoCaptureController.photoCaptureState
    val isPhotoServiceRunning = com.example.camera.EmergencyPhotoCaptureController.isServiceRunning
    val vaultPhotoCount: StateFlow<Int> = com.example.camera.EmergencyPhotoCaptureController.photoCount

    val recordingState: StateFlow<RecordingState> = RecordingSessionController.recordingState
    val isRecordingServiceRunning: StateFlow<Boolean> = RecordingSessionController.isServiceRunning

    init {
        detectHardware()
        viewModelScope.launch {
            preferencesRepository.userSettingsFlow.collect { settings ->
                _userSettings.value = settings
                _videoQuality.value = settings.videoQuality
                _audioEnabled.value = settings.recordAudio
            }
        }
    }

    fun capturePhoto() {
        com.example.camera.EmergencyPhotoCaptureController.captureSinglePhoto(context, "Lens Tab Shutter")
    }

    fun updateVideoQuality(quality: com.example.camera.VideoQualityOption) {
        _videoQuality.value = quality
        viewModelScope.launch {
            preferencesRepository.setVideoQuality(quality)
        }
    }

    fun detectHardware() {
        viewModelScope.launch {
            val detected = cameraCapabilities.detectAvailableLenses()
            val effective = if (detected.isNotEmpty()) detected else fallbackLenses
            _availableLenses.value = effective
            if (_selectedLens.value == null || !effective.any { it.id == _selectedLens.value?.id }) {
                _selectedLens.value = effective.firstOrNull { it.facing == CameraFacing.BACK } ?: effective.first()
            }
        }
    }

    fun selectLens(lens: LensInfo) {
        _selectedLens.value = lens
        _zoomRatio.value = lens.defaultZoom
    }

    fun toggleCameraFacing() {
        val current = _selectedLens.value ?: return
        val targetFacing = if (current.facing == CameraFacing.BACK) CameraFacing.FRONT else CameraFacing.BACK
        val match = _availableLenses.value.firstOrNull { it.facing == targetFacing }
        if (match != null) {
            selectLens(match)
        }
    }

    fun setZoom(zoom: Float) {
        val currentLens = _selectedLens.value ?: return
        _zoomRatio.value = zoom.coerceIn(currentLens.minZoom, currentLens.maxZoom)
    }

    fun toggleAudio() {
        val next = !_audioEnabled.value
        _audioEnabled.value = next
        viewModelScope.launch {
            preferencesRepository.setRecordAudio(next)
        }
    }

    fun startBackgroundRecording() {
        viewModelScope.launch {
            val facing = if (_selectedLens.value?.facing == CameraFacing.FRONT) CameraFacing.FRONT else CameraFacing.BACK
            startRecordingUseCase(
                audioEnabled = _audioEnabled.value,
                facing = facing.name
            )
        }
    }

    fun stopRecording() {
        stopRecordingUseCase("User stopped on Camera Screen")
    }
}
