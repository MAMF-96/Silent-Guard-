package com.example.camera

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.service.EmergencyPhotoService
import com.example.service.RecordingService
import com.example.storage.WipeGuard
import com.example.trigger.CaptureAlerts
import com.example.trigger.TriggerServiceStarter
import com.example.trigger.TriggerStartOutcome
import com.example.trigger.TriggerStartRequest
import com.example.trigger.TriggerTarget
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

        if (WipeGuard.isWiping(context)) return

        // While video is recording, the still must come from the recording's own camera session:
        // a second session would interrupt the video.
        if (RecordingService.isCapturing) {
            _photoCaptureState.value = PhotoCaptureState.Capturing(_photoCount.value, null)
            if (!RecordingService.snapPhotoDuringRecording(context)) {
                reportFailure(context, "A photo cannot be taken during this recording.")
            }
            return
        }

        if (!TriggerServiceStarter.hasRequiredPermissions(context, TriggerTarget.PHOTO)) {
            reportFailure(context, "Camera permission is required to take a photo.")
            return
        }

        _photoCaptureState.value = PhotoCaptureState.Capturing(_photoCount.value, null)
        // Crash-safe: direct start when visible, otherwise visible-activity hand-off /
        // tap-to-start notification (background FGS starts are blocked on Android 12+).
        val outcome = TriggerServiceStarter.start(
            context,
            TriggerStartRequest(target = TriggerTarget.PHOTO, reason = reason)
        )
        if (outcome == TriggerStartOutcome.DEFERRED &&
            _photoCaptureState.value is PhotoCaptureState.Capturing
        ) {
            // The capture will start once the hand-off activity / notification runs it.
            _photoCaptureState.value = PhotoCaptureState.Idle
        }
    }

    /** Publishes a failed photo capture; the error state clears itself. */
    fun onStartFailed(message: String) {
        Log.e(TAG, "Emergency photo failed: $message")
        val error = PhotoCaptureState.Error(message)
        _photoCaptureState.value = error
        controllerScope.launch {
            delay(4000L)
            if (_photoCaptureState.value === error) {
                _photoCaptureState.value = PhotoCaptureState.Idle
            }
        }
    }

    /** [onStartFailed] plus a user-visible failure notification. */
    fun reportFailure(context: Context, message: String) {
        onStartFailed(message)
        CaptureAlerts.notifyCaptureFailed(context, TriggerTarget.PHOTO, message)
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
