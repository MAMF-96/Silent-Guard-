package com.example.trigger

import android.os.SystemClock

sealed interface SequenceResult {
    data class Progress(val currentClicks: Int, val targetClicks: Int) : SequenceResult
    data object Triggered : SequenceResult
    data object IgnoredDebounce : SequenceResult
    data object InCooldown : SequenceResult
}

/**
 * Whitelisted volume-key tap sequence detector.
 *
 * Rules:
 * - Single key presses (volume adjustment) pass through uninterrupted.
 * - Gaps longer than [interTapTimeoutMs] or sequences longer than [sequenceWindowTimeoutMs]
 *   start over.
 * - Only evaluates once the buffer holds as many taps as the configured sequence.
 * - Validates strictly against the whitelist (UP-DOWN-UP, DOWN-UP-DOWN, UP-UP-DOWN, DOWN-DOWN-UP).
 *
 * Configuration fields are written from settings collectors and read on the key thread.
 */
class HardwareButtonSequenceDetector(
    @Volatile var sequenceType: HardwareSequenceType = HardwareSequenceType.DOWN_UP_DOWN,
    @Volatile var interTapTimeoutMs: Long = 700L,
    @Volatile var sequenceWindowTimeoutMs: Long = 1500L,
    @Volatile var cooldownMs: Long = 2000L
) {
    constructor(
        sequenceType: HardwareSequenceType,
        windowTimeoutMs: Long,
        cooldownMs: Long = 2000L
    ) : this(
        sequenceType = sequenceType,
        interTapTimeoutMs = 700L,
        sequenceWindowTimeoutMs = windowTimeoutMs,
        cooldownMs = cooldownMs
    )

    var windowTimeoutMs: Long
        get() = sequenceWindowTimeoutMs
        set(value) { sequenceWindowTimeoutMs = value }

    val requiredClicks: Int get() = sequenceType.steps.size

    private data class KeyClick(
        val step: HardwareKeyStep,
        val timestampMs: Long
    )

    private val clickBuffer = mutableListOf<KeyClick>()
    private var lastTriggerTimestamp: Long = 0L

    companion object {
        val WHITELIST_SEQUENCES: Set<List<HardwareKeyStep>> = setOf(
            listOf(HardwareKeyStep.UP, HardwareKeyStep.DOWN, HardwareKeyStep.UP),
            listOf(HardwareKeyStep.DOWN, HardwareKeyStep.UP, HardwareKeyStep.DOWN),
            listOf(HardwareKeyStep.UP, HardwareKeyStep.UP, HardwareKeyStep.DOWN),
            listOf(HardwareKeyStep.DOWN, HardwareKeyStep.DOWN, HardwareKeyStep.UP)
        )
    }

    @Synchronized
    fun onKeyPressed(
        step: HardwareKeyStep,
        currentTimeMs: Long = SystemClock.elapsedRealtime()
    ): SequenceResult {
        // 1. Cooldown check
        if (lastTriggerTimestamp > 0L && currentTimeMs - lastTriggerTimestamp < cooldownMs) {
            return SequenceResult.InCooldown
        }

        val required = requiredClicks

        // 2. Inter-tap interval check
        if (clickBuffer.isNotEmpty()) {
            val lastTapTime = clickBuffer.last().timestampMs
            if (currentTimeMs - lastTapTime > interTapTimeoutMs) {
                clickBuffer.clear()
            }
        }

        // 3. Total sequence elapsed time check
        if (clickBuffer.isNotEmpty()) {
            val firstTapTime = clickBuffer.first().timestampMs
            if (currentTimeMs - firstTapTime > sequenceWindowTimeoutMs) {
                clickBuffer.clear()
            }
        }

        // 4. Append tap
        clickBuffer.add(KeyClick(step, currentTimeMs))

        // 5. Evaluate only when the buffer holds exactly one full sequence
        if (clickBuffer.size == required) {
            val steps = clickBuffer.map { it.step }
            val firstTime = clickBuffer.first().timestampMs
            val lastTime = clickBuffer.last().timestampMs
            val totalSpan = lastTime - firstTime

            val isWhitelisted = WHITELIST_SEQUENCES.contains(steps)
            val matchesConfigured = (steps == sequenceType.steps)

            if (totalSpan <= sequenceWindowTimeoutMs && isWhitelisted && matchesConfigured) {
                lastTriggerTimestamp = currentTimeMs
                clickBuffer.clear()
                return SequenceResult.Triggered
            } else {
                // Not a match for configured sequence or not whitelisted -> slide window
                clickBuffer.removeAt(0)
                return SequenceResult.Progress(clickBuffer.size, required)
            }
        } else if (clickBuffer.size > required) {
            // Buffer safety reset
            clickBuffer.clear()
            return SequenceResult.Progress(0, required)
        }

        // Partial sequence: do not trigger
        return SequenceResult.Progress(clickBuffer.size, required)
    }

    @Synchronized
    fun reset() {
        clickBuffer.clear()
    }
}
