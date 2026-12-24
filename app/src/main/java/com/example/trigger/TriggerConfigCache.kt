package com.example.trigger

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.datastore.UserSettings

/**
 * Synchronous mirror of the trigger-related settings, so a key press or shake that arrives
 * before the first DataStore emission (cold start, boot) still uses the user's configuration.
 */
internal object TriggerConfigCache {

    private const val TAG = "TriggerConfigCache"
    private const val PREFS = "trigger_config_cache"

    private const val KEY_VIDEO_SEQUENCE = "video_sequence"
    private const val KEY_PHOTO_SEQUENCE = "photo_sequence"
    private const val KEY_AUDIO_SEQUENCE = "audio_sequence"
    private const val KEY_PHOTOS_ENABLED = "photos_enabled"
    private const val KEY_AUDIO_ENABLED = "audio_enabled"
    private const val KEY_VIDEO_TIMEOUT = "video_timeout_ms"
    private const val KEY_PHOTO_TIMEOUT = "photo_timeout_ms"
    private const val KEY_SHAKE_ENABLED = "shake_enabled"
    private const val KEY_SHAKE_GFORCE = "shake_gforce"

    data class Snapshot(
        val videoSequence: HardwareSequenceType,
        val photoSequence: HardwareSequenceType,
        val audioSequence: HardwareSequenceType,
        val photosEnabled: Boolean,
        val audioEnabled: Boolean,
        val videoTimeoutMs: Long,
        val photoTimeoutMs: Long,
        val shakeEnabled: Boolean,
        val shakeGForce: Float
    )

    private fun prefs(context: Context): SharedPreferences? = try {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    } catch (e: RuntimeException) {
        Log.w(TAG, "Trigger config cache unavailable", e)
        null
    }

    fun write(context: Context, settings: UserSettings) {
        val sp = prefs(context) ?: return
        val current = read(context)
        val next = Snapshot(
            videoSequence = settings.hardwareSequenceType,
            photoSequence = settings.photoSequenceType,
            audioSequence = settings.audioSequenceType,
            photosEnabled = settings.emergencyPhotosEnabled,
            audioEnabled = settings.emergencyAudioEnabled,
            videoTimeoutMs = settings.hardwareSequenceTimeoutMs,
            photoTimeoutMs = settings.photoSequenceTimeoutMs,
            shakeEnabled = settings.shakeTriggerEnabled,
            shakeGForce = settings.shakeSensitivityGForce
        )
        if (current == next) return
        sp.edit()
            .putString(KEY_VIDEO_SEQUENCE, next.videoSequence.name)
            .putString(KEY_PHOTO_SEQUENCE, next.photoSequence.name)
            .putString(KEY_AUDIO_SEQUENCE, next.audioSequence.name)
            .putBoolean(KEY_PHOTOS_ENABLED, next.photosEnabled)
            .putBoolean(KEY_AUDIO_ENABLED, next.audioEnabled)
            .putLong(KEY_VIDEO_TIMEOUT, next.videoTimeoutMs)
            .putLong(KEY_PHOTO_TIMEOUT, next.photoTimeoutMs)
            .putBoolean(KEY_SHAKE_ENABLED, next.shakeEnabled)
            .putFloat(KEY_SHAKE_GFORCE, next.shakeGForce)
            .apply()
    }

    /** Returns null when nothing has been cached yet (first run). */
    fun read(context: Context): Snapshot? {
        val sp = prefs(context) ?: return null
        if (!sp.contains(KEY_VIDEO_SEQUENCE)) return null
        return try {
            Snapshot(
                videoSequence = sequenceOf(sp.getString(KEY_VIDEO_SEQUENCE, null), HardwareSequenceType.DOWN_UP_DOWN),
                photoSequence = sequenceOf(sp.getString(KEY_PHOTO_SEQUENCE, null), HardwareSequenceType.UP_DOWN_UP),
                audioSequence = sequenceOf(sp.getString(KEY_AUDIO_SEQUENCE, null), HardwareSequenceType.UP_UP_DOWN),
                photosEnabled = sp.getBoolean(KEY_PHOTOS_ENABLED, false),
                audioEnabled = sp.getBoolean(KEY_AUDIO_ENABLED, true),
                videoTimeoutMs = sp.getLong(KEY_VIDEO_TIMEOUT, TriggerTiming.DEFAULT_TIMEOUT_MS),
                photoTimeoutMs = sp.getLong(KEY_PHOTO_TIMEOUT, TriggerTiming.DEFAULT_TIMEOUT_MS),
                shakeEnabled = sp.getBoolean(KEY_SHAKE_ENABLED, false),
                shakeGForce = sp.getFloat(KEY_SHAKE_GFORCE, 2.7f)
            )
        } catch (e: ClassCastException) {
            Log.w(TAG, "Trigger config cache corrupt; ignoring", e)
            null
        }
    }

    fun isShakeEnabled(context: Context): Boolean = read(context)?.shakeEnabled ?: false

    private fun sequenceOf(name: String?, fallback: HardwareSequenceType): HardwareSequenceType =
        HardwareSequenceType.entries.firstOrNull { it.name == name } ?: fallback
}
