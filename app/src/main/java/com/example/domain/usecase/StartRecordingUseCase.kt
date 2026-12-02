package com.example.domain.usecase

import android.content.Context
import com.example.permissions.PermissionManager
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.storage.StorageRepository

class StartRecordingUseCase(
    private val context: Context,
    private val storageRepository: StorageRepository
) {
    suspend operator fun invoke(audioEnabled: Boolean, facing: String = "BACK"): Result<Unit> {
        // 1. Validate camera permission
        if (!PermissionManager.hasCameraPermission(context)) {
            val error = RecordingState.Error(
                RecordingErrorType.PERMISSION_DENIED,
                "Camera permission is required to start recording."
            )
            RecordingSessionController.updateState(error)
            return Result.failure(SecurityException("Camera permission denied"))
        }

        // 2. Validate microphone permission if audio requested; gracefully record video-only if mic not granted
        val effectiveAudioEnabled = audioEnabled && PermissionManager.hasAudioPermission(context)

        // 3. Validate storage
        if (!storageRepository.hasStorageForRecording()) {
            val error = RecordingState.Error(
                RecordingErrorType.STORAGE_FULL,
                "Insufficient storage to begin recording. Free up space or adjust quota."
            )
            RecordingSessionController.updateState(error)
            return Result.failure(IllegalStateException("Insufficient storage"))
        }

        // 4. Dispatch start to Foreground Service
        RecordingSessionController.updateState(RecordingState.Starting)
        RecordingSessionController.startRecording(context, effectiveAudioEnabled, facing)
        return Result.success(Unit)
    }
}
