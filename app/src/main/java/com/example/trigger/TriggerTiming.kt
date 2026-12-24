package com.example.trigger

/** Maps the user's "detection timeout" setting onto the sequence detector's timing limits. */
object TriggerTiming {
    const val MIN_TIMEOUT_MS = 300L
    const val MAX_TIMEOUT_MS = 2000L
    const val DEFAULT_TIMEOUT_MS = 1000L
    private const val MIN_SEQUENCE_WINDOW_MS = 1500L

    /** Maximum gap allowed between two consecutive taps. */
    fun interTapTimeoutMs(settingMs: Long): Long = settingMs.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)

    /** Maximum span from first to last tap of a sequence with [steps] taps. */
    fun sequenceWindowMs(settingMs: Long, steps: Int): Long {
        val gaps = (steps - 1).coerceAtLeast(1)
        return maxOf(MIN_SEQUENCE_WINDOW_MS, interTapTimeoutMs(settingMs) * gaps)
    }
}
