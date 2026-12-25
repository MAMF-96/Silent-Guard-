package com.example.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.datastore.PreferencesRepository
import com.example.recording.RecordingSessionController
import com.example.trigger.HardwareKeyStep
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
                    ACTION_SIMULATE -> {
                        // Feeds the default video sequence straight into the detector, so the
                        // start path can be checked independently of key delivery.
                        val repo = PreferencesRepository(app)
                        var t = android.os.SystemClock.elapsedRealtime()
                        for (step in listOf(HardwareKeyStep.DOWN, HardwareKeyStep.UP, HardwareKeyStep.DOWN)) {
                            val r = HardwareTriggerController.onHardwareKeyPressed(app, step, repo, t)
                            Log.i(TAG, "Simulated $step -> $r")
                            t += 300L
                        }
                    }
                    ACTION_SWITCH_ICON -> {
                        val repo = PreferencesRepository(app)
                        val r = com.example.stealth.IconSwitchManager(app, repo).switchAlias(
                            com.example.stealth.LauncherAlias.CALCULATOR,
                            com.example.stealth.IconPack.SAMSUNG
                        )
                        Log.i(TAG, "Icon switch -> $r")
                    }
                    ACTION_PUBLISH_ICON -> {
                        Log.i(TAG, "Publishing icon change (process will end)")
                        com.example.stealth.IconSwitchManager.commitPendingLauncherRefresh(app, captureRunning = false)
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
        const val ACTION_SIMULATE = "com.example.debug.SIMULATE_SEQUENCE"
        const val ACTION_SWITCH_ICON = "com.example.debug.SWITCH_ICON"
        const val ACTION_PUBLISH_ICON = "com.example.debug.PUBLISH_ICON"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
