package com.example.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.example.R
import com.example.trigger.BackgroundTriggerSetup

/**
 * Quick Settings switch for the volume-key accessibility service. Some apps (banking apps in
 * particular) refuse to run while an accessibility service from outside the Play Store is on:
 * tap to turn it off before using them, tap again to jump to its switch and turn it back on.
 * Turning it off needs the phone unlocked, so it can't be disarmed from the lock screen.
 */
class TriggerPauseTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (BackgroundTriggerSetup.isAccessibilityServiceEnabled(this)) {
            if (isLocked) unlockAndRun { turnOff() } else turnOff()
        } else {
            openToggle()
        }
    }

    private fun turnOff() {
        if (!VolumeKeyAccessibilityService.pause()) {
            // Enabled in settings but not bound right now: let the user switch it off there.
            openToggle()
            return
        }
        qsTile?.let { tile ->
            tile.state = Tile.STATE_INACTIVE
            setSubtitle(tile, false)
            tile.updateTile()
        }
    }

    private fun openToggle() {
        val component = ComponentName(packageName, VolumeKeyAccessibilityService::class.java.name)
        val intent = Intent(ACTION_ACCESSIBILITY_DETAILS_SETTINGS)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val target = if (intent.resolveActivity(packageManager) != null) {
            intent
        } else {
            Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    REQUEST_TOGGLE,
                    target,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                startLegacyActivityAndCollapse(target)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not open accessibility settings", e)
        }
    }

    // Only used below API 34, where the PendingIntent overload does not exist.
    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startLegacyActivityAndCollapse(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val on = BackgroundTriggerSetup.isAccessibilityServiceEnabled(this)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        setSubtitle(tile, on)
        tile.updateTile()
    }

    private fun setSubtitle(tile: Tile, on: Boolean) {
        tile.subtitle = getString(if (on) R.string.tile_pause_on else R.string.tile_pause_off)
    }

    private companion object {
        const val TAG = "TriggerPauseTile"
        const val REQUEST_TOGGLE = 7302
        const val ACTION_ACCESSIBILITY_DETAILS_SETTINGS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
    }
}
