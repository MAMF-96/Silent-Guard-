package com.example.camera

enum class VideoQualityOption(
    val shortLabel: String,
    val displayName: String,
    val description: String
) {
    UHD_4K(
        shortLabel = "4K",
        displayName = "4K Ultra HD",
        description = "2160p • Maximum resolution and clarity"
    ),
    FHD_1080P(
        shortLabel = "1080p",
        displayName = "1080p Full HD",
        description = "1080p • Crisp high-definition video"
    ),
    HD_720P(
        shortLabel = "720p",
        displayName = "720p HD",
        description = "720p • Balanced quality and storage efficiency"
    ),
    SD_480P(
        shortLabel = "480p",
        displayName = "480p SD",
        description = "480p • Fast encoding and lower storage usage"
    ),
    LOWEST(
        shortLabel = "LOW",
        displayName = "Data Saver",
        description = "Lowest resolution • Maximum battery life and stealth"
    )
}
