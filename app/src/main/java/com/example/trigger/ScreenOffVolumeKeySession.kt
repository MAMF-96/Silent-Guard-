package com.example.trigger

import android.content.Context
import android.media.AudioManager
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log
import com.example.data.datastore.PreferencesRepository
import kotlinx.coroutines.launch

/**
 * With the screen off, Android does not pass volume keys to accessibility services: they go
 * only to the active media session. While the screen is off and the trigger is armed this
 * holds a silent remote-volume session so those presses still reach the sequence detector.
 * It is released as soon as the screen turns on (the accessibility filter takes over), and
 * it stands aside while other audio is playing so the user's media volume keeps working.
 * No audio is played and no stream volume is changed.
 */
class ScreenOffVolumeKeySession(private val context: Context) {

    private var session: MediaSession? = null

    fun activate() {
        if (session != null) return
        val repo = PreferencesRepository(context)
        if (!repo.isHardwareTriggerEnabledFast()) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio?.isMusicActive == true) {
            Log.d(TAG, "Other audio is playing; screen-off key capture not armed")
            return
        }
        try {
            val provider = object : VolumeProvider(VOLUME_CONTROL_RELATIVE, MAX_VOLUME, MAX_VOLUME / 2) {
                override fun onAdjustVolume(direction: Int) {
                    // Each press arrives as +1/-1 on key down and 0 on release.
                    val step = when {
                        direction > 0 -> HardwareKeyStep.UP
                        direction < 0 -> HardwareKeyStep.DOWN
                        else -> return
                    }
                    val now = SystemClock.elapsedRealtime()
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
            val s = MediaSession(context, TAG)
            s.setPlaybackToRemote(provider)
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

    fun release() {
        val s = session ?: return
        session = null
        try {
            s.isActive = false
            s.release()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not release media session", e)
        }
        Log.d(TAG, "Screen-off key capture released")
    }

    private companion object {
        const val TAG = "ScreenOffKeys"
        const val MAX_VOLUME = 100
    }
}
