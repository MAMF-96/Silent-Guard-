package com.example.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingStateTest {

    @Test
    fun `active recording formats duration properly`() {
        val activeStateShort = RecordingState.Active(
            sessionId = "20261008_120000",
            segmentIndex = 1,
            totalDurationMs = 75000L, // 1 min 15 sec
            segmentDurationMs = 15000L,
            storageUsedMb = 12.5,
            audioEnabled = true
        )
        assertEquals("01:15", activeStateShort.formattedDuration)

        val activeStateLong = RecordingState.Active(
            sessionId = "20261008_120000",
            segmentIndex = 3,
            totalDurationMs = 3665000L, // 1 hour 1 min 5 sec
            segmentDurationMs = 5000L,
            storageUsedMb = 150.0,
            audioEnabled = false
        )
        assertEquals("01:01:05", activeStateLong.formattedDuration)
    }

    @Test
    fun `error state retains error type and descriptive message`() {
        val error = RecordingState.Error(
            errorType = RecordingErrorType.STORAGE_FULL,
            message = "Quota exceeded"
        )
        assertEquals(RecordingErrorType.STORAGE_FULL, error.errorType)
        assertEquals("Quota exceeded", error.message)
    }

    @Test
    fun `controller updates state correctly`() {
        RecordingSessionController.updateState(RecordingState.Idle)
        assertEquals(RecordingState.Idle, RecordingSessionController.recordingState.value)

        RecordingSessionController.updateState(RecordingState.Preparing)
        assertEquals(RecordingState.Preparing, RecordingSessionController.recordingState.value)

        RecordingSessionController.updateState(RecordingState.Starting)
        assertEquals(RecordingState.Starting, RecordingSessionController.recordingState.value)
    }
}
