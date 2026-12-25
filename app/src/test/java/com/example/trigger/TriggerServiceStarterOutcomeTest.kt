package com.example.trigger

import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.audio.EmergencyAudioRecordingController
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.service.RecordingService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriggerServiceStarterOutcomeTest {

    /** A context in which the system refuses foreground service starts, as it does in the background. */
    private class RestrictedContext(base: Context, private val refuseActivity: Boolean) : ContextWrapper(base) {
        val launched = mutableListOf<Intent>()

        override fun getApplicationContext(): Context = this

        override fun startForegroundService(service: Intent): ComponentName? =
            throw SecurityException("background start refused")

        override fun startActivity(intent: Intent) {
            if (refuseActivity) throw SecurityException("background activity refused")
            launched.add(intent)
        }
    }

    private lateinit var context: Context
    private lateinit var notifications: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        TriggerServiceStarter.consumePendingRequest()
        RecordingSessionController.resetToIdle()
    }

    @After
    fun tearDown() {
        TriggerServiceStarter.consumePendingRequest()
        RecordingSessionController.resetToIdle()
    }

    private fun awaitSignal(after: Long, target: TriggerTarget, kind: TriggerSignal.Kind): TriggerSignal =
        runBlocking {
            withTimeout(15_000L) {
                TriggerServiceStarter.signals.first { it.seq > after && it.target == target && it.kind == kind }
            }
        }

    @Test
    fun `a visible app starts the service directly`() {
        val app = shadowOf(context as Application)
        while (app.nextStartedService != null) {
            // Drop anything started before this test.
        }

        val outcome = TriggerServiceStarter.start(
            context,
            TriggerStartRequest(TriggerTarget.VIDEO, audioEnabled = false, facing = "FRONT")
        )

        assertEquals(TriggerStartOutcome.STARTED, outcome)
        val service = app.nextStartedService
        assertNotNull(service)
        assertEquals(RecordingService.ACTION_START_RECORDING, service!!.action)
        assertEquals(false, service.getBooleanExtra(RecordingService.EXTRA_AUDIO_ENABLED, true))
        assertEquals("FRONT", service.getStringExtra(RecordingService.EXTRA_FACING))
    }

    @Test
    fun `a refused start is deferred to the launch activity and runs only once`() {
        val restricted = RestrictedContext(context, refuseActivity = false)
        val request = TriggerStartRequest(TriggerTarget.VIDEO)

        assertEquals(TriggerStartOutcome.DEFERRED, TriggerServiceStarter.start(restricted, request))

        assertEquals(1, restricted.launched.size)
        assertEquals(TriggerLaunchActivity::class.java.name, restricted.launched[0].component?.className)
        assertEquals(request, TriggerServiceStarter.consumePendingRequest())
        assertNull(TriggerServiceStarter.consumePendingRequest())
    }

    @Test
    fun `a silently dropped activity launch ends in a tap-to-start notification`() {
        val restricted = RestrictedContext(context, refuseActivity = false)
        val before = TriggerServiceStarter.currentSignalSeq()

        TriggerServiceStarter.start(restricted, TriggerStartRequest(TriggerTarget.AUDIO))

        // Nobody consumes the request, so the hand-off times out after a few seconds.
        awaitSignal(before, TriggerTarget.AUDIO, TriggerSignal.Kind.FALLBACK_POSTED)
        assertNotNull(shadowOf(notifications).getNotification(TriggerServiceStarter.FALLBACK_NOTIFICATION_ID))
    }

    @Test
    fun `a refused activity launch posts the notification at once`() {
        val restricted = RestrictedContext(context, refuseActivity = true)
        val before = TriggerServiceStarter.currentSignalSeq()

        val outcome = TriggerServiceStarter.start(restricted, TriggerStartRequest(TriggerTarget.PHOTO))

        assertEquals(TriggerStartOutcome.DEFERRED, outcome)
        awaitSignal(before, TriggerTarget.PHOTO, TriggerSignal.Kind.FALLBACK_POSTED)
        assertNotNull(shadowOf(notifications).getNotification(TriggerServiceStarter.FALLBACK_NOTIFICATION_ID))
    }

    @Test
    fun `with no activity and no notifications a video start fails loudly`() {
        shadowOf(notifications).setNotificationsEnabled(false)
        val restricted = RestrictedContext(context, refuseActivity = true)
        val before = TriggerServiceStarter.currentSignalSeq()

        val outcome = TriggerServiceStarter.start(restricted, TriggerStartRequest(TriggerTarget.VIDEO))

        assertEquals(TriggerStartOutcome.FAILED, outcome)
        assertNotNull(awaitSignal(before, TriggerTarget.VIDEO, TriggerSignal.Kind.FAILED).message)
        val state = RecordingSessionController.recordingState.value
        assertTrue(state is RecordingState.Error)
        assertEquals(RecordingErrorType.SERVICE_RESTRICTED, (state as RecordingState.Error).errorType)
        assertNull(TriggerServiceStarter.consumePendingRequest())
    }

    @Test
    fun `a failed audio start is reported to the audio controller`() {
        shadowOf(notifications).setNotificationsEnabled(false)
        val restricted = RestrictedContext(context, refuseActivity = true)
        EmergencyAudioRecordingController.updateRecordingState(true) // clears an earlier error
        EmergencyAudioRecordingController.updateRecordingState(false)

        val outcome = TriggerServiceStarter.start(restricted, TriggerStartRequest(TriggerTarget.AUDIO))

        assertEquals(TriggerStartOutcome.FAILED, outcome)
        assertNotNull(EmergencyAudioRecordingController.lastError.value)
    }
}
