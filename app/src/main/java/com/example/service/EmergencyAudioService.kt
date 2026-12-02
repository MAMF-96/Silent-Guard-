package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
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
import com.example.permissions.PermissionManager
import com.example.storage.StorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class EmergencyAudioService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var mediaRecorder: MediaRecorder? = null
    private var currentAudioFile: File? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var tickerJob: Job? = null
    private var startTimeMs: Long = 0L
    private var foregroundStarted = false
    private var isStopping = false
    @Volatile private var stealthNotifications = true
    // Outlives serviceScope so the vault seal of the finished file can complete.
    private val sealScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val preferencesRepository by lazy { PreferencesRepository(applicationContext) }
    private val storageRepository by lazy { StorageRepository(applicationContext, preferencesRepository) }
    private val notificationManager by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_AUDIO

        // startForeground() first and unconditionally, before any early stopSelf().
        if (!ensureForeground()) {
            EmergencyAudioRecordingController.updateRecordingState(false)
            stopSelf()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_START_AUDIO -> {
                if (mediaRecorder != null) {
                    Log.i(TAG, "START ignored: audio recording already active")
                } else {
                    isStopping = false
                    startAudioRecording()
                }
            }
            ACTION_STOP_AUDIO -> {
                stopAudioRecording()
            }
        }
        return START_STICKY
    }

    private fun ensureForeground(): Boolean {
        if (foregroundStarted) return true
        if (!PermissionManager.hasAudioPermission(this)) {
            Log.w(TAG, "RECORD_AUDIO permission missing; cannot run audio service")
            return false
        }
        return try {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(isStealth = stealthNotifications, durationText = "00:00"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
            foregroundStarted = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground audio service", e)
            false
        }
    }

    private fun startAudioRecording() {
        // Acquire WakeLock (release any previous one first)
        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
        wakeLock = null
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SilentGuard:AudioWakeLock").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock acquisition failed", e)
        }

        // Prepare target file and MediaRecorder
        var recorder: MediaRecorder? = null
        try {
            val target = storageRepository.createEmergencyAudioFile()
            currentAudioFile = target

            val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder = created

            created.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128000)
                setAudioSamplingRate(44100)
                setOutputFile(target.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = created
            startTimeMs = android.os.SystemClock.elapsedRealtime()

            EmergencyAudioRecordingController.updateRecordingState(true)

            // Start duration ticker
            tickerJob?.cancel()
            tickerJob = serviceScope.launch {
                stealthNotifications = preferencesRepository.userSettingsFlow.first().stealthNotificationMode
                while (isActive) {
                    val elapsedSec = (android.os.SystemClock.elapsedRealtime() - startTimeMs) / 1000L
                    EmergencyAudioRecordingController.updateDuration(elapsedSec)
                    val mins = elapsedSec / 60
                    val secs = elapsedSec % 60
                    val formatted = String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(stealthNotifications, formatted))
                    delay(1000L)
                }
            }

            Log.i(TAG, "Emergency Audio Recording started successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaRecorder", e)
            // Release the local recorder so the microphone is not left held.
            try { recorder?.release() } catch (_: Exception) {}
            mediaRecorder = null
            try { currentAudioFile?.delete() } catch (_: Exception) {}
            currentAudioFile = null
            stopAudioRecording()
        }
    }

    private fun stopAudioRecording() {
        if (isStopping) return
        isStopping = true
        tickerJob?.cancel()
        tickerJob = null

        val recorder = mediaRecorder
        mediaRecorder = null
        var stoppedCleanly = false
        if (recorder != null) {
            try {
                recorder.stop()
                stoppedCleanly = true
            } catch (e: Exception) {
                Log.w(TAG, "Exception while stopping MediaRecorder", e)
            } finally {
                try { recorder.release() } catch (_: Exception) {}
            }
        }

        val file = currentAudioFile
        currentAudioFile = null
        val hasData = stoppedCleanly && file != null && file.exists() && file.length() > 0

        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
        wakeLock = null

        EmergencyAudioRecordingController.updateRecordingState(false)

        if (hasData && file != null) {
            sealScope.launch {
                val finalFile = try {
                    storageRepository.sealMediaFile(file)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to seal emergency audio for the vault", e)
                    file
                }
                withContext(Dispatchers.Main) {
                    EmergencyAudioRecordingController.onAudioSaved(finalFile)
                    finishService()
                }
            }
        } else {
            try { file?.delete() } catch (_: Exception) {}
            finishService()
        }
    }

    private fun finishService() {
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        stopSelf()
    }

    override fun onDestroy() {
        stopAudioRecording()
        serviceScope.cancel()
        foregroundStarted = false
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
