package com.example.recording

import android.app.Notification
import android.app.Service
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import com.example.data.datastore.PreferencesRepository
import com.example.data.datastore.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

private const val TAG = "ServiceSupport"

/**
 * Calls startForeground() for a capture service that is about to stop without capturing, so that
 * a startForegroundService() request is still answered. [heldType] is a capture type whose
 * permission is granted (0 if none). Returns false if Android refused every option.
 */
internal fun Service.satisfyForegroundContract(
    notificationId: Int,
    notification: Notification,
    heldType: Int = 0
): Boolean {
    val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        listOfNotNull(
            heldType.takeIf { it != 0 },
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
        )
    } else {
        listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST)
    }
    for (type in types) {
        try {
            startForeground(notificationId, notification, type)
            return true
        } catch (e: RuntimeException) {
            Log.w(TAG, "startForeground refused for type $type", e)
        }
    }
    return false
}

/** Current settings, or the defaults when they cannot be read. */
internal suspend fun PreferencesRepository.settingsOrDefault(): UserSettings {
    return try {
        userSettingsFlow.first()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not read settings; using defaults", e)
        UserSettings()
    }
}
