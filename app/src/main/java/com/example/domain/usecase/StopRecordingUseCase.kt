package com.example.domain.usecase

import android.content.Context
import com.example.recording.RecordingSessionController

class StopRecordingUseCase(private val context: Context) {
    operator fun invoke(reason: String = "User requested") {
        RecordingSessionController.stopRecording(context, reason)
    }
}
