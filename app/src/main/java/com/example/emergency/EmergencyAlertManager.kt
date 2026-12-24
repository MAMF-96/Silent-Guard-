package com.example.emergency

import android.content.Context
import com.example.feedback.HapticFeedback

/** Kept for existing callers; delegates to [HapticFeedback]. */
object EmergencyAlertManager {

    fun triggerDiscreetStartHaptic(context: Context) {
        HapticFeedback.vibrate(context, HapticFeedback.Pattern.STARTED)
    }

    fun triggerDiscreetStopHaptic(context: Context) {
        HapticFeedback.vibrate(context, HapticFeedback.Pattern.STOPPED)
    }
}
