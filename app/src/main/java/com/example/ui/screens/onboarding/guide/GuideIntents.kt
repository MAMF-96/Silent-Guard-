package com.example.ui.screens.onboarding.guide

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import com.example.trigger.BackgroundTriggerSetup

private const val TAG = "PermissionGuide"

internal fun openGuideAppInfo(context: Context) {
    if (!context.tryStart(appInfoIntent(context))) {
        context.tryStart(Intent(Settings.ACTION_SETTINGS))
    }
}

internal fun openGuideAccessibility(context: Context) {
    if (!context.tryStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) {
        openGuideAppInfo(context)
    }
}

/** The system prompt does nothing once the exemption is granted, so show app info then. */
internal fun openGuideBattery(context: Context) {
    val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context))
    if (BackgroundTriggerSetup.isIgnoringBatteryOptimizations(context) || !context.tryStart(request)) {
        openGuideAppInfo(context)
    }
}

private fun appInfoIntent(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

private fun packageUri(context: Context): Uri = Uri.fromParts("package", context.packageName, null)

private fun Context.tryStart(intent: Intent): Boolean {
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "No activity for ${intent.action}", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "Not allowed to open ${intent.action}", e)
        false
    }
}
