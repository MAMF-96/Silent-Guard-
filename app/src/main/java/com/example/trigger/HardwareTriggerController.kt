package com.example.trigger

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import com.example.audio.EmergencyAudioRecordingController
import com.example.camera.EmergencyPhotoCaptureController
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import com.example.feedback.HapticFeedback
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** What a video trigger should do given the current recording state. The trigger toggles. */
enum class VideoTriggerDecision {
    /** Recording: the same trigger stops it. */
    STOP,

    /** A start is in progress: ignore, so a quick repeat can't stop it before it begins. */
    ALREADY_STARTING,

    /** A previous session is still being sealed: send START now (the service queues it). */
    START_QUEUED,

    /** Nothing running: start now. */
    START
}

fun decideVideoTrigger(state: RecordingState): VideoTriggerDecision = when (state) {
    is RecordingState.Active -> VideoTriggerDecision.STOP
    is RecordingState.Starting -> VideoTriggerDecision.ALREADY_STARTING
    is RecordingState.Stopping,
    is RecordingState.Saving -> VideoTriggerDecision.START_QUEUED
    else -> VideoTriggerDecision.START
}

object HardwareTriggerController {

    private const val TAG = "HardwareTriggerController"

    /**
     * Minimum spacing between two accepted key steps. With a single real KeyEvent source
     * (AccessibilityService in background, Activity key callbacks in foreground) this only
     * guards against accidental double delivery; deliberate taps are always > 100ms apart.
     */
    const val KEY_DEBOUNCE_MS: Long = 100L

    /** Confirmation window when the start waits for the previous session to be sealed. */
    private const val QUEUED_CONFIRM_TIMEOUT_MS = 20_000L

    // Sequence A: Emergency Video (Primary)
    val detectorA = HardwareButtonSequenceDetector(sequenceType = HardwareSequenceType.DOWN_UP_DOWN)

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

