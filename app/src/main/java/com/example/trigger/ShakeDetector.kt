package com.example.trigger

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

class ShakeDetector(
    private val onShake: () -> Unit
) : SensorEventListener {

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null

    var shakeThresholdGForce: Float = 2.7f
    var requiredShakes: Int = 2
    var windowTimeoutMs: Long = 750L
    var cooldownMs: Long = 2500L

    private var shakeCount = 0
    private var firstShakeTime = 0L
    private var lastShakeTime = 0L
    private var lastTriggerTime = 0L
    private var isListening = false

    fun start(context: Context) {
        if (isListening) return
        sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        accelerometer?.let {
            // Low rate plus hardware batching keeps the sensor hub from waking the CPU per sample.
            isListening = sensorManager?.registerListener(
                this,
                it,
                SensorManager.SENSOR_DELAY_UI,
                MAX_REPORT_LATENCY_US
            ) ?: false
        }
    }

    fun stop() {
        if (!isListening) return
        sensorManager?.unregisterListener(this)
        isListening = false
        shakeCount = 0
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        // Batched events arrive late; use the sample's own time (elapsedRealtimeNanos base).
        val now = event.timestamp / 1_000_000L

        // Check cooldown
        if (now - lastTriggerTime < cooldownMs) {
            return
        }

        val x = event.values[0] / SensorManager.GRAVITY_EARTH
        val y = event.values[1] / SensorManager.GRAVITY_EARTH
        val z = event.values[2] / SensorManager.GRAVITY_EARTH

        val gForce = sqrt(x * x + y * y + z * z)

        if (gForce > shakeThresholdGForce) {
            if (shakeCount == 0) {
                firstShakeTime = now
                lastShakeTime = now
                shakeCount = 1
            } else {
                // Ignore rapid micro-jitter within 150ms
                if (now - lastShakeTime > 150L) {
                    if (now - firstShakeTime < windowTimeoutMs) {
                        shakeCount++
                        lastShakeTime = now
                        if (shakeCount >= requiredShakes) {
                            lastTriggerTime = now
                            shakeCount = 0
                            onShake()
                        }
                    } else {
                        // Window expired, restart count
                        firstShakeTime = now
                        lastShakeTime = now
                        shakeCount = 1
                    }
                }
            }
        } else if (shakeCount > 0 && now - firstShakeTime > windowTimeoutMs) {
            shakeCount = 0
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private companion object {
        const val MAX_REPORT_LATENCY_US = 200_000
    }
}
