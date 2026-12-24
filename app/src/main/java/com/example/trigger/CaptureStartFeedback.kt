package com.example.trigger

import android.content.Context
import android.util.Log
import com.example.audio.EmergencyAudioRecordingController
import com.example.camera.EmergencyPhotoCaptureController
import com.example.camera.PhotoCaptureState
import com.example.feedback.HapticFeedback
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How a trigger start ended, as far as the user needs to know. */
sealed interface CaptureStartResult {
    data object Started : CaptureStartResult
    data object AwaitingTap : CaptureStartResult
    data class Failed(val reason: String) : CaptureStartResult
}

/**
 * Starts a capture and gives honest feedback: the "started" haptic only once the pipeline
 * reports it is running, a distinct pattern while a tap-to-start prompt is pending, and a
 * failure haptic plus [CaptureAlerts] notification when nothing records.
 */
object CaptureStartFeedback {

    private const val TAG = "CaptureStartFeedback"

    const val CONFIRM_TIMEOUT_MS = 6_000L
    const val PHOTO_CONFIRM_TIMEOUT_MS = 8_000L
    private const val LATE_START_WINDOW_MS = 30_000L

    /**
     * @param launch performs the actual start; returns the starter outcome, or null if the
     *   start path does not report one (late outcomes still arrive via [TriggerServiceStarter.signals]).
     * @param vibrate whether haptics are allowed at all (discreet vibration setting).
     * @param successHaptic false when the capture pipeline vibrates on its own when it starts.
     */
    suspend fun startAndConfirm(
        context: Context,
        target: TriggerTarget,
        audioEnabled: Boolean,
        vibrate: Boolean,
        successHaptic: Boolean = true,
        confirmTimeoutMs: Long = if (target == TriggerTarget.PHOTO) PHOTO_CONFIRM_TIMEOUT_MS else CONFIRM_TIMEOUT_MS,
        launch: () -> TriggerStartOutcome?
    ): CaptureStartResult {
        val appContext = context.applicationContext
        if (!TriggerServiceStarter.hasRequiredPermissions(appContext, target, audioEnabled)) {
            val reason = missingPermissionReason(target)
            onFailed(appContext, target, reason, vibrate)
            return CaptureStartResult.Failed(reason)
        }

        val sinceSeq = TriggerServiceStarter.currentSignalSeq()
        val staleAudioError = EmergencyAudioRecordingController.lastError.value
        val outcome = try {
            launch()
        } catch (e: RuntimeException) {
            Log.e(TAG, "Start of $target threw", e)
            TriggerStartOutcome.FAILED
        }
        if (outcome == TriggerStartOutcome.FAILED) {
            val reason = latestFailure(target, sinceSeq) ?: "The system refused to start the capture"
            onFailed(appContext, target, reason, vibrate)
            return CaptureStartResult.Failed(reason)
        }

        val timeout = confirmTimeoutMs
        val result = withTimeoutOrNull(timeout) { outcomes(target, sinceSeq, staleAudioError).first() }
            ?: CaptureStartResult.Failed("No confirmation that capture started within ${timeout / 1000}s")

        when (result) {
            CaptureStartResult.Started -> onStarted(appContext, target, vibrate && successHaptic)
            CaptureStartResult.AwaitingTap -> {
                if (vibrate) HapticFeedback.vibrate(appContext, HapticFeedback.Pattern.DEFERRED)
                watchForLateStart(appContext, target, vibrate && successHaptic)
            }
            is CaptureStartResult.Failed -> {
                onFailed(appContext, target, result.reason, vibrate)
                watchForLateStart(appContext, target, vibrate && successHaptic)
            }
        }
        return result
    }

    private fun outcomes(target: TriggerTarget, sinceSeq: Long, staleAudioError: String?): Flow<CaptureStartResult> {
        val pipeline: Flow<CaptureStartResult> = when (target) {
            TriggerTarget.VIDEO -> RecordingSessionController.recordingState.mapNotNull { state ->
                when (state) {
                    is RecordingState.Active -> CaptureStartResult.Started
                    is RecordingState.Error -> CaptureStartResult.Failed(state.message)
                    else -> null
                }
            }
            TriggerTarget.AUDIO -> combine(
                EmergencyAudioRecordingController.isRecording,
                EmergencyAudioRecordingController.lastError
            ) { recording, error ->
                when {
                    recording -> CaptureStartResult.Started
                    error != null && error != staleAudioError -> CaptureStartResult.Failed(error)
                    else -> null
                }
            }.filterNotNull()
            TriggerTarget.PHOTO -> combine(
                EmergencyPhotoCaptureController.photoCaptureState,
                EmergencyPhotoCaptureController.isServiceRunning
            ) { state, running ->
                when {
                    state is PhotoCaptureState.Error -> CaptureStartResult.Failed(state.message)
                    running || state is PhotoCaptureState.SingleShotSaved -> CaptureStartResult.Started
                    else -> null
                }
            }.filterNotNull()
        }
        val signals: Flow<CaptureStartResult> = TriggerServiceStarter.signals
            .filter { it.seq > sinceSeq && it.target == target }
            .map { signal ->
                when (signal.kind) {
                    TriggerSignal.Kind.FALLBACK_POSTED -> CaptureStartResult.AwaitingTap
                    TriggerSignal.Kind.FAILED -> CaptureStartResult.Failed(signal.message ?: "Start refused")
                }
            }
        return merge(pipeline, signals)
    }

    private fun latestFailure(target: TriggerTarget, sinceSeq: Long): String? =
        TriggerServiceStarter.signals.replayCache
            .lastOrNull { it.seq > sinceSeq && it.target == target && it.kind == TriggerSignal.Kind.FAILED }
            ?.message

    /** A start can still succeed after a timeout or a notification tap; report it honestly. */
    private fun watchForLateStart(context: Context, target: TriggerTarget, haptic: Boolean) {
        TriggerServiceStarter.scope.launch {
            val started = withTimeoutOrNull(LATE_START_WINDOW_MS) {
                startedFlow(target).first()
            }
            if (started != null) {
                Log.i(TAG, "$target started late; clearing failure alert")
                onStarted(context, target, haptic)
            }
        }
    }

    private fun startedFlow(target: TriggerTarget): Flow<Unit> = when (target) {
        TriggerTarget.VIDEO -> RecordingSessionController.recordingState
            .filter { it is RecordingState.Active }
            .map { }
        TriggerTarget.AUDIO -> EmergencyAudioRecordingController.isRecording.filter { it }.map { }
        TriggerTarget.PHOTO -> EmergencyPhotoCaptureController.isServiceRunning.filter { it }.map { }
    }

    private fun onStarted(context: Context, target: TriggerTarget, haptic: Boolean) {
        if (haptic) HapticFeedback.vibrate(context, HapticFeedback.Pattern.STARTED)
        CaptureAlerts.clearCaptureFailed(context, target)
        ProtectionStatus.reportFailure(null)
    }

    fun onFailed(context: Context, target: TriggerTarget, reason: String, vibrate: Boolean) {
        Log.e(TAG, "$target trigger did not start: $reason")
        if (vibrate) HapticFeedback.vibrate(context, HapticFeedback.Pattern.FAILED)
        CaptureAlerts.notifyCaptureFailed(context, target, reason)
    }

    private fun missingPermissionReason(target: TriggerTarget): String = when (target) {
        TriggerTarget.VIDEO -> "Camera permission is missing. Open the app to grant it."
        TriggerTarget.AUDIO -> "Microphone permission is missing. Open the app to grant it."
        TriggerTarget.PHOTO -> "Camera permission is missing. Open the app to grant it."
    }
}