    private val isInitialized = AtomicBoolean(false)
    private val videoStartInFlight = AtomicBoolean(false)
    private val audioStartInFlight = AtomicBoolean(false)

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
        ProtectionStatus.setShakeServiceRunning(running)
    }

    fun setAccessibilityActive(active: Boolean) {
        _isAccessibilityActive.value = active
        ProtectionStatus.setAccessibilityBound(active)
    }

    /**
     * Applies the cached configuration synchronously (so the very first key press already uses
     * the user's sequences), then keeps the detectors in sync with DataStore. Runs once.
     */
    fun ensureConfigured(context: Context, repo: PreferencesRepository? = null) {
        if (!isInitialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        TriggerConfigCache.read(appContext)?.let { applySnapshot(it) }
        val repository = repo ?: PreferencesRepository(appContext)
        TriggerServiceStarter.scope.launch {
            repository.userSettingsFlow.collect { settings ->
                configureDetector(settings, appContext)
            }
        }
    }

    /** Applies settings to the detectors; with a [context] the fast cache is refreshed too. */
    fun configureDetector(settings: UserSettings, context: Context? = null) {
        applySnapshot(
            TriggerConfigCache.Snapshot(
                videoSequence = settings.hardwareSequenceType,
                photoSequence = settings.photoSequenceType,
                audioSequence = settings.audioSequenceType,
                photosEnabled = settings.emergencyPhotosEnabled,
                audioEnabled = settings.emergencyAudioEnabled,
                videoTimeoutMs = settings.hardwareSequenceTimeoutMs,
                photoTimeoutMs = settings.photoSequenceTimeoutMs,
                shakeEnabled = settings.shakeTriggerEnabled,
                shakeGForce = settings.shakeSensitivityGForce
            )
        )
        // Each sequence type has a fixed tap count; a stored click count that disagrees is stale.
        if (settings.hardwareSequenceClicks != settings.hardwareSequenceType.steps.size ||
            settings.photoSequenceClicks != settings.photoSequenceType.steps.size
        ) {
            Log.d(TAG, "Stored sequence click counts differ from the sequence length; using the sequence length")
        }
        if (context != null) {
            try {
                // The accessibility service gates on this fast flag; keep it equal to DataStore
                // so a flag missing from the cache can never silently disable the trigger.
                context.applicationContext
                    .getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("hardware_trigger_enabled", settings.hardwareTriggerServiceEnabled)
                    .apply()
                TriggerConfigCache.write(context, settings)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not update trigger config cache", e)
            }
        }
    }

    private fun applySnapshot(config: TriggerConfigCache.Snapshot) {
        applyTiming(detectorA, config.videoSequence, config.videoTimeoutMs)
        emergencyPhotosEnabled = config.photosEnabled
        applyTiming(detectorB, config.photoSequence, config.photoTimeoutMs)
        emergencyAudioEnabled = config.audioEnabled
        applyTiming(detectorC, config.audioSequence, config.videoTimeoutMs)

        if (_lastResultA.value !is SequenceResult.Triggered) {
            _lastResultA.value = SequenceResult.Progress(0, detectorA.requiredClicks)
        }
        if (_lastResultB.value !is SequenceResult.Triggered) {
            _lastResultB.value = SequenceResult.Progress(0, detectorB.requiredClicks)
        }
        if (_lastResultC.value !is SequenceResult.Triggered) {
            _lastResultC.value = SequenceResult.Progress(0, detectorC.requiredClicks)
        }
        if (!config.photosEnabled) detectorB.reset()
        if (!config.audioEnabled) detectorC.reset()
    }

    private fun applyTiming(detector: HardwareButtonSequenceDetector, type: HardwareSequenceType, timeoutMs: Long) {
        detector.sequenceType = type
        detector.interTapTimeoutMs = TriggerTiming.interTapTimeoutMs(timeoutMs)
        detector.sequenceWindowTimeoutMs = TriggerTiming.sequenceWindowMs(timeoutMs, type.steps.size)
    }

    @Volatile
    private var lastKeyStepTimestamp: Long = 0L

    /**
     * Processes a hardware key step (UP or DOWN) and dispatches only the action whose
     * whitelisted sequence completed. Makes a binder call; avoid the main thread.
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
                executePhotoTriggerAction(context, preferencesRepository)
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

    /**
     * Toggles emergency video: starts it, or stops it if it is already recording.
     * During sealing START is sent and the service queues it.
     */
    fun executeVideoTriggerAction(context: Context, preferencesRepository: PreferencesRepository? = null) {
        val appContext = context.applicationContext
        val repo = preferencesRepository ?: PreferencesRepository(appContext)
        if (!videoStartInFlight.compareAndSet(false, true)) {
            Log.d(TAG, "Video trigger ignored: a start is already in progress")
            return
        }
        TriggerServiceStarter.scope.launch {
            try {
                val settings = repo.userSettingsFlow.first()
                val vibrate = settings.discreetVibrationEnabled
                val state = RecordingSessionController.recordingState.value
                val decision = decideVideoTrigger(state)

                if (decision == VideoTriggerDecision.ALREADY_STARTING) {
                    Log.i(TAG, "HARDWARE TRIGGER: video start already in progress; ignored")
                    return@launch
                }
                if (decision == VideoTriggerDecision.STOP) {
                    Log.w(TAG, "HARDWARE TRIGGER: stopping video recording")
                    RecordingSessionController.stopRecording(appContext, "Hardware Key Trigger")
                    if (vibrate) HapticFeedback.vibrate(appContext, HapticFeedback.Pattern.STOPPED)
                    return@launch
                }

                // A stale error from an earlier attempt must not be read as this start's result.
                if (state is RecordingState.Error) {
                    RecordingSessionController.resetToIdle()
                }

                Log.w(TAG, "HARDWARE TRIGGER: starting video recording ($decision)")
                val result = CaptureStartFeedback.startAndConfirm(
                    context = appContext,
                    target = TriggerTarget.VIDEO,
                    audioEnabled = settings.recordAudio,
                    vibrate = vibrate,
                    confirmTimeoutMs = if (decision == VideoTriggerDecision.START_QUEUED) {
                        QUEUED_CONFIRM_TIMEOUT_MS
                    } else {
                        CaptureStartFeedback.CONFIRM_TIMEOUT_MS
                    }
                ) {
                    TriggerServiceStarter.start(
                        appContext,
                        TriggerStartRequest(
                            target = TriggerTarget.VIDEO,
                            audioEnabled = settings.recordAudio,
                            facing = settings.preferredLens,
                            reason = "Hardware Key Trigger"
                        )
                    )
                }
                Log.i(TAG, "Video trigger result: $result")
            } finally {
                videoStartInFlight.set(false)
            }
        }
    }

    private fun executePhotoTriggerAction(context: Context, preferencesRepository: PreferencesRepository?) {
        val appContext = context.applicationContext
        val repo = preferencesRepository ?: PreferencesRepository(appContext)
        TriggerServiceStarter.scope.launch {
            val settings = repo.userSettingsFlow.first()
            Log.w(TAG, "HARDWARE TRIGGER: Snapping emergency photo")
            val result = CaptureStartFeedback.startAndConfirm(
                context = appContext,
                target = TriggerTarget.PHOTO,
                audioEnabled = false,
                vibrate = settings.discreetVibrationEnabled,
                // The photo service vibrates itself once the camera is being opened.
                successHaptic = false
            ) {
                EmergencyPhotoCaptureController.captureSinglePhoto(appContext, "Hardware Key Trigger Sequence B")
                null
            }
            Log.i(TAG, "Photo trigger result: $result")
        }
    }

    /** Toggles emergency audio, like video. */
    private fun executeAudioTriggerAction(context: Context, preferencesRepository: PreferencesRepository?) {
        val appContext = context.applicationContext
        val repo = preferencesRepository ?: PreferencesRepository(appContext)
        if (!audioStartInFlight.compareAndSet(false, true)) return
        TriggerServiceStarter.scope.launch {
            try {
                val settings = repo.userSettingsFlow.first()
                val vibrate = settings.discreetVibrationEnabled
                if (EmergencyAudioRecordingController.isRecording.value) {
                    Log.w(TAG, "HARDWARE TRIGGER: stopping emergency audio")
                    EmergencyAudioRecordingController.stopRecording(appContext)
                    if (vibrate) HapticFeedback.vibrate(appContext, HapticFeedback.Pattern.STOPPED)
                    return@launch
                }
                Log.w(TAG, "HARDWARE TRIGGER: starting emergency audio")
                val result = CaptureStartFeedback.startAndConfirm(
                    context = appContext,
                    target = TriggerTarget.AUDIO,
                    audioEnabled = true,
                    vibrate = vibrate
                ) {
                    TriggerServiceStarter.start(
                        appContext,
                        TriggerStartRequest(target = TriggerTarget.AUDIO, reason = "Hardware Key Trigger")
                    )
                }
                Log.i(TAG, "Audio trigger result: $result")
            } finally {
                audioStartInFlight.set(false)
            }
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
        _lastResultA.value = SequenceResult.Progress(0, detectorA.requiredClicks)
        detectorB.reset()
        _lastResultB.value = SequenceResult.Progress(0, detectorB.requiredClicks)
        detectorC.reset()
        _lastResultC.value = SequenceResult.Progress(0, detectorC.requiredClicks)
    }
}
