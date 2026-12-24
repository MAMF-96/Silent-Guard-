package com.example.feedback

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log

/** Discreet vibration patterns that tell the user what a trigger actually did. */
object HapticFeedback {

    private const val TAG = "HapticFeedback"

    enum class Pattern(val timings: LongArray, val amplitudes: IntArray) {
        /** Capture confirmed running: three rising pulses. */
        STARTED(longArrayOf(0, 150, 100, 200, 100, 250), intArrayOf(0, 180, 0, 220, 0, 255)),

        /** Capture stopped: two short pulses. */
        STOPPED(longArrayOf(0, 100, 80, 100), intArrayOf(0, 200, 0, 200)),

        /** Waiting for a tap on the fallback notification: one long, soft pulse. */
        DEFERRED(longArrayOf(0, 600), intArrayOf(0, 120)),

        /** Nothing is recording: five fast, strong pulses. */
        FAILED(longArrayOf(0, 60, 60, 60, 60, 60, 60, 60, 60, 60), intArrayOf(0, 255, 0, 255, 0, 255, 0, 255, 0, 255))
    }

    fun vibrate(context: Context, pattern: Pattern) {
        try {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager ?: return
            val vibrator = vm.defaultVibrator
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(VibrationEffect.createWaveform(pattern.timings, pattern.amplitudes, -1))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Vibration failed", e)
        }
    }
}
