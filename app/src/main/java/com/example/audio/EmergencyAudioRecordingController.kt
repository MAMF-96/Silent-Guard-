package com.example.audio

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.service.EmergencyAudioService
import com.example.storage.WipeGuard
import com.example.trigger.CaptureAlerts
import com.example.trigger.TriggerServiceStarter
import com.example.trigger.TriggerStartRequest
import com.example.trigger.TriggerTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * Singleton Controller for Emergency Audio Recording pipeline.
 * Coordinates UI, Hardware triggers, and background EmergencyAudioService.
 */
object EmergencyAudioRecordingController {

    private const val TAG = "EmergencyAudioController"

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _durationSeconds = MutableStateFlow(0L)
    val durationSeconds: StateFlow<Long> = _durationSeconds.asStateFlow()

    private val _formattedDuration = MutableStateFlow("00:00")
    val formattedDuration: StateFlow<String> = _formattedDuration.asStateFlow()

    private val _lastSavedFile = MutableStateFlow<File?>(null)
    val lastSavedFile: StateFlow<File?> = _lastSavedFile.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    /** Why the last audio capture failed; cleared when a new one starts. */
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun onStartFailed(message: String) {
        Log.e(TAG, "Emergency audio failed: $message")
        _lastError.value = message
    }

    fun updateRecordingState(recording: Boolean) {
        if (recording) _lastError.value = null
        _isRecording.value = recording
        if (!recording) {
            _durationSeconds.value = 0L
            _formattedDuration.value = "00:00"
        }
    }

    fun updateDuration(seconds: Long) {
        _durationSeconds.value = seconds
        val mins = seconds / 60
        val secs = seconds % 60
        _formattedDuration.value = String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun onAudioSaved(file: File) {
        _lastSavedFile.value = file
        Log.i(TAG, "Emergency audio recording saved to Vault: ${file.name}")
    }

    fun startRecording(context: Context) {
        if (_isRecording.value || WipeGuard.isWiping(context)) return
        if (!TriggerServiceStarter.hasRequiredPermissions(context, TriggerTarget.AUDIO)) {
            val message = "Microphone permission is required to record audio."
            onStartFailed(message)
            CaptureAlerts.notifyCaptureFailed(context, TriggerTarget.AUDIO, message)
            return
        }
        // Crash-safe: direct start when visible, otherwise visible-activity hand-off /
        // tap-to-start notification (background FGS starts are blocked on Android 12+).
        val outcome = TriggerServiceStarter.start(
            context,
            TriggerStartRequest(target = TriggerTarget.AUDIO, reason = "Emergency audio")
        )
        Log.i(TAG, "Emergency audio start outcome: $outcome")
    }

    fun stopRecording(context: Context) {
        if (!_isRecording.value) return
        val intent = Intent(context, EmergencyAudioService::class.java).apply {
            action = EmergencyAudioService.ACTION_STOP_AUDIO
        }
        try {
            context.startService(intent)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Could not deliver stop to EmergencyAudioService", e)
        } catch (e: SecurityException) {
            Log.e(TAG, "Could not deliver stop to EmergencyAudioService", e)
        }
    }

    fun toggleRecording(context: Context) {
        if (_isRecording.value) {
            stopRecording(context)
        } else {
            startRecording(context)
        }
    }
}
