package com.example.recording

import com.example.camera.VideoQualityOption
import com.example.camera.videoQualityLadder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks every preference against every supported set (5 x 32 combinations). */
class VideoQualityLadderTest {

    @Test
    fun `ladder is ordered, never above the preference and always ends at lowest`() {
        val all = VideoQualityOption.entries
        for (preferred in all) {
            for (mask in 0 until (1 shl all.size)) {
                val supported = all.filter { mask and (1 shl it.ordinal) != 0 }.toSet()
                val ladder = videoQualityLadder(preferred, supported)
                val case = "preferred=$preferred supported=$supported ladder=$ladder"

                assertEquals(case, VideoQualityOption.LOWEST, ladder.last())
                assertEquals(case, ladder.sortedBy { it.ordinal }.distinct(), ladder)
                assertTrue(case, ladder.all { it.ordinal >= preferred.ordinal })
                if (supported.isNotEmpty()) {
                    assertTrue(case, ladder.all { it == VideoQualityOption.LOWEST || it in supported })
                }
            }
        }
    }
}
