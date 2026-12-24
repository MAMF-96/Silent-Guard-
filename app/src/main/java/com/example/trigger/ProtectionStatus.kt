package com.example.trigger

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.datastore.PreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What is (and is not) actually armed right now. */
data class ProtectionState(
    val triggerEnabled: Boolean = false,
    val accessibilityBound: Boolean = false,
    val shakeEnabled: Boolean = false,
    val shakeServiceRunning: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val cameraPermission: Boolean = false,
    val micPermission: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val lastFailure: String? = null,
    /** The volume-key accessibility service is switched on in system settings. */
    val accessibilityEnabled: Boolean = false
) {
    /** Blocking problems: while any exists a trigger may silently do nothing. */
    val problems: List<String>
        get() = buildList {
            if (!triggerEnabled) {
                add("Background trigger is turned off")
                return@buildList
            }
            if (!accessibilityEnabled) {
                add("Volume-key accessibility service is not enabled")
            } else if (!accessibilityBound) {
                add("Volume-key accessibility service is enabled but not running")
            }
            if (shakeEnabled && !shakeServiceRunning) add("Shake detection is not running")
            if (!cameraPermission) add("Camera permission is missing")
            if (!micPermission) add("Microphone permission is missing")
            if (!notificationsEnabled) {
                add("Notifications are off: failed starts and tap-to-start prompts cannot be shown")
            }
        }

    /** Non-blocking issues worth showing. */
    val warnings: List<String>
        get() = buildList {
            if (triggerEnabled && !batteryOptimizationIgnored) {
                add("Battery optimization may stop background triggers")
            }
            lastFailure?.let { add("Last trigger failed: $it") }
        }

    val isFullyArmed: Boolean
        get() = triggerEnabled && problems.isEmpty()
}

object ProtectionStatus {

    private const val TAG = "ProtectionStatus"
    const val STATUS_CHANNEL_ID = "protection_status_v1"
    private const val STATUS_NOTIFICATION_ID = 9250

    private val _state = MutableStateFlow(ProtectionState())
    val state: StateFlow<ProtectionState> = _state.asStateFlow()

    /** Re-reads settings, permissions and system state. Cheap; call on resume and after changes. */
    fun refresh(context: Context) {
        val appContext = context.applicationContext
        val triggerEnabled = try {
            PreferencesRepository(appContext).isHardwareTriggerEnabledFast()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not read trigger setting", e)
            false
        }
        val notificationsEnabled = try {
            NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        } catch (e: RuntimeException) {
            false
        }
        _state.update { current ->
            current.copy(
                triggerEnabled = triggerEnabled,
                accessibilityEnabled = BackgroundTriggerSetup.isAccessibilityServiceEnabled(appContext),
                shakeEnabled = TriggerConfigCache.isShakeEnabled(appContext),
                notificationsEnabled = notificationsEnabled,
                cameraPermission = granted(appContext, Manifest.permission.CAMERA),
                micPermission = granted(appContext, Manifest.permission.RECORD_AUDIO),
                batteryOptimizationIgnored = BackgroundTriggerSetup.isIgnoringBatteryOptimizations(appContext)
            )
        }
        if (_state.value.isFullyArmed || !triggerEnabled) {
            cancelStatusNotification(appContext)
        }
    }

    fun setAccessibilityBound(bound: Boolean) {
        _state.update { it.copy(accessibilityBound = bound) }
    }

    fun setShakeServiceRunning(running: Boolean) {
        _state.update { it.copy(shakeServiceRunning = running) }
    }

    /** Records the latest trigger failure; null clears it after a confirmed start. */
    fun reportFailure(message: String?) {
        _state.update { it.copy(lastFailure = message) }
    }

    /**
     * Refreshes, then shows a low-priority "needs attention" notification if the trigger is
     * enabled but not fully armed (for example after a reboot). Clears it otherwise.
     */
    fun updateStatusNotification(context: Context) {
        val appContext = context.applicationContext
        refresh(appContext)
        val current = _state.value
        if (!current.triggerEnabled || current.isFullyArmed) {
            cancelStatusNotification(appContext)
            return
        }
        try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (!nm.areNotificationsEnabled()) return
            nm.createNotificationChannel(
                NotificationChannel(
                    STATUS_CHANNEL_ID,
                    appContext.getString(R.string.protection_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = appContext.getString(R.string.protection_channel_desc)
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
            )
            val tap = PendingIntent.getActivity(
                appContext,
                STATUS_NOTIFICATION_ID,
                Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(appContext, STATUS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_transparent)
                .setContentTitle(appContext.getString(R.string.protection_notif_title))
                .setContentText(appContext.getString(R.string.protection_notif_text))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setOnlyAlertOnce(true)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            nm.notify(STATUS_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; status notification skipped", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Status notification failed", e)
        }
    }

    private fun cancelStatusNotification(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(STATUS_NOTIFICATION_ID)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not cancel status notification", e)
        }
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
