package com.example.recording

import com.example.camera.CameraFacing
import com.example.camera.VideoQualityOption
import com.example.camera.videoQualityLadder
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureConfigTest {

    @Test
    fun `quality ladder never goes above the preferred quality`() {
        assertEquals(
            listOf(VideoQualityOption.HD_720P, VideoQualityOption.SD_480P, VideoQualityOption.LOWEST),
            videoQualityLadder(VideoQualityOption.HD_720P, VideoQualityOption.entries.toSet())
        )
    }

    @Test
    fun `quality ladder skips unsupported qualities`() {
        assertEquals(
            listOf(VideoQualityOption.FHD_1080P, VideoQualityOption.LOWEST),
            videoQualityLadder(VideoQualityOption.UHD_4K, setOf(VideoQualityOption.FHD_1080P))
        )
    }

    @Test
    fun `quality ladder tries everything when support is unknown`() {
        assertEquals(
            VideoQualityOption.entries.toList(),
            videoQualityLadder(VideoQualityOption.UHD_4K, emptySet())
        )
        assertEquals(
            listOf(VideoQualityOption.LOWEST),
            videoQualityLadder(VideoQualityOption.LOWEST, emptySet())
        )
    }

    @Test
    fun `camera facing parses the stored value`() {
        assertEquals(CameraFacing.FRONT, CameraFacing.fromPreference("front"))
        assertEquals(CameraFacing.BACK, CameraFacing.fromPreference("BACK"))
        assertEquals(CameraFacing.BACK, CameraFacing.fromPreference(null))
    }

    @Test
    fun `completed never replaces an error`() {
        val error = RecordingState.Error(RecordingErrorType.STORAGE_FULL, "full")
        RecordingSessionController.updateState(error)
        RecordingSessionController.updateState(RecordingState.Completed("id", 1, 0L))
        assertEquals(error, RecordingSessionController.recordingState.value)
        RecordingSessionController.resetToIdle()
    }
}
