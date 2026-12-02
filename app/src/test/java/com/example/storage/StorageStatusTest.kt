package com.example.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageStatusTest {

    @Test
    fun `storage status calculates quota percentage properly`() {
        val status = StorageStatus(
            deviceAvailableBytes = 10L * 1024 * 1024 * 1024,
            deviceTotalBytes = 64L * 1024 * 1024 * 1024,
            vaultUsedBytes = 500L * 1024 * 1024, // 500MB
            quotaLimitBytes = 1000L * 1024 * 1024, // 1000MB
            warningThresholdReached = false,
            quotaExceeded = false
        )

        assertEquals(0.5f, status.usedPercentageOfQuota, 0.01f)
        assertEquals("500.0 MB", status.formattedVaultUsed)
        assertFalse(status.quotaExceeded)
    }

    @Test
    fun `storage status handles gigabytes formatting`() {
        val formatted = StorageStatus.formatBytes(2147483648L) // 2GB
        assertEquals("2.00 GB", formatted)
    }
}
