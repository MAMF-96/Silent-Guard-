package com.example.recording

import java.util.Locale

enum class RecordingErrorType {
    PERMISSION_DENIED,
    CAMERA_UNAVAILABLE,
    STORAGE_FULL,
    SERVICE_RESTRICTED,
    INITIALIZATION_FAILED,
    UNKNOWN
}

sealed interface RecordingState {
    data object Idle : RecordingState
    data object Preparing : RecordingState
    data object Starting : RecordingState

    data class Active(
        val sessionId: String,
        val segmentIndex: Int,
        val totalDurationMs: Long,
        val segmentDurationMs: Long,
        val storageUsedMb: Double,
        val audioEnabled: Boolean
    ) : RecordingState {
        val formattedDuration: String
            get() {
                val totalSeconds = totalDurationMs / 1000
                val minutes = totalSeconds / 60
                val seconds = totalSeconds % 60
                val hours = minutes / 60
                return if (hours > 0) {
                    String.format(Locale.US, "%02d:%02d:%02d", hours, minutes % 60, seconds)
                } else {
                    String.format(Locale.US, "%02d:%02d", minutes, seconds)
                }
            }
    }

    data class Stopping(val reason: String = "User requested") : RecordingState
    data object Saving : RecordingState

    data class Completed(
        val sessionId: String,
        val segmentsCount: Int,
        val totalDurationMs: Long
    ) : RecordingState

    data class Error(
        val errorType: RecordingErrorType,
        val message: String
    ) : RecordingState
}

sealed interface RecordingEvent {
    data class Start(val audioEnabled: Boolean, val facing: String) : RecordingEvent
    data class Stop(val reason: String = "User initiated") : RecordingEvent
    data class ErrorOccurred(val error: RecordingErrorType, val message: String) : RecordingEvent
}
