package com.example.service

import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.Bundle
import com.example.trigger.BackgroundTriggerSetup

/** Long-press on the "Volume shortcuts" tile: opens the service's switch, then closes. */
class TriggerTilePreferencesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            startActivity(BackgroundTriggerSetup.triggerServiceToggleIntent(this))
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
        finish()
    }
}
