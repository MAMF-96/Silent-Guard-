package com.example.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.R
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class QuickRecordTileService : TileService() {

    // Only lives while the tile is visible; children are cancelled in onStopListening
    // but the scope itself stays usable for the next onStartListening.
    private val listenScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    // Click work (start/stop) must survive the QS panel closing; cancelled in onDestroy.
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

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
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val isRecording = RecordingSessionController.isRecording
        if (isRecording) {
            // Stopping a recording from the lock screen requires unlocking the device first.
            if (isLocked) {
                unlockAndRun {
                    RecordingSessionController.stopRecording(applicationContext, "QS Tile Toggle")
                    updateTileState()
                }
                return
            }
            RecordingSessionController.stopRecording(applicationContext, "QS Tile Toggle")
        } else {
            serviceScope.launch {
                val prefsRepo = com.example.data.datastore.PreferencesRepository(applicationContext)
                val settings = prefsRepo.userSettingsFlow.first()
                RecordingSessionController.startRecording(
                    context = applicationContext,
                    audioEnabled = settings.recordAudio,
                    facing = settings.preferredLens
                )
                if (settings.discreetVibrationEnabled) {
                    try {
                        val vibrator = applicationContext.getSystemService(android.os.Vibrator::class.java)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            vibrator?.vibrate(android.os.VibrationEffect.createOneShot(120, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            vibrator?.vibrate(120)
                        }
                    } catch (_: Exception) {}
                }
                updateTileState()
            }
        }
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val isRecording = RecordingSessionController.isRecording

        if (isRecording) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = getString(R.string.tile_record_recording)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Tap to Stop"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.tile_record_label)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Silent Guard"
            }
        }
        tile.updateTile()
    }
}
