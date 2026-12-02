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

    @Test
    fun `leading stray tap slides out and sequence still triggers`() {
        val detector = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            windowTimeoutMs = 1500L
        )

        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1200L)
        detector.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1400L)
        val res = detector.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1600L)
        assertEquals(SequenceResult.Triggered, res)
    }

    @Test
    fun `each press counted once triggers while duplicated reports do not`() {
        // Regression for BG-2: a single real KeyEvent source yields one step per press.
        val single = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            windowTimeoutMs = 1500L
        )
        single.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L)
        single.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1300L)
        assertEquals(SequenceResult.Triggered, single.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1600L))

        // The old indirect sources reported each press twice (~500ms apart): D, D, U, U, D, D
        val duplicated = HardwareButtonSequenceDetector(
            sequenceType = HardwareSequenceType.DOWN_UP_DOWN,
            windowTimeoutMs = 1500L
        )
        val results = listOf(
            duplicated.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1000L),
            duplicated.onKeyPressed(HardwareKeyStep.DOWN, currentTimeMs = 1500L),
            duplicated.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 1300L + 500L),
            duplicated.onKeyPressed(HardwareKeyStep.UP, currentTimeMs = 2300L)
        )
        assertTrue(results.none { it == SequenceResult.Triggered })
    }
}
