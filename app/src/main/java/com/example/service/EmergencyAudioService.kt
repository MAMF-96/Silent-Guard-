package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.EmergencyAudioRecordingController
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import com.example.permissions.PermissionManager
import com.example.recording.satisfyForegroundContract
import com.example.recording.settingsOrDefault
import com.example.storage.StorageRepository
import com.example.storage.WipeGuard
import com.example.trigger.CaptureAlerts
import com.example.trigger.TriggerTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class EmergencyAudioService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Unhandled failure in audio coroutine", error)
        // A live recording keeps running; only a failed start is fatal.
        if (mediaRecorder == null) {
            failStart("Audio recording could not start: ${error.localizedMessage ?: "Unknown error"}")
        }
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + exceptionHandler)
    private var mediaRecorder: MediaRecorder? = null
    private var currentAudioFile: File? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var startJob: Job? = null
    private var tickerJob: Job? = null
    private var startTimeMs: Long = 0L
    private var foregroundStarted = false
    // Bumped for every recording, so sealing an older file cannot stop a newer one.
    private var sessionGeneration = 0
    private var latestStartId = 0
    @Volatile private var stealthNotifications = true
    // Outlives serviceScope so the vault seal of the finished file can complete.
    private val sealScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val preferencesRepository by lazy { PreferencesRepository(applicationContext) }
    private val storageRepository by lazy { StorageRepository(applicationContext, preferencesRepository) }
    private val notificationManager by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }

    private val isBusy: Boolean
        get() = mediaRecorder != null || startJob?.isActive == true

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        // A null intent means the system recreated the service: never start recording from it.
        if (intent == null) {
            if (!isBusy) stopSelf(startId)
            return START_NOT_STICKY
        }

        when (intent.action ?: ACTION_START_AUDIO) {
            ACTION_START_AUDIO -> handleStart()
            // Stop requests arrive through startService(), so there is nothing to promote.
            ACTION_STOP_AUDIO -> {
                if (mediaRecorder != null) {
                    stopAudioRecording()
                } else if (startJob?.isActive == true) {
                    startJob?.cancel()
                    releaseWakeLock()
                    finishService()
                } else if (!foregroundStarted) {
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStart() {
        if (WipeGuard.isWiping(this)) {
            Log.w(TAG, "Audio capture refused: vault wipe in progress")
            answerForegroundRequest()
            if (mediaRecorder != null) {
                stopAudioRecording()
            } else {
                startJob?.cancel()
                releaseWakeLock()
                finishService()
            }
            return
        }
        if (isBusy) {
            promoteToForeground() // every startForegroundService() call must be answered
            Log.i(TAG, "START ignored: audio recording already active")
            return
        }
        if (!PermissionManager.hasAudioPermission(this)) {
            failStart("Microphone permission is required to record audio.")
            return
        }
        if (!promoteToForeground()) {
            failStart("Android blocked foreground audio recording.")
            return
        }

        sessionGeneration++
        acquireWakeLock()
        startJob = serviceScope.launch {
            startAudioRecording(preferencesRepository.settingsOrDefault())
        }
    }

    private fun promoteToForeground(): Boolean {
        return try {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(isStealth = stealthNotifications, durationText = "00:00"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
            foregroundStarted = true
            true
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to start foreground audio service", e)
            foregroundStarted
        }
    }

    private fun answerForegroundRequest() {
        if (foregroundStarted) {
            promoteToForeground()
            return
        }
        val notification = buildNotification(stealthNotifications, "00:00")
        if (satisfyForegroundContract(NOTIFICATION_ID, notification)) foregroundStarted = true
    }

    private fun reportFailure(message: String) {
        EmergencyAudioRecordingController.onStartFailed(message)
        CaptureAlerts.notifyCaptureFailed(this, TriggerTarget.AUDIO, message)
    }

    private fun failStart(message: String) {
        if (!foregroundStarted) answerForegroundRequest()
        reportFailure(message)
        EmergencyAudioRecordingController.updateRecordingState(false)
        releaseWakeLock()
        finishService()
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SilentGuard:AudioWakeLock").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock acquisition failed", e)
        }
    }

    private fun releaseWakeLock() {
        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
        wakeLock = null
    }

    private fun startAudioRecording(settings: UserSettings) {
        stealthNotifications = settings.stealthNotificationMode
        var recorder: MediaRecorder? = null
        try {
            val target = storageRepository.createEmergencyAudioFile()
            currentAudioFile = target

            val created = MediaRecorder(this)
            recorder = created

            created.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(settings.audioBitrate.value)
                setAudioSamplingRate(44100)
                setOutputFile(target.absolutePath)
                setOnErrorListener { _, what, _ ->
                    stopAudioRecording("Audio recording stopped: recorder error $what.")
                }
                prepare()
                start()
            }
            mediaRecorder = created
            startTimeMs = android.os.SystemClock.elapsedRealtime()

            EmergencyAudioRecordingController.updateRecordingState(true)
            CaptureAlerts.clearCaptureFailed(this, TriggerTarget.AUDIO)
            startTicker()
            Log.i(TAG, "Emergency Audio Recording started successfully")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaRecorder", e)
            // Release the local recorder so the microphone is not left held.
            try { recorder?.release() } catch (_: Exception) {}
            mediaRecorder = null
            try { currentAudioFile?.delete() } catch (_: Exception) {}
            currentAudioFile = null
            failStart("Audio recording could not start: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val elapsedSec = (android.os.SystemClock.elapsedRealtime() - startTimeMs) / 1000L
                EmergencyAudioRecordingController.updateDuration(elapsedSec)
                val formatted = String.format(java.util.Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
                try {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(stealthNotifications, formatted))
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Could not update audio notification", e)
                }
                delay(1000L)
            }
        }
    }

    /** [failure] is set when the recording ends for any reason other than a requested stop. */
    private fun stopAudioRecording(failure: String? = null) {
        val recorder = mediaRecorder ?: return
        mediaRecorder = null
        tickerJob?.cancel()
        tickerJob = null

        var stoppedCleanly = false
        try {
            recorder.stop()
            stoppedCleanly = true
        } catch (e: Exception) {
            Log.w(TAG, "Exception while stopping MediaRecorder", e)
        } finally {
            try { recorder.release() } catch (_: Exception) {}
        }

        val file = currentAudioFile
        currentAudioFile = null
        // After a recorder error the file may still be partly readable, so it is kept.
        val hasData = (stoppedCleanly || failure != null) && file != null && file.exists() && file.length() > 0

        releaseWakeLock()
        EmergencyAudioRecordingController.updateRecordingState(false)

        val elapsedMs = android.os.SystemClock.elapsedRealtime() - startTimeMs
        if (failure != null) {
            reportFailure(failure)
        } else if (!hasData && elapsedMs > 2000L) {
            reportFailure("The audio recording could not be saved.")
        }

        if (hasData && file != null) {
            val generation = sessionGeneration
            sealScope.launch {
                val finalFile = sealQuietly(file)
                withContext(Dispatchers.Main) {
                    if (finalFile.exists()) EmergencyAudioRecordingController.onAudioSaved(finalFile)
                    if (generation == sessionGeneration && !isBusy) finishService()
                }
            }
        } else {
            try { file?.delete() } catch (_: Exception) {}
            finishService()
        }
    }

    private fun sealQuietly(file: File): File {
        if (WipeGuard.isWiping(this)) {
            file.delete()
            return file
        }
        return try {
            storageRepository.sealMediaFile(file)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to seal emergency audio for the vault", e)
            file
        }
    }

    private fun finishService() {
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        foregroundStarted = false
        // Keeps the service alive when a newer command is still waiting to be delivered.
        stopSelfResult(latestStartId)
    }

    override fun onDestroy() {
        if (mediaRecorder != null) {
            stopAudioRecording("Audio recording was stopped by the system.")
        }
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(isStealth: Boolean, durationText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            301,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, EmergencyAudioService::class.java).apply {
            action = ACTION_STOP_AUDIO
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            302,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (isStealth) "System Service" else "Silent Guard")
            .setContentText(if (isStealth) "Running in background" else "Recording audio \u2022 $durationText")
            .setSmallIcon(R.drawable.ic_transparent)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "System Service",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "System background process"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
                setSound(null, null)
                enableVibration(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "emergency_audio_channel"
        const val NOTIFICATION_ID = 4040
        const val ACTION_START_AUDIO = "com.example.service.ACTION_START_AUDIO"
        const val ACTION_STOP_AUDIO = "com.example.service.ACTION_STOP_AUDIO"
        private const val TAG = "EmergencyAudioService"
    }
}
