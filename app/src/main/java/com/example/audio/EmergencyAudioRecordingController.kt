package com.example.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.service.EmergencyAudioService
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

    fun updateRecordingState(recording: Boolean) {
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
        if (_isRecording.value) return
        val intent = Intent(context, EmergencyAudioService::class.java).apply {
            action = EmergencyAudioService.ACTION_START_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopRecording(context: Context) {
        if (!_isRecording.value) return
        val intent = Intent(context, EmergencyAudioService::class.java).apply {
            action = EmergencyAudioService.ACTION_STOP_AUDIO
        }
        context.startService(intent)
    }

    fun toggleRecording(context: Context) {
        if (_isRecording.value) {
            stopRecording(context)
        } else {
            startRecording(context)
        }
    }
}
