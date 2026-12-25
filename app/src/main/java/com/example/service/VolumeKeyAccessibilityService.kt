package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.example.data.datastore.PreferencesRepository
import com.example.trigger.HardwareKeyStep
import com.example.trigger.HardwareTriggerController
import com.example.trigger.ProtectionStatus
import com.example.trigger.ScreenOffVolumeKeySession
import com.example.trigger.TriggerServiceStarter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The single, reliable source of hardware volume key presses while the app is in the
 * background or the screen is locked. Receives the real KeyEvent (one per press) through
 * key-event filtering, feeds the sequence detector on ACTION_UP, and always returns false so
 * the system still changes the volume normally. It never touches any stream volume.
 */
class VolumeKeyAccessibilityService : AccessibilityService() {

    private var preferencesRepository: PreferencesRepository? = null
    private var screenOffKeys: ScreenOffVolumeKeySession? = null

    /** Screen off: keys bypass accessibility, so a media session catches them instead. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> screenOffKeys?.activate()
                Intent.ACTION_SCREEN_ON -> screenOffKeys?.release()
            }
        }
    }
    private var screenReceiverRegistered = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        current = java.lang.ref.WeakReference(this)
        val repo = PreferencesRepository(applicationContext)
        preferencesRepository = repo
        HardwareTriggerController.setAccessibilityActive(true)
        try {
            HardwareTriggerController.ensureConfigured(applicationContext, repo)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not configure trigger detectors", e)
        }
        keyScope.launch { ProtectionStatus.refresh(applicationContext) }
        val offKeys = ScreenOffVolumeKeySession(applicationContext)
        screenOffKeys = offKeys
        try {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not watch screen state", e)
        }
        val power = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (power != null && !power.isInteractive) offKeys.activate()
        Log.i(TAG, "Volume key accessibility service connected")
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> HardwareKeyStep.UP
            KeyEvent.KEYCODE_VOLUME_DOWN -> HardwareKeyStep.DOWN
            else -> return false
        }
        Log.d(TAG, "Key ${event.keyCode} action=${event.action} repeat=${event.repeatCount}")
        if (event.action != KeyEvent.ACTION_UP || event.repeatCount != 0 || event.isCanceled) {
            return false
        }
        // A held key (volume ramp) is not a tap.
        if (event.eventTime - event.downTime > MAX_TAP_DURATION_MS) {
            return false
        }
        val repo = preferencesRepository ?: PreferencesRepository(applicationContext).also {
            preferencesRepository = it
        }
        // Event time on the detector's clock, so processing off this thread keeps tap spacing.
        val stepTimeMs = SystemClock.elapsedRealtime() - (SystemClock.uptimeMillis() - event.eventTime)
        val appContext = applicationContext
        keyScope.launch {
            try {
                if (repo.isHardwareTriggerEnabledFast()) {
                    val result = HardwareTriggerController.onHardwareKeyPressed(
                        context = appContext,
                        step = step,
                        preferencesRepository = repo,
                        currentTimeMs = stepTimeMs
                    )
                    Log.d(TAG, "Step $step -> $result")
                } else {
                    Log.d(TAG, "Step $step ignored: trigger disabled")
                }
            } catch (e: RuntimeException) {
                Log.e(TAG, "Failed processing volume key step", e)
            }
        }
        // Never consume: volume keys must keep working normally.
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not used: this service only filters key events.
    }

    override fun onInterrupt() {
        // Nothing to interrupt.
    }

    private fun stopScreenOffKeys() {
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Screen receiver was not registered", e)
            }
            screenReceiverRegistered = false
        }
        screenOffKeys?.release()
        screenOffKeys = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (current?.get() === this) current = null
        stopScreenOffKeys()
        HardwareTriggerController.setAccessibilityActive(false)
        val appContext = applicationContext
        keyScope.launch { ProtectionStatus.updateStatusNotification(appContext) }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        stopScreenOffKeys()
        HardwareTriggerController.setAccessibilityActive(false)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VolumeKeyA11yService"
        private const val MAX_TAP_DURATION_MS = 400L

        @Volatile
        private var current: java.lang.ref.WeakReference<VolumeKeyAccessibilityService>? = null

        /**
         * Turns this accessibility service off (as if switched off in Accessibility settings),
         * e.g. before using banking apps that refuse to run while it is on. Turning it back on
         * needs the user in Accessibility settings. Returns false if the service isn't running.
         */
        fun pause(): Boolean {
            val service = current?.get() ?: return false
            Log.i(TAG, "Volume key service turned off by the user")
            service.disableSelf()
            return true
        }

        /** Serial: key steps are processed one at a time, in arrival order, off the main thread. */
        private val keyScope = CoroutineScope(
            TriggerServiceStarter.scope.coroutineContext + Dispatchers.IO.limitedParallelism(1)
        )
    }
}
