package com.example.trigger

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.EmergencyAudioRecordingController
import com.example.camera.EmergencyPhotoCaptureController
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.service.EmergencyAudioService
import com.example.service.EmergencyPhotoService
import com.example.service.RecordingService
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Which capture pipeline a trigger wants to start. */
enum class TriggerTarget {
    VIDEO,
    AUDIO,
    PHOTO
}

/** A request to start one capture foreground service. */
data class TriggerStartRequest(
    val target: TriggerTarget,
    val audioEnabled: Boolean = true,
    val facing: String = "BACK",
    val reason: String = "Trigger"
)

/** Result of [TriggerServiceStarter.start]. */
enum class TriggerStartOutcome {
    /** startForegroundService() was accepted while the app was visible. */
    STARTED,

    /** App was in the background (or the direct start was refused): handed off to
     *  [TriggerLaunchActivity] and/or the tap-to-start fallback notification. */
    DEFERRED,

    /** Nothing could be started; the error has been reported to the relevant controller. */
    FAILED
}

/** Something that happened to a start request after [TriggerServiceStarter.start] returned. */
data class TriggerSignal(
    val seq: Long,
    val target: TriggerTarget,
    val kind: Kind,
    val message: String? = null
) {
    enum class Kind {
        /** The tap-to-start notification is showing; nothing runs until the user taps it. */
        FALLBACK_POSTED,

        /** The start was refused; nothing is capturing. */
        FAILED
    }
}

/**
 * Single, crash-safe entry point for starting camera/microphone foreground services from
 * triggers (hardware keys, shake, quick actions).
 *
 * Background: since Android 12 a background app may not call startForegroundService()
 * (ForegroundServiceStartNotAllowedException), and since Android 11/14 camera and microphone
 * foreground services only get access when started "while in use" (visible UI). So:
 *  - App visible  -> start the service directly (wrapped in try/catch).
 *  - App hidden   -> launch the invisible [TriggerLaunchActivity], which becomes visible for a
 *                    moment, starts the service, and finishes. Launching it from the background
 *                    is allowed while our AccessibilityService is bound (the system binds it with
 *                    BIND_ALLOW_BACKGROUND_ACTIVITY_STARTS). If it has not run within
 *                    [ACTIVITY_HANDOFF_TIMEOUT_MS], a high-priority notification is posted whose
 *                    tap starts the capture.
 */
object TriggerServiceStarter {

    private const val TAG = "TriggerServiceStarter"

