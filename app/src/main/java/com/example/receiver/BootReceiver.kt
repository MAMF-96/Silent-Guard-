package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.datastore.PreferencesRepository
import com.example.service.HardwareTriggerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.i(TAG, "Device booted or package replaced: checking Silent Guard hardware trigger service status")
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repository = PreferencesRepository(context.applicationContext)
                    val isEnabledFast = repository.isHardwareTriggerEnabledFast()
                    val settings = repository.userSettingsFlow.first()
                    if (settings.startAtBootEnabled && settings.hardwareTriggerServiceEnabled && isEnabledFast) {
                        Log.i(TAG, "Auto-starting HardwareTriggerService on boot")
                        HardwareTriggerService.start(context.applicationContext)
                    } else {
                        Log.i(TAG, "Boot trigger skipped: hardware trigger disabled in preferences")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start hardware trigger on boot", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}
