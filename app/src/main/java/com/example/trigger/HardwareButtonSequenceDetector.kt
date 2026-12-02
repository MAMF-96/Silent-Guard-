package com.example.trigger

import android.os.SystemClock

enum class VolumeKeyDirection {
    UP,
    DOWN
}

sealed interface SequenceResult {
    data class Progress(val currentClicks: Int, val targetClicks: Int) : SequenceResult
    data object Triggered : SequenceResult
    data object IgnoredDebounce : SequenceResult
    data object InCooldown : SequenceResult
}

/**
 * Strict 3-Key Whitelist Tap Sequence Detector.
 *
 * Rules:
 * - Single key presses (volume adjustment) pass through uninterrupted.
 * - Tap duration (<400ms) on ACTION_UP. If held longer, buffer clears.
 * - Inter-tap gap max 700ms, total sequence time max 1500ms.
 * - Only evaluates when buffer length == 3.
 * - Validates strictly against whitelist (UP-DOWN-UP, DOWN-UP-DOWN, UP-UP-DOWN, DOWN-DOWN-UP).
 */
class HardwareButtonSequenceDetector(
    var sequenceType: HardwareSequenceType = HardwareSequenceType.DOWN_UP_DOWN,
    var interTapTimeoutMs: Long = 700L,
    var sequenceWindowTimeoutMs: Long = 1500L,
    var cooldownMs: Long = 2000L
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

    val requiredClicks: Int get() = 3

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

        // 2. Inter-tap interval check (> 700ms -> reset buffer)
        if (clickBuffer.isNotEmpty()) {
            val lastTapTime = clickBuffer.last().timestampMs
            if (currentTimeMs - lastTapTime > interTapTimeoutMs) {
                clickBuffer.clear()
            }
        }

        // 3. Total sequence elapsed time check (> 1500ms -> purge expired)
        if (clickBuffer.isNotEmpty()) {
            val firstTapTime = clickBuffer.first().timestampMs
            if (currentTimeMs - firstTapTime > sequenceWindowTimeoutMs) {
                clickBuffer.clear()
            }
        }

        // 4. Append tap
        clickBuffer.add(KeyClick(step, currentTimeMs))

        // 5. Evaluate ONLY when buffer length reaches EXACTLY 3
        if (clickBuffer.size == 3) {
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
                return SequenceResult.Progress(clickBuffer.size, 3)
            }
        } else if (clickBuffer.size > 3) {
            // Buffer safety reset
            clickBuffer.clear()
            return SequenceResult.Progress(0, 3)
        }

        // Buffer length 1 or 2: do not trigger
        return SequenceResult.Progress(clickBuffer.size, 3)
    }

    @Synchronized
    fun reset() {
        clickBuffer.clear()
    }
}
