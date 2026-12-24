package com.example.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.example.R
import com.example.data.datastore.PreferencesRepository
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.trigger.CaptureStartFeedback
import com.example.trigger.TriggerLaunchActivity
import com.example.trigger.TriggerServiceStarter
import com.example.trigger.TriggerStartOutcome
import com.example.trigger.TriggerStartRequest
import com.example.trigger.TriggerTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class QuickRecordTileService : TileService() {

    // Only lives while the tile is visible; children are cancelled in onStopListening.
    private val listenScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()

        listenScope.launch {
            RecordingSessionController.recordingState.collect {
                updateTileState()
            }
        }
    }

    override fun onStopListening() {
        listenScope.coroutineContext.cancelChildren()
        super.onStopListening()
    }

    override fun onDestroy() {
        listenScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isRecordingOrStarting()) {
            // Stopping always needs an unlocked device.
            if (isLocked) {
                unlockAndRun {
                    RecordingSessionController.stopRecording(applicationContext, "QS Tile Toggle")
                    updateTileState()
                }
            } else {
                RecordingSessionController.stopRecording(applicationContext, "QS Tile Toggle")
            }
            updateTileState()
            return
        }

        val appContext = applicationContext
        // Trigger scope so the work survives the panel closing; main thread for the tile calls.
        TriggerServiceStarter.scope.launch(Dispatchers.Main) {
            val settings = PreferencesRepository(appContext).userSettingsFlow.first()
            if (RecordingSessionController.recordingState.value is RecordingState.Error) {
                RecordingSessionController.resetToIdle()
            }
            val request = TriggerStartRequest(
                target = TriggerTarget.VIDEO,
                audioEnabled = settings.recordAudio,
                facing = settings.preferredLens,
                reason = "Quick Settings tile"
            )
            CaptureStartFeedback.startAndConfirm(
                context = appContext,
                target = TriggerTarget.VIDEO,
                audioEnabled = settings.recordAudio,
                vibrate = settings.discreetVibrationEnabled
            ) {
                launchVisibleStart(request)
            }
        }
    }

    /**
     * Camera/mic foreground services need a visible activity to start from, so the tile opens
     * the invisible hand-off activity (allowed over the lock screen), which starts the service.
     */
    private fun launchVisibleStart(request: TriggerStartRequest): TriggerStartOutcome? {
        val intent = TriggerLaunchActivity.notificationIntent(applicationContext, request)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    applicationContext,
                    TILE_REQUEST_CODE,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                startLegacyActivityAndCollapse(intent)
            }
            null
        } catch (e: RuntimeException) {
            Log.w(TAG, "Tile could not open the hand-off activity; trying the background starter", e)
            TriggerServiceStarter.start(applicationContext, request)
        }
    }

    // Only used below API 34, where the PendingIntent overload does not exist.
    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startLegacyActivityAndCollapse(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun isRecordingOrStarting(): Boolean {
        val state = RecordingSessionController.recordingState.value
        return state is RecordingState.Active || state is RecordingState.Starting
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        if (isRecordingOrStarting()) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = getString(R.string.tile_record_recording)
            tile.subtitle = getString(R.string.tile_subtitle_active)
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.tile_record_label)
            tile.subtitle = null
        }
        tile.updateTile()
    }

    private companion object {
        const val TAG = "QuickRecordTile"
        const val TILE_REQUEST_CODE = 9260
    }
}
