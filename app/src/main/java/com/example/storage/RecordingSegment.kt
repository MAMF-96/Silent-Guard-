package com.example.storage

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordingSegment(
    val id: String,
    val filePath: String,
    val fileName: String,
    val timestamp: Long,
    val sizeBytes: Long,
    val durationMs: Long,
    val segmentIndex: Int,
    val sessionId: String,
    val audioRecorded: Boolean
) {
    val file: File
        get() = File(filePath)

    val formattedDate: String
        get() {
            val sdf = SimpleDateFormat("MMM dd, yyyy HH:mm:ss", Locale.getDefault())
            return sdf.format(Date(timestamp))
        }

    val formattedDuration: String
        get() {
            val totalSeconds = durationMs / 1000
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            return String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }

    val formattedSize: String
        get() {
            val mb = sizeBytes.toDouble() / (1024 * 1024)
            return if (mb >= 1024) {
                String.format(Locale.US, "%.2f GB", mb / 1024)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }
}
