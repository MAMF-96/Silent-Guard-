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
import com.example.storage.StorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    private val preferencesRepository by lazy { PreferencesRepository(applicationContext) }
    private val storageRepository by lazy { StorageRepository(applicationContext, preferencesRepository) }
    private val notificationManager by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_AUDIO
        when (action) {
            ACTION_START_AUDIO -> {
                startAudioRecording()
            }
            ACTION_STOP_AUDIO -> {
                stopAudioRecording()
            }
        }
        return START_STICKY
    }

    private fun startAudioRecording() {
        // 1. Post initial foreground notification
        val notification = buildNotification(isStealth = false, durationText = "00:00")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground audio service", e)
            stopSelf()
            return
        }

        // 2. Acquire WakeLock
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SilentGuard:AudioWakeLock").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock acquisition failed", e)
        }

        // 3. Prepare target file and MediaRecorder
        try {
            val target = storageRepository.createEmergencyAudioFile()
            currentAudioFile = target

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128000)
                setAudioSamplingRate(44100)
                setOutputFile(target.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            startTimeMs = android.os.SystemClock.elapsedRealtime()

            EmergencyAudioRecordingController.updateRecordingState(true)

            // Start duration ticker
            tickerJob?.cancel()
            tickerJob = serviceScope.launch {
                val stealth = preferencesRepository.userSettingsFlow.first().stealthNotificationMode
                while (isActive) {
                    val elapsedSec = (android.os.SystemClock.elapsedRealtime() - startTimeMs) / 1000L
                    EmergencyAudioRecordingController.updateDuration(elapsedSec)
                    val mins = elapsedSec / 60
                    val secs = elapsedSec % 60
                    val formatted = String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(stealth, formatted))
                    delay(1000L)
                }
            }

            Log.i(TAG, "Emergency Audio Recording started successfully: ${target.name}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaRecorder", e)
            stopAudioRecording()
        }
    }

    private fun stopAudioRecording() {
        tickerJob?.cancel()
        tickerJob = null

        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Exception while stopping MediaRecorder", e)
        }
        mediaRecorder = null

        currentAudioFile?.let { file ->
            if (file.exists() && file.length() > 0) {
                EmergencyAudioRecordingController.onAudioSaved(file)
            } else {
                file.delete()
            }
        }

        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null

        EmergencyAudioRecordingController.updateRecordingState(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopAudioRecording()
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
            .setContentTitle("System Service")
            .setContentText("Running in background")
            .setSmallIcon(R.drawable.ic_transparent)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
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
