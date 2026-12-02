package com.example.trigger

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import com.example.audio.EmergencyAudioRecordingController
import com.example.camera.EmergencyPhotoCaptureController
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import com.example.emergency.EmergencyAlertManager
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object HardwareTriggerController {

    private const val TAG = "HardwareTriggerController"

    /**
     * Minimum spacing between two accepted key steps. With a single real KeyEvent source
     * (AccessibilityService in background, Activity.dispatchKeyEvent in foreground) this only
     * guards against accidental double delivery; deliberate taps are always > 100ms apart.
     */
    const val KEY_DEBOUNCE_MS: Long = 100L

    // Sequence A: Emergency Video (Primary)
    val detectorA = HardwareButtonSequenceDetector(sequenceType = HardwareSequenceType.DOWN_UP_DOWN)
    val detector: HardwareButtonSequenceDetector get() = detectorA

    // Sequence B: Emergency Photos
    val detectorB = HardwareButtonSequenceDetector(sequenceType = HardwareSequenceType.UP_DOWN_UP)

    // Sequence C: Emergency Audio
    val detectorC = HardwareButtonSequenceDetector(sequenceType = HardwareSequenceType.UP_UP_DOWN)

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _isAccessibilityActive = MutableStateFlow(false)
    val isAccessibilityActive: StateFlow<Boolean> = _isAccessibilityActive.asStateFlow()

    private val _lastResultA = MutableStateFlow<SequenceResult>(SequenceResult.Progress(0, 3))
    val lastResultA: StateFlow<SequenceResult> = _lastResultA.asStateFlow()

    private val _lastResultB = MutableStateFlow<SequenceResult>(SequenceResult.Progress(0, 3))
    val lastResultB: StateFlow<SequenceResult> = _lastResultB.asStateFlow()

    private val _lastResultC = MutableStateFlow<SequenceResult>(SequenceResult.Progress(0, 3))
    val lastResultC: StateFlow<SequenceResult> = _lastResultC.asStateFlow()

    val lastResult: StateFlow<SequenceResult> get() = _lastResultA

    private val _triggerCount = MutableStateFlow(0)
    val triggerCount: StateFlow<Int> = _triggerCount.asStateFlow()

    private val _photoTriggerCount = MutableStateFlow(0)
    val photoTriggerCount: StateFlow<Int> = _photoTriggerCount.asStateFlow()

    private val _audioTriggerCount = MutableStateFlow(0)
    val audioTriggerCount: StateFlow<Int> = _audioTriggerCount.asStateFlow()

    @Volatile
    var emergencyPhotosEnabled: Boolean = false
        private set

    @Volatile
    var emergencyAudioEnabled: Boolean = true
        private set

    // Telephony call teardown guard timestamp
    @Volatile
    private var callTeardownCooldownUntilMs: Long = 0L

    fun notifyCallTeardown() {
        callTeardownCooldownUntilMs = SystemClock.elapsedRealtime() + 4000L
        resetProgress()
        Log.w(TAG, "Call teardown detected: Arming 4s suppression window to filter synthetic volume/screen events")
    }

    fun isCallTeardownActive(now: Long = SystemClock.elapsedRealtime()): Boolean {
        return now < callTeardownCooldownUntilMs
    }

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun setAccessibilityActive(active: Boolean) {
        _isAccessibilityActive.value = active
    }

    @Volatile
    private var isInitialized = false

    fun ensureConfigured(context: Context, repo: PreferencesRepository? = null) {
        if (!isInitialized) {
            isInitialized = true
            val repository = repo ?: PreferencesRepository(context.applicationContext)
            TriggerServiceStarter.scope.launch {
                repository.userSettingsFlow.collect { settings ->
                    configureDetector(settings)
                }
            }
        }
    }

    fun configureDetector(settings: UserSettings) {
        // Sequence A (Emergency Video)
        detectorA.sequenceType = settings.hardwareSequenceType

        // Sequence B (Emergency Photos)
        emergencyPhotosEnabled = settings.emergencyPhotosEnabled
        detectorB.sequenceType = settings.photoSequenceType

        // Sequence C (Emergency Audio)
        emergencyAudioEnabled = settings.emergencyAudioEnabled
        detectorC.sequenceType = settings.audioSequenceType

        if (_lastResultA.value !is SequenceResult.Triggered) {
            _lastResultA.value = SequenceResult.Progress(0, 3)
        }

        if (_lastResultB.value !is SequenceResult.Triggered) {
            _lastResultB.value = SequenceResult.Progress(0, 3)
        }

        if (_lastResultC.value !is SequenceResult.Triggered) {
            _lastResultC.value = SequenceResult.Progress(0, 3)
        }

        if (!settings.emergencyPhotosEnabled) {
            detectorB.reset()
        }
        if (!settings.emergencyAudioEnabled) {
            detectorC.reset()
        }
    }

    @Volatile
    private var lastKeyStepTimestamp: Long = 0L

    /**
     * Intercepts and processes a hardware key step (UP or DOWN).
     * Dispatches ONLY the single action matching the completed 3-key whitelist sequence.
     */
    fun onHardwareKeyPressed(
        context: Context,
        step: HardwareKeyStep,
        preferencesRepository: PreferencesRepository? = null,
        currentTimeMs: Long = SystemClock.elapsedRealtime()
    ): SequenceResult {
        ensureConfigured(context, preferencesRepository)

        // Drop accidental duplicate delivery of the same press
        if (currentTimeMs - lastKeyStepTimestamp < KEY_DEBOUNCE_MS) {
            return SequenceResult.IgnoredDebounce
        }
        lastKeyStepTimestamp = currentTimeMs

        // Call filter: volume keys during a call/ringing adjust call or ring volume - never a trigger
        if (isTelephonyAudioActive(context)) {
            Log.d(TAG, "Ignored key step $step: call audio mode active")
            notifyCallTeardown()
            return SequenceResult.IgnoredDebounce
        }

        // Telephony Call Hangup Filter: Drop synthetic volume events during call teardown
        if (isCallTeardownActive(currentTimeMs)) {
            Log.d(TAG, "Suppressed key step $step during call teardown cooldown")
            return SequenceResult.IgnoredDebounce
        }

        // 1. Process Sequence A (Emergency Video)
        val resultA = detectorA.onKeyPressed(step, currentTimeMs)
        _lastResultA.value = resultA
        if (resultA is SequenceResult.Triggered) {
            _triggerCount.value += 1
            Log.w(TAG, "SEQUENCE A (VIDEO: ${detectorA.sequenceType.displayName}) TRIGGERED")
            executeVideoTriggerAction(context, preferencesRepository)
            resetProgress()
            return resultA
        }

        // 2. Process Sequence B (Emergency Photos)
        if (emergencyPhotosEnabled) {
            val resultB = detectorB.onKeyPressed(step, currentTimeMs)
            _lastResultB.value = resultB
            if (resultB is SequenceResult.Triggered) {
                _photoTriggerCount.value += 1
                Log.w(TAG, "SEQUENCE B (PHOTOS: ${detectorB.sequenceType.displayName}) TRIGGERED")
                executePhotoTriggerAction(context)
                resetProgress()
                return resultB
            }
        }

        // 3. Process Sequence C (Emergency Audio)
        if (emergencyAudioEnabled) {
            val resultC = detectorC.onKeyPressed(step, currentTimeMs)
            _lastResultC.value = resultC
            if (resultC is SequenceResult.Triggered) {
                _audioTriggerCount.value += 1
                Log.w(TAG, "SEQUENCE C (AUDIO: ${detectorC.sequenceType.displayName}) TRIGGERED")
                executeAudioTriggerAction(context, preferencesRepository)
                resetProgress()
                return resultC
            }
        }

        return resultA
    }

    fun onVolumeKeyPressed(
        context: Context,
        direction: VolumeKeyDirection,
        preferencesRepository: PreferencesRepository? = null,
        currentTimeMs: Long = SystemClock.elapsedRealtime()
    ): SequenceResult {
        val step = if (direction == VolumeKeyDirection.UP) HardwareKeyStep.UP else HardwareKeyStep.DOWN
        return onHardwareKeyPressed(context, step, preferencesRepository, currentTimeMs)
    }

    fun executeVideoTriggerAction(context: Context, preferencesRepository: PreferencesRepository? = null) {
        val appContext = context.applicationContext
        val repo = preferencesRepository ?: PreferencesRepository(appContext)
        TriggerServiceStarter.scope.launch {
            val settings = repo.userSettingsFlow.first()

            val isCurrentlyRecording = RecordingSessionController.recordingState.value is RecordingState.Active ||
                    RecordingSessionController.recordingState.value is RecordingState.Starting ||
                    RecordingSessionController.isServiceRunning.value

            if (isCurrentlyRecording) {
                Log.w(TAG, "HARDWARE TRIGGER: Video recording ACTIVE -> Switching OFF")
                RecordingSessionController.stopRecording(appContext, "Hardware Key Trigger (Toggle Off)")
                if (settings.discreetVibrationEnabled) {
                    EmergencyAlertManager.triggerDiscreetStopHaptic(appContext)
                }
                return@launch
            }

            if (settings.discreetVibrationEnabled) {
                EmergencyAlertManager.triggerDiscreetStartHaptic(appContext)
            }

            Log.w(TAG, "HARDWARE TRIGGER: Video recording OFF -> Starting Recording")
            val outcome = TriggerServiceStarter.start(
                appContext,
                TriggerStartRequest(
                    target = TriggerTarget.VIDEO,
                    audioEnabled = settings.recordAudio,
                    facing = settings.preferredLens,
                    reason = "Hardware Key Trigger"
                )
            )
            Log.i(TAG, "Video trigger start outcome: $outcome")
        }
    }

    private fun executePhotoTriggerAction(context: Context) {
        Log.w(TAG, "HARDWARE TRIGGER: Snapping emergency photo")
        try {
            EmergencyPhotoCaptureController.captureSinglePhoto(context.applicationContext, "Hardware Key Trigger Sequence B")
        } catch (e: RuntimeException) {
            Log.e(TAG, "Emergency photo trigger failed", e)
        }
    }

    private fun executeAudioTriggerAction(context: Context, preferencesRepository: PreferencesRepository?) {
        val appContext = context.applicationContext
        val repo = preferencesRepository ?: PreferencesRepository(appContext)
        TriggerServiceStarter.scope.launch {
            val settings = repo.userSettingsFlow.first()
            val isAudioActive = EmergencyAudioRecordingController.isRecording.value

            if (settings.discreetVibrationEnabled) {
                if (isAudioActive) {
                    EmergencyAlertManager.triggerDiscreetStopHaptic(appContext)
                } else {
                    EmergencyAlertManager.triggerDiscreetStartHaptic(appContext)
                }
            }

            Log.w(TAG, "HARDWARE TRIGGER: Toggling emergency audio recording (currently active=$isAudioActive)")
            EmergencyAudioRecordingController.toggleRecording(appContext)
        }
    }

    /**
     * True while the phone is ringing or in a call (or VoIP call). Volume keys then control
     * call/ring volume and must never count toward a trigger. Needs no permission.
     */
    private fun isTelephonyAudioActive(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return when (audioManager.mode) {
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION,
            AudioManager.MODE_RINGTONE,
            AudioManager.MODE_CALL_SCREENING -> true
            else -> false
        }
    }

    fun resetProgress() {
        detectorA.reset()
        _lastResultA.value = SequenceResult.Progress(0, 3)
        detectorB.reset()
        _lastResultB.value = SequenceResult.Progress(0, 3)
        detectorC.reset()
        _lastResultC.value = SequenceResult.Progress(0, 3)
    }
}
