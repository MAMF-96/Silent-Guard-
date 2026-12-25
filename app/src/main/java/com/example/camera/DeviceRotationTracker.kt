package com.example.camera

import android.content.Context
import android.view.OrientationEventListener
import android.view.Surface
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tracks how the device is physically held, from the motion sensors, so captures are upright even
 * with no display or activity (screen off). Use from the main thread only.
 */
class DeviceRotationTracker(context: Context, private val onRotationChanged: (Int) -> Unit) {

    /** Latest Surface.ROTATION_* target, or null while unknown (no reading yet, or lying flat). */
    var rotation: Int? = null
        private set

    private var enabled = false
    private var firstReading = CompletableDeferred<Unit>()

    private val listener = object : OrientationEventListener(context.applicationContext) {
        override fun onOrientationChanged(orientation: Int) {
            if (!enabled || orientation == ORIENTATION_UNKNOWN) return
            val next = when (orientation) {
                in 45 until 135 -> Surface.ROTATION_270
                in 135 until 225 -> Surface.ROTATION_180
                in 225 until 315 -> Surface.ROTATION_90
                else -> Surface.ROTATION_0
            }
            if (next != rotation) {
                rotation = next
                onRotationChanged(next)
            }
            firstReading.complete(Unit)
        }
    }

    fun start() {
        if (enabled || !listener.canDetectOrientation()) return
        enabled = true
        listener.enable()
    }

    fun stop() {
        if (!enabled) return
        enabled = false
        listener.disable()
        rotation = null
        firstReading = CompletableDeferred()
    }

    /** Gives the sensor a moment to deliver its first reading, so the first capture is upright. */
    suspend fun awaitFirstReading(timeoutMs: Long = 400L) {
        if (!enabled || rotation != null) return
        withTimeoutOrNull(timeoutMs) { firstReading.await() }
    }
}
