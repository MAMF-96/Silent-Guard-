package com.example.trigger

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSensorManager

/** Defaults under test: 2.7 g, 2 shakes, 750 ms window, 150 ms jitter guard, 2500 ms cooldown. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShakeDetectorTest {

    private var shakes = 0
    private val detector = ShakeDetector { shakes++ }

    private fun feed(
        atMs: Long,
        x: Float,
        y: Float = 0f,
        z: Float = 0f,
        sensorType: Int = Sensor.TYPE_ACCELEROMETER
    ) {
        val event: SensorEvent = ShadowSensorManager.createSensorEvent(3)
        event.sensor = ShadowSensor.newInstance(sensorType)
        event.timestamp = atMs * 1_000_000L
        event.values[0] = x * SensorManager.GRAVITY_EARTH
        event.values[1] = y * SensorManager.GRAVITY_EARTH
        event.values[2] = z * SensorManager.GRAVITY_EARTH
        detector.onSensorChanged(event)
    }

    @Test
    fun `two strong shakes inside the window trigger once`() {
        feed(10_000, 3.0f)
        assertEquals(0, shakes)
        feed(10_300, 3.0f)
        assertEquals(1, shakes)
    }

    @Test
    fun `movement below the g threshold never triggers`() {
        feed(10_000, 2.65f)
        feed(10_300, 2.65f)
        feed(10_600, 1.5f, 1.5f, 1.5f) // magnitude about 2.60 g
        assertEquals(0, shakes)
    }

    @Test
    fun `threshold applies to the magnitude of all three axes`() {
        feed(10_000, 1.6f, 1.6f, 1.6f) // magnitude about 2.77 g
        feed(10_300, -1.6f, -1.6f, -1.6f)
        assertEquals(1, shakes)
    }

    @Test
    fun `samples within 150 ms count as one shake`() {
        feed(10_000, 3.0f)
        feed(10_100, 3.0f)
        feed(10_150, 3.0f)
        assertEquals(0, shakes)
        feed(10_151, 3.0f)
        assertEquals(1, shakes)
    }

    @Test
    fun `a shake at the window edge starts a new count`() {
        feed(10_000, 3.0f)
        feed(10_750, 3.0f)
        assertEquals(0, shakes)
        feed(11_000, 3.0f)
        assertEquals(1, shakes)
    }

    @Test
    fun `cooldown swallows shakes right after a trigger`() {
        feed(10_000, 3.0f)
        feed(10_300, 3.0f)
        feed(10_600, 3.0f)
        feed(10_900, 3.0f)
        assertEquals(1, shakes)

        feed(12_800, 3.0f)
        feed(13_100, 3.0f)
        assertEquals(2, shakes)
    }

    @Test
    fun `configured threshold and shake count are honoured`() {
        detector.shakeThresholdGForce = 2.0f
        detector.requiredShakes = 3
        feed(10_000, 2.2f)
        feed(10_200, 2.2f)
        assertEquals(0, shakes)
        feed(10_400, 2.2f)
        assertEquals(1, shakes)
    }

    @Test
    fun `other sensors and a missing event are ignored`() {
        detector.onSensorChanged(null)
        feed(10_000, 5.0f, sensorType = Sensor.TYPE_GYROSCOPE)
        feed(10_300, 5.0f, sensorType = Sensor.TYPE_GYROSCOPE)
        assertEquals(0, shakes)
    }
}
