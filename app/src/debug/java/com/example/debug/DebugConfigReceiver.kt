package com.example.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.datastore.PreferencesRepository
import com.example.recording.RecordingSessionController
import com.example.trigger.HardwareTriggerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Debug builds only. Lets the emulator end-to-end test configure the trigger without UI.
 * Protected by android.permission.DUMP, which only the shell/system hold.
 */
class DebugConfigReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_CONFIGURE -> {
                        val repo = PreferencesRepository(app)
                        repo.setHardwareTriggerServiceEnabled(true)
                        repo.setRecordAudio(false)
                        repo.setHardwareSequenceTimeout(2000L)
                        HardwareTriggerController.configureDetector(repo.userSettingsFlow.first(), app)
                        Log.i(TAG, "Trigger configured for e2e")
                    }
                    ACTION_STOP -> {
                        RecordingSessionController.stopRecording(app, "e2e stop")
                        Log.i(TAG, "Stop requested")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Debug config failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "DebugConfigReceiver"
        const val ACTION_CONFIGURE = "com.example.debug.CONFIGURE"
        const val ACTION_STOP = "com.example.debug.STOP_RECORDING"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
