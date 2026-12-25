package com.example.trigger

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.datastore.PreferencesRepository
import kotlinx.coroutines.launch

/**
 * With the screen off, Android does not pass volume keys to accessibility services: they go
 * only to the active media session. While the screen is off and the trigger is armed this
 * holds a silent local media session, so the system routes each press to the media stream,
 * and reads the press direction from the resulting volume change. The media volume is kept
 * off its limits (so every press changes it) and restored when the screen turns on.
 * It is not armed if other audio is already playing when the screen turns off, so the
 * user's media volume keeps working.
 * Nothing is ever played.
 */
class ScreenOffVolumeKeySession(private val context: Context) {

    private var session: MediaSession? = null
    private var receiverRegistered = false
    private var savedVolume: Int = -1

    /** Value of our own last setStreamVolume, so its change broadcast is not read as a press. */
    @Volatile
    private var selfSetValue: Int = -1
    private val repo = PreferencesRepository(context)

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.getIntExtra(EXTRA_STREAM_TYPE, -1) != AudioManager.STREAM_MUSIC) return
            val newValue = intent.getIntExtra(EXTRA_VALUE, -1)
            val prevValue = intent.getIntExtra(EXTRA_PREV_VALUE, -1)
            if (newValue < 0 || prevValue < 0 || newValue == prevValue) return
            if (newValue == selfSetValue) {
                selfSetValue = -1
                return
            }
            val step = if (newValue > prevValue) HardwareKeyStep.UP else HardwareKeyStep.DOWN
            val now = SystemClock.elapsedRealtime()
            keepOffLimits()
            TriggerServiceStarter.scope.launch {
                try {
                    val result = HardwareTriggerController.onHardwareKeyPressed(
                        context = context,
                        step = step,
                        preferencesRepository = repo,
                        currentTimeMs = now
                    )
                    Log.d(TAG, "Screen-off step $step -> $result")
                } catch (e: RuntimeException) {
                    Log.e(TAG, "Failed processing screen-off key step", e)
                }
            }
        }
    }

    private val audio: AudioManager?
        get() = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    fun activate() {
        if (session != null) return
        if (!repo.isHardwareTriggerEnabledFast()) return
        val am = audio ?: return
        if (am.isMusicActive) {
            Log.d(TAG, "Other audio is playing; screen-off key capture not armed")
            return
        }
        try {
            savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            keepOffLimits()
            ContextCompat.registerReceiver(
                context,
                volumeReceiver,
                IntentFilter(ACTION_VOLUME_CHANGED),
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true

            val s = MediaSession(context, TAG)
            s.setPlaybackToLocal(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
                    .build()
            )
            s.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
                    .build()
            )
            s.isActive = true
            session = s
            Log.d(TAG, "Screen-off key capture armed")
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not arm screen-off key capture", e)
            release()
        }
    }

    /** Every press must change the volume to be seen, so never sit at 0 or max. */
    private fun keepOffLimits() {
        val am = audio ?: return
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val target = when {
                max < 2 -> return
                current <= 0 -> 1
                current >= max -> max - 1
                else -> return
            }
            selfSetValue = target
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (e: RuntimeException) {
            selfSetValue = -1
            Log.w(TAG, "Could not adjust media volume", e)
        }
    }

    fun release() {
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(volumeReceiver)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Volume receiver was not registered", e)
            }
            receiverRegistered = false
        }
        val s = session
        session = null
        if (s != null) {
            try {
                s.isActive = false
                s.release()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not release media session", e)
            }
            Log.d(TAG, "Screen-off key capture released")
        }
        if (savedVolume >= 0) {
            try {
                audio?.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not restore media volume", e)
            }
            savedVolume = -1
        }
    }

    private companion object {
        const val TAG = "ScreenOffKeys"
        const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        const val EXTRA_PREV_VALUE = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
    }
}
