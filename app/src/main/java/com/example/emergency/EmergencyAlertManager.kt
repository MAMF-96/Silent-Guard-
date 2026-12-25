package com.example.emergency

import android.content.Context
import com.example.feedback.HapticFeedback

/** Haptic cues for emergency capture start and stop, delegating to [HapticFeedback]. */
object EmergencyAlertManager {

    fun triggerDiscreetStartHaptic(context: Context) {
        HapticFeedback.vibrate(context, HapticFeedback.Pattern.STARTED)
    }

    fun triggerDiscreetStopHaptic(context: Context) {
        HapticFeedback.vibrate(context, HapticFeedback.Pattern.STOPPED)
    }
}
