package com.example.storage

data class StorageStatus(
    val deviceAvailableBytes: Long,
    val deviceTotalBytes: Long,
    val vaultUsedBytes: Long,
    val quotaLimitBytes: Long, // -1 means unlimited
    val warningThresholdReached: Boolean,
    val quotaExceeded: Boolean
) {
    val usedPercentageOfQuota: Float
        get() {
            if (quotaLimitBytes <= 0) {
                if (deviceTotalBytes <= 0) return 0f
                return (vaultUsedBytes.toFloat() / deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
            }
            return (vaultUsedBytes.toFloat() / quotaLimitBytes.toFloat()).coerceIn(0f, 1f)
        }

    val formattedVaultUsed: String
        get() = formatBytes(vaultUsedBytes)

    val formattedAvailable: String
        get() = formatBytes(deviceAvailableBytes)

    val formattedQuota: String
        get() = if (quotaLimitBytes <= 0) "Unlimited" else formatBytes(quotaLimitBytes)

    companion object {
        fun formatBytes(bytes: Long): String {
            val mb = bytes.toDouble() / (1024 * 1024)
            return if (mb >= 1024) {
                String.format(java.util.Locale.US, "%.2f GB", mb / 1024)
            } else {
                String.format(java.util.Locale.US, "%.1f MB", mb)
            }
        }
    }
}
