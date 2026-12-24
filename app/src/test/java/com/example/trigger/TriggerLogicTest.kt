package com.example.trigger

import android.Manifest
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerLogicTest {

    private fun active() = RecordingState.Active(
        sessionId = "s",
        segmentIndex = 0,
        totalDurationMs = 0L,
        segmentDurationMs = 0L,
        storageUsedMb = 0.0,
        audioEnabled = true
    )

    @Test
    fun `video trigger never stops a running or starting recording`() {
        assertEquals(VideoTriggerDecision.ALREADY_RECORDING, decideVideoTrigger(active()))
        assertEquals(VideoTriggerDecision.ALREADY_RECORDING, decideVideoTrigger(RecordingState.Starting))
    }

    @Test
    fun `video trigger during sealing sends a queued start`() {
        assertEquals(VideoTriggerDecision.START_QUEUED, decideVideoTrigger(RecordingState.Stopping("x")))
        assertEquals(VideoTriggerDecision.START_QUEUED, decideVideoTrigger(RecordingState.Saving))
    }

    @Test
    fun `video trigger starts from idle, completed and error`() {
        assertEquals(VideoTriggerDecision.START, decideVideoTrigger(RecordingState.Idle))
        assertEquals(VideoTriggerDecision.START, decideVideoTrigger(RecordingState.Completed("s", 1, 1000L)))
        assertEquals(
            VideoTriggerDecision.START,
            decideVideoTrigger(RecordingState.Error(RecordingErrorType.UNKNOWN, "boom"))
        )
    }

    @Test
    fun `timing setting is clamped and drives the sequence window`() {
        assertEquals(TriggerTiming.MIN_TIMEOUT_MS, TriggerTiming.interTapTimeoutMs(10L))
        assertEquals(TriggerTiming.MAX_TIMEOUT_MS, TriggerTiming.interTapTimeoutMs(99_999L))
        assertEquals(1000L, TriggerTiming.interTapTimeoutMs(1000L))
        assertEquals(1500L, TriggerTiming.sequenceWindowMs(300L, 3))
        assertEquals(4000L, TriggerTiming.sequenceWindowMs(2000L, 3))
    }

    @Test
    fun `slow timing setting lets wider tap gaps trigger`() {
        val timeout = 1200L
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            interTapTimeoutMs = TriggerTiming.interTapTimeoutMs(timeout),
            sequenceWindowTimeoutMs = TriggerTiming.sequenceWindowMs(timeout, 3)
        )
        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 2100L)
        assertEquals(SequenceResult.Triggered, detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 3200L))
    }

    @Test
    fun `fast timing setting rejects slow taps`() {
        val timeout = 300L
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            interTapTimeoutMs = TriggerTiming.interTapTimeoutMs(timeout),
            sequenceWindowTimeoutMs = TriggerTiming.sequenceWindowMs(timeout, 3)
        )
        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1500L)
        val res = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 2000L)
        assertTrue(res is SequenceResult.Progress)
    }

    @Test
    fun `required clicks follow the sequence length`() {
        val detector = HardwareButtonSequenceDetector(sequenceType = HardwareSequenceType.UP_UP_DOWN)
        assertEquals(3, detector.requiredClicks)
        val res = detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1000L)
        assertEquals(SequenceResult.Progress(1, 3), res)
    }

    @Test
    fun `video needs only the camera permission`() {
        assertEquals(listOf(Manifest.permission.CAMERA), TriggerServiceStarter.requiredPermissions(TriggerTarget.VIDEO, true))
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), TriggerServiceStarter.requiredPermissions(TriggerTarget.AUDIO))
        assertEquals(listOf(Manifest.permission.CAMERA), TriggerServiceStarter.requiredPermissions(TriggerTarget.PHOTO))
    }

    private fun armed() = ProtectionState(
        triggerEnabled = true,
        accessibilityBound = true,
        accessibilityEnabled = true,
        shakeEnabled = false,
        notificationsEnabled = true,
        cameraPermission = true,
        micPermission = true,
        batteryOptimizationIgnored = true
    )

    @Test
    fun `fully armed state has no problems`() {
        val state = armed()
        assertTrue(state.isFullyArmed)
        assertTrue(state.problems.isEmpty())
        assertTrue(state.warnings.isEmpty())
    }

    @Test
    fun `disabled trigger is never armed and reports only that`() {
        val state = armed().copy(triggerEnabled = false)
        assertFalse(state.isFullyArmed)
        assertEquals(1, state.problems.size)
    }

    @Test
    fun `unbound accessibility service or stopped shake service blocks arming`() {
        assertFalse(armed().copy(accessibilityBound = false).isFullyArmed)
        assertFalse(armed().copy(accessibilityEnabled = false).isFullyArmed)
        assertFalse(armed().copy(shakeEnabled = true, shakeServiceRunning = false).isFullyArmed)
        assertTrue(armed().copy(shakeEnabled = true, shakeServiceRunning = true).isFullyArmed)
    }

    @Test
    fun `missing permissions and notifications block arming`() {
        assertFalse(armed().copy(cameraPermission = false).isFullyArmed)
        assertFalse(armed().copy(micPermission = false).isFullyArmed)
        assertFalse(armed().copy(notificationsEnabled = false).isFullyArmed)
    }

    @Test
    fun `battery optimization and last failure are warnings only`() {
        val state = armed().copy(batteryOptimizationIgnored = false, lastFailure = "x")
        assertTrue(state.isFullyArmed)
        assertEquals(2, state.warnings.size)
    }
}
