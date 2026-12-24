package com.example.receiver

import android.app.ForegroundServiceStartNotAllowedException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.datastore.PreferencesRepository
import com.example.service.HardwareTriggerService
import com.example.trigger.HardwareTriggerController
import com.example.trigger.ProtectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.i(TAG, "Device booted or package replaced: checking trigger status")
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val appContext = context.applicationContext
                    val repository = PreferencesRepository(appContext)
                    val isEnabledFast = repository.isHardwareTriggerEnabledFast()
                    val settings = repository.userSettingsFlow.first()
                    // Refreshes the detector config cache before anything reads it.
                    HardwareTriggerController.configureDetector(settings, appContext)
                    if (settings.startAtBootEnabled && settings.hardwareTriggerServiceEnabled && isEnabledFast) {
                        // Only hosts shake detection; start() is a no-op when shake is off.
                        // FOREGROUND_SERVICE_TYPE_SPECIAL_USE may start from BOOT_COMPLETED.
                        startTriggerServiceSafely(appContext)
                    } else {
                        Log.i(TAG, "Boot trigger skipped: hardware trigger disabled in preferences")
                    }
                    // Give the accessibility service a moment to bind, then tell the user if
                    // the trigger is enabled but not armed.
                    delay(STATUS_CHECK_DELAY_MS)
                    ProtectionStatus.updateStatusNotification(appContext)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start hardware trigger on boot", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun startTriggerServiceSafely(context: Context) {
        try {
            HardwareTriggerService.start(context)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Foreground start not allowed at boot", e)
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing permission for trigger service at boot", e)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Trigger service start failed at boot", e)
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
        private const val STATUS_CHECK_DELAY_MS = 4_000L
    }
}
