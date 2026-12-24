package com.example.camera

import androidx.camera.core.CameraSelector

enum class CameraFacing(val displayName: String) {
    BACK("Rear"),
    FRONT("Front"),
    EXTERNAL("External");

    fun toSelector(): CameraSelector =
        if (this == FRONT) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

    companion object {
        /** Parses the stored / Intent form ("BACK" or "FRONT"). */
        fun fromPreference(value: String?): CameraFacing =
            if (value.equals("FRONT", ignoreCase = true)) FRONT else BACK
    }
}

enum class LensType(val displayName: String, val shortLabel: String) {
    ULTRA_WIDE("Ultra-Wide", "0.5x"),
    MAIN_WIDE("Wide (Main)", "1.0x"),
    TELEPHOTO("Telephoto", "3.0x"),
    FRONT_MAIN("Front Selfie", "Front"),
    EXTERNAL("External", "Ext")
}

data class LensInfo(
    val id: String,
    val facing: CameraFacing,
    val lensType: LensType,
    val displayName: String,
    val minZoom: Float = 1.0f,
    val maxZoom: Float = 8.0f,
    val defaultZoom: Float = 1.0f,
    val cameraId: String = "",
    val isPhysical: Boolean = false
)
