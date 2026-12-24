package com.example.trigger

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/** High-priority "nothing is recording" alerts for trigger starts that did not succeed. */
object CaptureAlerts {

    private const val TAG = "CaptureAlerts"
    const val CHANNEL_ID = "capture_alerts_v1"
    private const val NOTIFICATION_ID_BASE = 9240

    private fun notificationId(target: TriggerTarget): Int = NOTIFICATION_ID_BASE + target.ordinal

    fun notifyCaptureFailed(context: Context, target: TriggerTarget, reason: String) {
        val appContext = context.applicationContext
        ProtectionStatus.reportFailure(reason)
        try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (!nm.areNotificationsEnabled()) {
                Log.w(TAG, "Notifications are off; capture failure for $target not shown")
                return
            }
            ensureChannel(appContext, nm)

            val openIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val tap = PendingIntent.getActivity(
                appContext,
                notificationId(target),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Lock screen only sees a neutral line; details need an unlocked device.
            val publicVersion = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_transparent)
                .setContentTitle(appContext.getString(R.string.capture_failed_public_title))
                .build()

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_transparent)
                .setContentTitle(appContext.getString(R.string.capture_failed_title))
                .setContentText(reason)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            nm.notify(notificationId(target), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; capture failure not shown", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Capture failure notification failed", e)
        }
    }

    fun clearCaptureFailed(context: Context, target: TriggerTarget) {
        try {
            val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(notificationId(target))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not clear capture failure notification", e)
        }
    }

    private fun ensureChannel(context: Context, nm: NotificationManager) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.capture_failed_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.capture_failed_channel_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        nm.createNotificationChannel(channel)
    }
}
