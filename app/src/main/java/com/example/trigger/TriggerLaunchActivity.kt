package com.example.trigger

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Invisible, non-exported activity used to start camera/microphone foreground services
 * while the app is "visible" (required for while-in-use camera/mic access and for
 * startForegroundService() on Android 12+). It starts the service in onResume and finishes.
 */
class TriggerLaunchActivity : Activity() {

    private var handled = false

    private val finishHandler = Handler(Looper.getMainLooper())
    private val finishRunnable = Runnable { if (!isFinishing) finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // With the screen off or locked an activity is never resumed, so the capture could
        // not start. Show over the keyguard and turn the screen on just long enough to start.
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        handled = savedInstanceState?.getBoolean(STATE_HANDLED, false) ?: false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handled = false
    }

    override fun onResume() {
        super.onResume()
        if (!handled) {
            handled = true
            handleRequest()
            // Stay visible briefly: camera/mic access is granted only while the app is
            // visible when the service reaches startForeground().
            finishHandler.postDelayed(finishRunnable, VISIBLE_HOLD_MS)
        } else {
            finish()
        }
    }

    override fun onDestroy() {
        finishHandler.removeCallbacks(finishRunnable)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_HANDLED, handled)
    }

    private fun handleRequest() {
        TriggerServiceStarter.cancelFallbackNotification(applicationContext)
        val fromNotification = intent?.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false) ?: false
        // An explicit request (notification or tile tap) wins over a stale background one.
        val explicit = if (fromNotification) requestFromIntent(intent) else null
        val request = if (explicit != null) {
            TriggerServiceStarter.discardPendingRequest(explicit.target)
            explicit
        } else {
            TriggerServiceStarter.consumePendingRequest()
        }
        if (request == null) {
            Log.d(TAG, "No pending trigger request; nothing to start")
            return
        }
        Log.i(TAG, "Starting ${request.target} from visible launch activity (${request.reason})")
        TriggerServiceStarter.runFromVisibleActivity(applicationContext, request)
    }

    companion object {
        private const val TAG = "TriggerLaunchActivity"
        private const val STATE_HANDLED = "state_handled"
        private const val VISIBLE_HOLD_MS = 1500L
        private const val EXTRA_TARGET = "com.example.trigger.extra.TARGET"
        private const val EXTRA_AUDIO_ENABLED = "com.example.trigger.extra.AUDIO_ENABLED"
        private const val EXTRA_FACING = "com.example.trigger.extra.FACING"
        private const val EXTRA_REASON = "com.example.trigger.extra.REASON"
        private const val EXTRA_FROM_NOTIFICATION = "com.example.trigger.extra.FROM_NOTIFICATION"

        fun directIntent(context: Context, request: TriggerStartRequest): Intent =
            baseIntent(context, request).apply {
                putExtra(EXTRA_FROM_NOTIFICATION, false)
            }

        fun notificationIntent(context: Context, request: TriggerStartRequest): Intent =
            baseIntent(context, request).apply {
                putExtra(EXTRA_FROM_NOTIFICATION, true)
            }

        private fun baseIntent(context: Context, request: TriggerStartRequest): Intent =
            Intent(context, TriggerLaunchActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        Intent.FLAG_ACTIVITY_NO_HISTORY
                )
                putExtra(EXTRA_TARGET, request.target.name)
                putExtra(EXTRA_AUDIO_ENABLED, request.audioEnabled)
                putExtra(EXTRA_FACING, request.facing)
                putExtra(EXTRA_REASON, request.reason)
            }

        private fun requestFromIntent(intent: Intent?): TriggerStartRequest? {
            if (intent == null) return null
            val target = intent.getStringExtra(EXTRA_TARGET)
                ?.let { name -> TriggerTarget.entries.firstOrNull { it.name == name } }
                ?: return null
            return TriggerStartRequest(
                target = target,
                audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, true),
                facing = intent.getStringExtra(EXTRA_FACING) ?: "BACK",
                reason = intent.getStringExtra(EXTRA_REASON) ?: "Notification tap"
            )
        }
    }
}
