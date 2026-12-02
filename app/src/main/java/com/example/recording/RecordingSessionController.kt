package com.example.recording

import android.content.Context
import android.content.Intent
import com.example.service.RecordingService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object RecordingSessionController {

    private val _recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    val isRecording: Boolean
        get() = _recordingState.value is RecordingState.Active || _isServiceRunning.value

    fun updateState(state: RecordingState) {
        _recordingState.value = state
    }

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
        if (!running) {
            if (_recordingState.value is RecordingState.Active || _recordingState.value is RecordingState.Stopping) {
                _recordingState.value = RecordingState.Idle
            }
        }
    }

    fun resetToIdle() {
        _recordingState.value = RecordingState.Idle
    }

    fun startRecording(context: Context, audioEnabled: Boolean, facing: String = "BACK") {
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_START_RECORDING
            putExtra(RecordingService.EXTRA_AUDIO_ENABLED, audioEnabled)
            putExtra(RecordingService.EXTRA_FACING, facing)
        }
        try {
            context.startForegroundService(intent)
        } catch (e: Exception) {
            _recordingState.value = RecordingState.Error(
                RecordingErrorType.SERVICE_RESTRICTED,
                "Failed to start safety foreground service: ${e.localizedMessage ?: "Restricted"}"
            )
        }
    }

    fun stopRecording(context: Context, reason: String = "User initiated") {
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_STOP_RECORDING
            putExtra(RecordingService.EXTRA_REASON, reason)
        }
        try {
            context.startService(intent)
        } catch (e: Exception) {
            // Direct state fallback if service died
            _recordingState.value = RecordingState.Idle
        }
    }
}
