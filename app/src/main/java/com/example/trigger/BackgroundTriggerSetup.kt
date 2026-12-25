package com.example.trigger

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.example.service.VolumeKeyAccessibilityService

/**
 * Helpers for the Settings screen to get background triggers working:
 * the volume-key AccessibilityService and the battery-optimization exemption.
 */
object BackgroundTriggerSetup {

    private const val TAG = "BackgroundTriggerSetup"

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context.packageName, VolumeKeyAccessibilityService::class.java.name)
        val enabled = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not read enabled accessibility services", e)
            null
        } ?: return false

        return enabled.split(':').any { entry ->
            val component = ComponentName.unflattenFromString(entry.trim())
            component != null && component == expected
        }
    }

    /**
     * Opens the on/off page of the volume-key service itself where the system supports it,
     * otherwise the Accessibility list.
     */
    fun openTriggerServiceToggle(context: Context) {
        val component = ComponentName(context.packageName, VolumeKeyAccessibilityService::class.java.name)
        val details = Intent(ACTION_ACCESSIBILITY_DETAILS_SETTINGS)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString())
        if (!startSettingsActivity(context, details)) openAccessibilitySettings(context)
    }

    private const val ACTION_ACCESSIBILITY_DETAILS_SETTINGS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        startSettingsActivity(context, intent)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return try {
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (e: RuntimeException) {
            false
        }
    }

    fun requestIgnoreBatteryOptimizations(context: Context) {
        if (isIgnoringBatteryOptimizations(context)) return
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        if (!startSettingsActivity(context, direct)) {
            startSettingsActivity(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun startSettingsActivity(context: Context, intent: Intent): Boolean {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No activity for ${intent.action}", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Not allowed to open ${intent.action}", e)
            false
        }
    }
}
