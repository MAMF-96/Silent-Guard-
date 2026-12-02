package com.example.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.util.Log
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class CameraCapabilities(private val context: Context) {

    suspend fun getCameraProvider(): ProcessCameraProvider = suspendCancellableCoroutine { continuation ->
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val provider = cameraProviderFuture.get()
                continuation.resume(provider)
            } catch (e: Exception) {
                continuation.cancel(e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    suspend fun detectAvailableLenses(): List<LensInfo> {
        val detected = mutableListOf<LensInfo>()

        // 1. Query ProcessCameraProvider
        val provider = try {
            getCameraProvider()
        } catch (e: Exception) {
            Log.w(TAG, "ProcessCameraProvider query failed", e)
            null
        }

        // 2. Query Camera2 CameraManager for hardware characteristics
        var hasHwUltraWide = false
        var hasHwTelephoto = false
        var hasHwFront = false
        var hasHwBack = false

        var ultraWideCameraId = ""
        var telephotoCameraId = ""

        try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            if (cameraManager != null) {
                for (cameraId in cameraManager.cameraIdList) {
                    val characteristics = cameraManager.getCameraCharacteristics(cameraId)
                    val facing = characteristics.get(CameraCharacteristics.LENS_FACING)

                    if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                        hasHwFront = true
                    } else if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                        hasHwBack = true

                        // Check focal lengths to detect physical Ultra-Wide (< 3.2mm) or Telephoto (> 6.0mm)
                        val focalLengths = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                        if (focalLengths != null && focalLengths.isNotEmpty()) {
                            val minFocal = focalLengths.minOrNull() ?: 4f
                            val maxFocal = focalLengths.maxOrNull() ?: 4f
                            if (minFocal < 3.2f) {
                                hasHwUltraWide = true
                                ultraWideCameraId = cameraId
                            }
                            if (maxFocal > 6.0f) {
                                hasHwTelephoto = true
                                telephotoCameraId = cameraId
                            }
                        }

                        // Android 11+ zoom ratio range
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val zoomRange = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                            if (zoomRange != null) {
                                if (zoomRange.lower < 1.0f) {
                                    hasHwUltraWide = true
                                    ultraWideCameraId = cameraId
                                }
                                if (zoomRange.upper >= 3.0f) {
                                    hasHwTelephoto = true
                                    telephotoCameraId = cameraId
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "CameraManager query encountered exception", e)
        }

        var backMinZoom = 1.0f
        var backMaxZoom = 8.0f
        var frontMinZoom = 1.0f
        var frontMaxZoom = 3.0f

        if (provider != null) {
            // Check Rear Camera
            if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) || hasHwBack) {
                try {
                    val cameraInfo = provider.availableCameraInfos.firstOrNull {
                        it.lensFacing == CameraSelector.LENS_FACING_BACK
                    }
                    if (cameraInfo != null) {
                        val zoom = cameraInfo.zoomState.value
                        if (zoom != null) {
                            backMinZoom = zoom.minZoomRatio
                            backMaxZoom = zoom.maxZoomRatio
                            if (backMinZoom < 0.95f) hasHwUltraWide = true
                            if (backMaxZoom >= 3.0f) hasHwTelephoto = true
                        }
                    }
                } catch (_: Exception) {}

                // Always offer Ultra-Wide lens (0.5x) so user can select 0.5x view mode
                detected.add(
                    LensInfo(
                        id = "BACK_ULTRA_WIDE",
                        facing = CameraFacing.BACK,
                        lensType = LensType.ULTRA_WIDE,
                        displayName = "0.5x Ultra-Wide",
                        minZoom = 0.5f,
                        maxZoom = backMaxZoom,
                        defaultZoom = 0.5f,
                        cameraId = ultraWideCameraId,
                        isPhysical = hasHwUltraWide
                    )
                )

                // Add Main Wide (1.0x) Lens
                detected.add(
                    LensInfo(
                        id = "BACK_MAIN_WIDE",
                        facing = CameraFacing.BACK,
                        lensType = LensType.MAIN_WIDE,
                        displayName = "1.0x Main Wide",
                        minZoom = backMinZoom,
                        maxZoom = backMaxZoom,
                        defaultZoom = 1.0f
                    )
                )

                // Add Telephoto (3.0x) Lens
                if (hasHwTelephoto || backMaxZoom >= 2.5f) {
                    val teleZoom = if (backMaxZoom >= 3.0f) 3.0f else backMaxZoom
                    detected.add(
                        LensInfo(
                            id = "BACK_TELEPHOTO",
                            facing = CameraFacing.BACK,
                            lensType = LensType.TELEPHOTO,
                            displayName = "3.0x Telephoto",
                            minZoom = backMinZoom,
                            maxZoom = backMaxZoom,
                            defaultZoom = teleZoom
                        )
                    )
                }
            }

            // Check Front Camera
            val hasFrontCamera = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ||
                    provider.availableCameraInfos.any { it.lensFacing == CameraSelector.LENS_FACING_FRONT } ||
                    hasHwFront

            if (hasFrontCamera) {
                try {
                    val frontInfo = provider.availableCameraInfos.firstOrNull {
                        it.lensFacing == CameraSelector.LENS_FACING_FRONT
                    }
                    if (frontInfo != null) {
                        val zoom = frontInfo.zoomState.value
                        if (zoom != null) {
                            frontMinZoom = zoom.minZoomRatio
                            frontMaxZoom = zoom.maxZoomRatio
                        }
                    }
                } catch (_: Exception) {}

                detected.add(
                    LensInfo(
                        id = "FRONT_SELFIE",
                        facing = CameraFacing.FRONT,
                        lensType = LensType.FRONT_MAIN,
                        displayName = "Front Selfie",
                        minZoom = frontMinZoom,
                        maxZoom = frontMaxZoom,
                        defaultZoom = 1.0f
                    )
                )
            }
        }

        // If detection resulted in an empty list, provide complete fallbacks so the app never freezes
        if (detected.isEmpty()) {
            detected.addAll(getDefaultFallbackLenses())
        }

        return detected
    }

    fun getDefaultFallbackLenses(): List<LensInfo> {
        return listOf(
            LensInfo(
                id = "BACK_MAIN_WIDE",
                facing = CameraFacing.BACK,
                lensType = LensType.MAIN_WIDE,
                displayName = "1.0x Main Wide",
                minZoom = 1.0f,
                maxZoom = 8.0f,
                defaultZoom = 1.0f
            ),
            LensInfo(
                id = "BACK_ULTRA_WIDE",
                facing = CameraFacing.BACK,
                lensType = LensType.ULTRA_WIDE,
                displayName = "0.5x Ultra-Wide",
                minZoom = 0.5f,
                maxZoom = 8.0f,
                defaultZoom = 0.5f
            ),
            LensInfo(
                id = "BACK_TELEPHOTO",
                facing = CameraFacing.BACK,
                lensType = LensType.TELEPHOTO,
                displayName = "3.0x Telephoto",
                minZoom = 1.0f,
                maxZoom = 8.0f,
                defaultZoom = 3.0f
            ),
            LensInfo(
                id = "FRONT_SELFIE",
                facing = CameraFacing.FRONT,
                lensType = LensType.FRONT_MAIN,
                displayName = "Front Selfie",
                minZoom = 1.0f,
                maxZoom = 3.0f,
                defaultZoom = 1.0f
            )
        )
    }

    companion object {
        private const val TAG = "CameraCapabilities"
    }
}