    const val FALLBACK_CHANNEL_ID = "silent_guard_trigger_fallback_v1"
    const val FALLBACK_NOTIFICATION_ID = 9231
    private const val FALLBACK_REQUEST_CODE = 9232
    // Long enough for the screen to wake when the trigger fires with the display off.
    private const val ACTIVITY_HANDOFF_TIMEOUT_MS = 3000L

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught failure in trigger coroutine", throwable)
    }

    /** Owned scope for all trigger work. SupervisorJob: one failure never cancels the others. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    /** The request waiting for [TriggerLaunchActivity] (or the notification tap) to run it. */
    private val pendingRequest = AtomicReference<TriggerStartRequest?>(null)

    private val signalSeq = AtomicLong(0L)
    private val _signals = MutableSharedFlow<TriggerSignal>(
        replay = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /** Late outcomes of start requests. Filter by `seq > currentSignalSeq()` taken before starting. */
    val signals: SharedFlow<TriggerSignal> = _signals.asSharedFlow()

    fun currentSignalSeq(): Long = signalSeq.get()

    private fun emitSignal(target: TriggerTarget, kind: TriggerSignal.Kind, message: String? = null) {
        _signals.tryEmit(TriggerSignal(signalSeq.incrementAndGet(), target, kind, message))
    }

    /**
     * Runtime permissions without which the pipeline for [target] cannot capture anything.
     * Video without the microphone permission still records (muted), so only CAMERA is required
     * whatever [audioEnabled] says.
     */
    @Suppress("UNUSED_PARAMETER")
    fun requiredPermissions(target: TriggerTarget, audioEnabled: Boolean = true): List<String> =
        when (target) {
            TriggerTarget.VIDEO -> listOf(Manifest.permission.CAMERA)
            TriggerTarget.AUDIO -> listOf(Manifest.permission.RECORD_AUDIO)
            TriggerTarget.PHOTO -> listOf(Manifest.permission.CAMERA)
        }

    fun hasRequiredPermissions(context: Context, target: TriggerTarget, audioEnabled: Boolean = true): Boolean =
        requiredPermissions(target, audioEnabled).all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }

    fun start(context: Context, request: TriggerStartRequest): TriggerStartOutcome {
        val appContext = context.applicationContext
        if (isAppInForeground()) {
            val error = startDirect(appContext, request)
            if (error == null) return TriggerStartOutcome.STARTED
            Log.w(TAG, "Direct start of ${request.target} refused while visible; using fallback", error)
        }
        return deferToVisibleLaunch(appContext, request)
    }

    /**
     * Starts the foreground service immediately. Returns null on success or the exception that
     * prevented the start. Never throws.
     */
    fun startDirect(context: Context, request: TriggerStartRequest): Throwable? {
        return try {
            context.startForegroundService(buildServiceIntent(context, request))
            null
        } catch (e: android.app.ForegroundServiceStartNotAllowedException) {
            e
        } catch (e: SecurityException) {
            e
        } catch (e: IllegalStateException) {
            e
        } catch (e: RuntimeException) {
            e
        }
    }

    fun buildServiceIntent(context: Context, request: TriggerStartRequest): Intent {
        return when (request.target) {
            TriggerTarget.VIDEO -> Intent(context, RecordingService::class.java).apply {
                action = RecordingService.ACTION_START_RECORDING
                putExtra(RecordingService.EXTRA_AUDIO_ENABLED, request.audioEnabled)
                putExtra(RecordingService.EXTRA_FACING, request.facing)
            }
            TriggerTarget.AUDIO -> Intent(context, EmergencyAudioService::class.java).apply {
                action = EmergencyAudioService.ACTION_START_AUDIO
            }
            TriggerTarget.PHOTO -> Intent(context, EmergencyPhotoService::class.java).apply {
                action = EmergencyPhotoService.ACTION_START_PHOTO_CAPTURE
            }
        }
    }

    /** True only when one of our activities is the visible top activity. */
    fun isAppInForeground(): Boolean {
        return try {
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        } catch (e: RuntimeException) {
            false
        }
    }

    private fun deferToVisibleLaunch(context: Context, request: TriggerStartRequest): TriggerStartOutcome {
        pendingRequest.set(request)

        val activityLaunched = try {
            context.startActivity(TriggerLaunchActivity.directIntent(context, request))
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not launch TriggerLaunchActivity directly", e)
            false
        }

        if (!activityLaunched) {
            val posted = postFallbackNotification(context, request)
            if (!posted) {
                pendingRequest.compareAndSet(request, null)
                reportFailure(request.target, BLOCKED_NO_NOTIFICATIONS)
                return TriggerStartOutcome.FAILED
            }
            emitSignal(request.target, TriggerSignal.Kind.FALLBACK_POSTED)
            return TriggerStartOutcome.DEFERRED
        }

        // The system may silently drop a background activity launch. If the activity has not
        // consumed the request shortly, show the tap-to-start notification.
        scope.launch {
            delay(ACTIVITY_HANDOFF_TIMEOUT_MS)
            if (pendingRequest.get() === request) {
                if (postFallbackNotification(context, request)) {
                    emitSignal(request.target, TriggerSignal.Kind.FALLBACK_POSTED)
                } else if (pendingRequest.compareAndSet(request, null)) {
                    Log.w(TAG, "Fallback notification could not be posted for ${request.target}")
                    reportFailure(request.target, BLOCKED_NO_NOTIFICATIONS)
                }
            }
        }
        return TriggerStartOutcome.DEFERRED
    }

    /** Called by [TriggerLaunchActivity]: takes the pending request so it runs only once. */
    internal fun consumePendingRequest(): TriggerStartRequest? = pendingRequest.getAndSet(null)

    /** Drops a pending request for [target] that an explicit request supersedes. */
    internal fun discardPendingRequest(target: TriggerTarget) {
        pendingRequest.getAndUpdate { pending -> if (pending?.target == target) null else pending }
    }

    internal fun cancelFallbackNotification(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(FALLBACK_NOTIFICATION_ID)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not cancel fallback notification", e)
        }
    }

    /** Runs a request from a visible activity. No further fallback (avoids loops). */
    internal fun runFromVisibleActivity(context: Context, request: TriggerStartRequest) {
        val error = startDirect(context.applicationContext, request)
        if (error != null) {
            Log.e(TAG, "Start of ${request.target} failed even while visible", error)
            reportFailure(request.target, error.localizedMessage ?: "Foreground service start refused")
        }
    }

    private fun postFallbackNotification(context: Context, request: TriggerStartRequest): Boolean {
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            if (!nm.areNotificationsEnabled()) return false

            val channel = NotificationChannel(
                FALLBACK_CHANNEL_ID,
                context.getString(R.string.trigger_fallback_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.trigger_fallback_channel_desc)
                setSound(null, null)
                enableVibration(true)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)

            val tapIntent = PendingIntent.getActivity(
                context,
                FALLBACK_REQUEST_CODE,
                TriggerLaunchActivity.notificationIntent(context, request),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, FALLBACK_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_transparent)
                .setContentTitle(context.getString(R.string.trigger_fallback_title))
                .setContentText(context.getString(R.string.trigger_fallback_text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(tapIntent)
                .setAutoCancel(true)
                .build()
            nm.notify(FALLBACK_NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; fallback notification skipped", e)
            false
        } catch (e: RuntimeException) {
            Log.w(TAG, "Fallback notification failed", e)
            false
        }
    }

    private const val BLOCKED_NO_NOTIFICATIONS =
        "Background start blocked and notifications are off, so no tap-to-start prompt could be shown"

    private fun reportFailure(target: TriggerTarget, message: String) {
        emitSignal(target, TriggerSignal.Kind.FAILED, message)
        when (target) {
            TriggerTarget.VIDEO -> RecordingSessionController.updateState(
                RecordingState.Error(
                    RecordingErrorType.SERVICE_RESTRICTED,
                    "Could not start safety recording: $message"
                )
            )
            TriggerTarget.PHOTO -> EmergencyPhotoCaptureController.onStartFailed(message)
            TriggerTarget.AUDIO -> EmergencyAudioRecordingController.onStartFailed(message)
        }
    }
}
