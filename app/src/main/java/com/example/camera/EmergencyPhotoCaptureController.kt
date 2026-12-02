package com.example.camera

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.service.EmergencyPhotoService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface PhotoCaptureState {
    data object Idle : PhotoCaptureState
    data class Capturing(val count: Int, val lastPhotoPath: String? = null, val timestamp: Long = System.currentTimeMillis()) : PhotoCaptureState
    data class SingleShotSaved(val count: Int, val lastPhotoPath: String, val timestamp: Long = System.currentTimeMillis()) : PhotoCaptureState
    data class Error(val message: String) : PhotoCaptureState
}

object EmergencyPhotoCaptureController {
    private const val TAG = "PhotoCaptureController"
    private val controllerScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val _photoCaptureState = MutableStateFlow<PhotoCaptureState>(PhotoCaptureState.Idle)
    val photoCaptureState: StateFlow<PhotoCaptureState> = _photoCaptureState.asStateFlow()

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _photoCount = MutableStateFlow(0)
    val photoCount: StateFlow<Int> = _photoCount.asStateFlow()

    private val _lastCapturedPhoto = MutableStateFlow<File?>(null)
    val lastCapturedPhoto: StateFlow<File?> = _lastCapturedPhoto.asStateFlow()

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
        if (!running && _photoCaptureState.value is PhotoCaptureState.Capturing) {
            _photoCaptureState.value = PhotoCaptureState.Idle
        }
    }

    fun syncPhotoCount(count: Int) {
        _photoCount.value = count
    }

    fun onPhotoSaved(file: File) {
        _lastCapturedPhoto.value = file
        _photoCaptureState.value = PhotoCaptureState.SingleShotSaved(
            count = _photoCount.value,
            lastPhotoPath = file.absolutePath
        )

        // Automatically return to idle after 2.5s display window
        controllerScope.launch {
            delay(2500L)
            if (_photoCaptureState.value is PhotoCaptureState.SingleShotSaved) {
                _photoCaptureState.value = PhotoCaptureState.Idle
            }
        }
    }

    fun onPhotoCaptureStopped() {
        _isServiceRunning.value = false
        if (_photoCaptureState.value is PhotoCaptureState.Capturing) {
            _photoCaptureState.value = PhotoCaptureState.Idle
        }
    }

    fun captureSinglePhoto(context: Context, reason: String = "Single-shot trigger") {
        Log.i(TAG, "Triggering Emergency Single-Shot Photo: $reason")

        // Concurrent capture pipeline: If video recording is active, snap photo directly
        // via the already bound ImageCapture without halting or interrupting the video stream.
        if (com.example.recording.RecordingSessionController.isRecording || com.example.service.RecordingService.activeInstance != null) {
            Log.i(TAG, "Active video recording session in progress. Snapping concurrent photo without interrupting video stream.")
            _photoCaptureState.value = PhotoCaptureState.Capturing(_photoCount.value, null)
            val handled = com.example.service.RecordingService.snapPhotoDuringRecording(context)
            if (handled) return
        }

        _photoCaptureState.value = PhotoCaptureState.Capturing(_photoCount.value, null)
        val intent = Intent(context, EmergencyPhotoService::class.java).apply {
            action = EmergencyPhotoService.ACTION_START_PHOTO_CAPTURE
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed starting EmergencyPhotoService for single shot", e)
            _photoCaptureState.value = PhotoCaptureState.Error(e.localizedMessage ?: "Could not start photo capture")
        }
    }

    fun startPhotoCapture(context: Context, reason: String = "User requested") {
        captureSinglePhoto(context, reason)
    }

    fun stopPhotoCapture(context: Context, reason: String = "User requested") {
        Log.i(TAG, "Stopping Emergency Photo Capture: $reason")
        val intent = Intent(context, EmergencyPhotoService::class.java).apply {
            action = EmergencyPhotoService.ACTION_STOP_PHOTO_CAPTURE
        }
        try {
            context.startService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed stopping EmergencyPhotoService", e)
        }
    }

    fun togglePhotoCapture(context: Context, reason: String = "Trigger") {
        captureSinglePhoto(context, reason)
    }

    fun resetSession() {
        _photoCount.value = 0
        _lastCapturedPhoto.value = null
        _photoCaptureState.value = PhotoCaptureState.Idle
    }
}
