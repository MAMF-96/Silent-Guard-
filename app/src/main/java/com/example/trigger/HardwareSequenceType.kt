package com.example.trigger

enum class HardwareKeyStep(val label: String) {
    UP("UP"),
    DOWN("Down")
}

/**
 * Strict 4 Tap Combinations for hardware triggers (Power key strictly removed):
 * - Down - UP - Down
 * - UP - Down - UP
 * - UP - UP - Down
 * - DOWN - DOWN - UP
 */
enum class HardwareSequenceType(
    val displayName: String,
    val description: String,
    val steps: List<HardwareKeyStep>
) {
    DOWN_UP_DOWN(
        displayName = "Down - UP - Down",
        description = "Tap Volume Down, then Volume Up, then Volume Down",
        steps = listOf(HardwareKeyStep.DOWN, HardwareKeyStep.UP, HardwareKeyStep.DOWN)
    ),
    UP_DOWN_UP(
        displayName = "UP - Down - UP",
        description = "Tap Volume Up, then Volume Down, then Volume Up",
        steps = listOf(HardwareKeyStep.UP, HardwareKeyStep.DOWN, HardwareKeyStep.UP)
    ),
    UP_UP_DOWN(
        displayName = "UP - UP - Down",
        description = "Tap Volume Up, then Volume Up, then Volume Down",
        steps = listOf(HardwareKeyStep.UP, HardwareKeyStep.UP, HardwareKeyStep.DOWN)
    ),
    DOWN_DOWN_UP(
        displayName = "DOWN - DOWN - UP",
        description = "Tap Volume Down, then Volume Down, then Volume Up",
        steps = listOf(HardwareKeyStep.DOWN, HardwareKeyStep.DOWN, HardwareKeyStep.UP)
    );

    val defaultClicks: Int get() = steps.size
}
