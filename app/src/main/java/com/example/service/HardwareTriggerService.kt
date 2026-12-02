package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import com.example.trigger.HardwareTriggerController
import com.example.trigger.ShakeDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight "specialUse" foreground service that keeps the trigger pipeline armed while the
 * app is in the background: it keeps the detectors configured from settings and runs the
 * optional shake detector.
 *
 * Volume keys are NOT detected here. In the background they come exclusively from
 * [VolumeKeyAccessibilityService] (real KeyEvents). This service never touches stream volumes,
 * audio focus, media sessions or wake locks.
 */
class HardwareTriggerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var preferencesRepository: PreferencesRepository
    private var settingsJob: Job? = null
    private var shakeDetector: ShakeDetector? = null
    private var isStopping = false

    private val notificationManager by lazy {
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(applicationContext)

        // K1: always enter the foreground state first, before any stopSelf() path.
        createNotificationChannel()
        if (!startForegroundServiceNotification()) {
            isStopping = true
            stopSelf()
            return
        }

        if (!preferencesRepository.isHardwareTriggerEnabledFast()) {
            stopSelfCleanly(persistDisabled = false)
            return
        }

        HardwareTriggerController.setServiceRunning(true)
        shakeDetector = ShakeDetector {
            Log.w(TAG, "Shake gesture triggered video recording action")
            HardwareTriggerController.executeVideoTriggerAction(applicationContext, preferencesRepository)
        }

        settingsJob = serviceScope.launch {
            preferencesRepository.userSettingsFlow.collect { settings ->
                if (!settings.hardwareTriggerServiceEnabled) {
                    // The user already turned it off; nothing to persist.
                    stopSelfCleanly(persistDisabled = false)
                } else {
                    applySettings(settings)
                }
            }
        }
    }

    private fun applySettings(settings: UserSettings) {
        HardwareTriggerController.configureDetector(settings)
        val detector = shakeDetector ?: return
        if (settings.shakeTriggerEnabled) {
            detector.shakeThresholdGForce = settings.shakeSensitivityGForce
            detector.start(applicationContext)
        } else {
            detector.stop()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // K1: every startForegroundService() must be matched by startForeground().
        if (!startForegroundServiceNotification()) {
            isStopping = true
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_STOP_SERVICE) {
            stopSelfCleanly(persistDisabled = true)
            return START_NOT_STICKY
        }

        if (isStopping || !preferencesRepository.isHardwareTriggerEnabledFast()) {
            stopSelfCleanly(persistDisabled = false)
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    /**
     * @param persistDisabled true only for an explicit user stop (ACTION_STOP_SERVICE). Internal
     * stops (setting already off, start refused, system teardown) never rewrite the user setting.
     */
    private fun stopSelfCleanly(persistDisabled: Boolean) {
        isStopping = true
        HardwareTriggerController.setServiceRunning(false)
        HardwareTriggerController.resetProgress()
        teardownListeners()
        if (persistDisabled) {
            val repo = preferencesRepository
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    repo.setHardwareTriggerServiceEnabled(false)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not persist hardware trigger disabled state", e)
                }
            }
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: RuntimeException) {
            Log.w(TAG, "stopForeground failed", e)
        }
        notificationManager.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    /** Returns false if the system refused the foreground start. */
    private fun startForegroundServiceNotification(): Boolean {
        return try {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground notification for trigger service", e)
            false
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            201,
            openAppIntent,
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

    private fun teardownListeners() {
        settingsJob?.cancel()
        settingsJob = null
        try {
            shakeDetector?.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Shake detector stop failed", e)
        }
        shakeDetector = null
    }

    override fun onDestroy() {
        HardwareTriggerController.setServiceRunning(false)
        HardwareTriggerController.resetProgress()
        teardownListeners()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "HardwareTriggerService"
        const val CHANNEL_ID = "silent_guard_hardware_trigger_v1"
        const val NOTIFICATION_ID = 9229

        const val ACTION_START_SERVICE = "com.example.action.START_HARDWARE_TRIGGER"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_HARDWARE_TRIGGER"

        fun start(context: Context) {
            val intent = Intent(context, HardwareTriggerService::class.java).apply {
                action = ACTION_START_SERVICE
            }
            try {
                context.startForegroundService(intent)
            } catch (e: android.app.ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "Background start of HardwareTriggerService not allowed", e)
            } catch (e: SecurityException) {
                Log.e(TAG, "Missing permission to start HardwareTriggerService", e)
            } catch (e: IllegalStateException) {
                Log.e(TAG, "Failed to start HardwareTriggerService", e)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, HardwareTriggerService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            try {
                // Only deliver the stop if the service is running; never start it just to stop it.
                if (HardwareTriggerController.isServiceRunning.value) {
                    context.startService(intent)
                } else {
                    context.stopService(Intent(context, HardwareTriggerService::class.java))
                }
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Could not deliver stop; stopping service directly", e)
                try {
                    context.stopService(Intent(context, HardwareTriggerService::class.java))
                } catch (_: RuntimeException) {
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Could not stop HardwareTriggerService", e)
            }
        }
    }
}
