package com.example.camera

import android.util.Size
import androidx.camera.core.ImageCapture
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy

/** Preferred quality first, then every lower supported one; never silently goes higher. */
fun videoQualityLadder(
    preferred: VideoQualityOption,
    supported: Set<VideoQualityOption>
): List<VideoQualityOption> {
    val lowest = VideoQualityOption.LOWEST
    val fromPreferred = VideoQualityOption.entries.drop(preferred.ordinal).filter { it != lowest }
    val usable = if (supported.isEmpty()) fromPreferred else fromPreferred.filter { it in supported }
    return usable + lowest
}

/**
 * Still-capture use case for the user's photo settings. [limitTo1080p] caps the size when the
 * stream has to coexist with video.
 */
fun buildStillCapture(
    quality: PhotoQualityOption,
    jpegQuality: Int,
    limitTo1080p: Boolean = false
): ImageCapture {
    val bound = when (quality) {
        PhotoQualityOption.MAX -> if (limitTo1080p) Size(1920, 1080) else null
        PhotoQualityOption.HD_1080P -> Size(1920, 1080)
        PhotoQualityOption.HD_720P -> Size(1280, 720)
    }
    val strategy = if (bound == null) {
        ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
    } else {
        ResolutionStrategy(bound, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
    }
    return ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .setJpegQuality(jpegQuality.coerceIn(1, 100))
        .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(strategy).build())
        .build()
}
