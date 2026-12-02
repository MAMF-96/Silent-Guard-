package com.example.emergency

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.service.RecordingService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object EmergencyAlertManager {

    private const val TAG = "EmergencyAlertManager"
    private const val ALERT_CHANNEL_ID = "silent_guard_emergency_alerts_channel"
    private const val ALERT_NOTIFICATION_ID = 8888

    private val _alertState = MutableStateFlow<EmergencyAlertState>(EmergencyAlertState.Idle)
    val alertState: StateFlow<EmergencyAlertState> = _alertState.asStateFlow()

    fun triggerEmergencyAlert(
        context: Context,
        triggerSource: String = "HARDWARE_KEY_SEQUENCE",
        sosMessageTemplate: String,
        contacts: List<EmergencyContact>,
        startRecording: Boolean,
        discreetVibration: Boolean,
        audioEnabled: Boolean = true,
        cameraFacing: String = "BACK"
    ): String {
        val incidentId = "SOS-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val batteryPct = getBatteryPercentage(context)

        Log.w(TAG, "EMERGENCY PROTOCOL ACTIVATED: ID=$incidentId Source=$triggerSource Battery=$batteryPct%")

        // 1. Silent Haptic Feedback (Stealth double pulse confirmation)
        if (discreetVibration) {
            triggerDiscreetHaptic(context)
        }

        // 2. Dispatch SMS to designated contacts if permitted
        var smsCount = 0
        val preparedMessage = if (sosMessageTemplate.contains("%d")) {
            runCatching { String.format(sosMessageTemplate, batteryPct) }.getOrDefault(sosMessageTemplate)
        } else {
            "$sosMessageTemplate [Batt: $batteryPct% | $incidentId]"
        }

        contacts.filter { it.notifyBySms && it.phoneNumber.isNotBlank() }.forEach { contact ->
            val sent = dispatchEmergencySms(context, contact.phoneNumber, preparedMessage)
            if (sent) smsCount++
        }

        // 3. Start Video Recording if requested
        var recordingStarted = false
        if (startRecording) {
            try {
                val recordIntent = Intent(context, RecordingService::class.java).apply {
                    action = RecordingService.ACTION_START_RECORDING
                    putExtra(RecordingService.EXTRA_AUDIO_ENABLED, audioEnabled)
                    putExtra(RecordingService.EXTRA_FACING, cameraFacing)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(recordIntent)
                } else {
                    context.startService(recordIntent)
                }
                recordingStarted = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to launch recording service from emergency alert", e)
            }
        }

        // 4. State stays Idle to avoid locking user behind "I am safe" confirmation modal
        _alertState.value = EmergencyAlertState.Idle
        return incidentId
    }

    fun dismissAlert(context: Context) {
        val current = _alertState.value
        val incidentId = if (current is EmergencyAlertState.Triggered) current.incidentId else "MANUAL"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(ALERT_NOTIFICATION_ID)

        _alertState.value = EmergencyAlertState.Dismissed(
            incidentId = incidentId,
            dismissalTimestampMs = System.currentTimeMillis()
        )
    }

    fun resetToIdle() {
        _alertState.value = EmergencyAlertState.Idle
    }

    private fun dispatchEmergencySms(context: Context, phoneNumber: String, message: String): Boolean {
        return try {
            val uri = Uri.parse("smsto:${phoneNumber.trim()}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", message)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            Log.i(TAG, "Launched system SMS composer with emergency message for $phoneNumber")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not open system SMS composer for $phoneNumber", e)
            false
        }
    }

    fun triggerDiscreetStartHaptic(context: Context) {
        triggerDiscreetHaptic(context)
    }

    fun triggerDiscreetStopHaptic(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                val vibrator = vm?.defaultVibrator
                val timings = longArrayOf(0, 100, 80, 100)
                val amplitudes = intArrayOf(0, 200, 0, 200)
                val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
                vibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                val timings = longArrayOf(0, 100, 80, 100)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val effect = VibrationEffect.createWaveform(timings, -1)
                    vibrator?.vibrate(effect)
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(timings, -1)
                }
            }
        } catch (_: Exception) {}
    }

    private fun triggerDiscreetHaptic(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                val vibrator = vm?.defaultVibrator
                val timings = longArrayOf(0, 150, 100, 200, 100, 250)
                val amplitudes = intArrayOf(0, 180, 0, 220, 0, 255)
                val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
                vibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                val timings = longArrayOf(0, 150, 100, 200, 100, 250)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val effect = VibrationEffect.createWaveform(timings, -1)
                    vibrator?.vibrate(effect)
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(timings, -1)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Haptic vibration failed", e)
        }
    }

    private fun postEmergencyNotification(context: Context, incidentId: String, triggerSource: String) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createAlertNotificationChannel(notificationManager)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ALERT_NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_cyber)
            .setContentTitle("EMERGENCY ALERT ARMED • $incidentId")
            .setContentText("Emergency protocol engaged via $triggerSource. Tap to review or cancel.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .setAutoCancel(false)
            .setOngoing(true)
            .build()

        notificationManager.notify(ALERT_NOTIFICATION_ID, notif)
    }

    private fun createAlertNotificationChannel(notificationManager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Emergency Safety Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "High-priority notifications for emergency trigger activations"
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun getBatteryPercentage(context: Context): Int {
        val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, batteryFilter)
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100 / scale) else 100
    }
}
