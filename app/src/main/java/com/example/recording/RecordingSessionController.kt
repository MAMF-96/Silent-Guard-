package com.example.recording

import android.content.Context
import android.content.Intent
import com.example.camera.CameraFacing
import com.example.permissions.PermissionManager
import com.example.service.RecordingService
import com.example.storage.WipeGuard
import com.example.trigger.CaptureAlerts
import com.example.trigger.TriggerServiceStarter
import com.example.trigger.TriggerTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object RecordingSessionController {

    private val _recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    val isRecording: Boolean
        get() = _recordingState.value is RecordingState.Active || _isServiceRunning.value

    /** An error is never replaced by a later [RecordingState.Completed]. */
    fun updateState(state: RecordingState) {
        _recordingState.update { current ->
            if (current is RecordingState.Error && state is RecordingState.Completed) current else state
        }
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
        if (WipeGuard.isWiping(context)) {
            resetToIdle()
            return
        }
        // Without microphone access the video is still recorded, just muted.
        val withAudio = audioEnabled && PermissionManager.hasAudioPermission(context)
        if (!TriggerServiceStarter.hasRequiredPermissions(context, TriggerTarget.VIDEO, withAudio)) {
            fail(context, RecordingErrorType.PERMISSION_DENIED, "Camera permission is required to record.")
            return
        }

        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_START_RECORDING
            putExtra(RecordingService.EXTRA_AUDIO_ENABLED, withAudio)
            putExtra(RecordingService.EXTRA_FACING, CameraFacing.fromPreference(facing).name)
        }
        try {
            context.startForegroundService(intent)
        } catch (e: Exception) {
            fail(
                context,
                RecordingErrorType.SERVICE_RESTRICTED,
                "Failed to start safety foreground service: ${e.localizedMessage ?: "Restricted"}"
            )
        }
    }

    private fun fail(context: Context, type: RecordingErrorType, message: String) {
        updateState(RecordingState.Error(type, message))
        CaptureAlerts.notifyCaptureFailed(context, TriggerTarget.VIDEO, message)
    }

    fun stopRecording(context: Context, reason: String = "User initiated") {
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_STOP_RECORDING
            putExtra(RecordingService.EXTRA_REASON, reason)
        }
        try {
            context.startService(intent)
        } catch (e: Exception) {
            // Direct state fallback if service died; keep a reported error visible.
            if (_recordingState.value !is RecordingState.Error) resetToIdle()
        }
    }
}
