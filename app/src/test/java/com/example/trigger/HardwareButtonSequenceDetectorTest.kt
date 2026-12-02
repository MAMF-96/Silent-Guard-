package com.example.trigger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareButtonSequenceDetectorTest {

    @Test
    fun `down up down sequence triggers successfully`() {
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            windowTimeoutMs = 1500L,
            cooldownMs = 3000L
        )

        val res1 = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        assertTrue(res1 is SequenceResult.Progress)
        assertEquals(1, (res1 as SequenceResult.Progress).currentClicks)

        val res2 = detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1200L)
        assertTrue(res2 is SequenceResult.Progress)
        assertEquals(2, (res2 as SequenceResult.Progress).currentClicks)

        val res3 = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1400L)
        assertEquals(SequenceResult.Triggered, res3)
    }

    @Test
    fun `wrong key step does not trigger down up down sequence`() {
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            windowTimeoutMs = 1500L
        )

        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1200L)
        val res3 = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1400L)

        assertTrue(res3 is SequenceResult.Progress)
    }

    @Test
    fun `stale clicks outside window are discarded`() {
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            windowTimeoutMs = 1000L
        )

        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1200L)

        // Stale gap: 1600ms later (> windowTimeoutMs)
        val res3 = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 2800L)
        assertTrue(res3 is SequenceResult.Progress)
        assertEquals(1, (res3 as SequenceResult.Progress).currentClicks)
    }

    @Test
    fun `cooldown prevents immediate re-trigger`() {
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            windowTimeoutMs = 1500L,
            cooldownMs = 3000L
        )

        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1200L)
        val triggered = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1400L)
        assertEquals(SequenceResult.Triggered, triggered)

        // Within cooldown (< 3000ms after trigger)
        val inCooldown = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 2000L)
        assertEquals(SequenceResult.InCooldown, inCooldown)
    }

    @Test
    fun `up down up sequence matches properly`() {
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.UP_DOWN_UP,
            windowTimeoutMs = 2000L
        )

        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1200L)
        val res = detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1400L)
        assertEquals(SequenceResult.Triggered, res)
    }

    @Test
    fun `up up down sequence matches properly`() {
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.UP_UP_DOWN,
            windowTimeoutMs = 2000L
        )

        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1200L)
        val res = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1400L)
        assertEquals(SequenceResult.Triggered, res)
    }
}
