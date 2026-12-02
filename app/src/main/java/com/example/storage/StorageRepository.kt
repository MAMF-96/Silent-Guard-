package com.example.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.datastore.CleanupPolicy
import com.example.data.datastore.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class StorageRepository(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository
) {
    private val _vaultPhotoCount = MutableStateFlow(0)
    val vaultPhotoCountFlow: StateFlow<Int> = _vaultPhotoCount.asStateFlow()

    private val vaultDir: File by lazy {
        val dir = File(context.filesDir, "safety_vault")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        dir
    }

    init {
        refreshPhotoCount()
    }

    /**
     * Scans the safety vault for all saved emergency photos and updates live state flow.
     */
    fun refreshPhotoCount(): Int {
        val files = vaultDir.listFiles { file -> file.isFile && file.name.endsWith(".jpg") } ?: emptyArray()
        val count = files.size
        _vaultPhotoCount.value = count
        com.example.camera.EmergencyPhotoCaptureController.syncPhotoCount(count)
        return count
    }

    private val thumbnailDir: File by lazy {
        val dir = File(context.cacheDir, "vault_thumbnails")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        dir
    }

    /**
     * Creates a new deterministic file target for an upcoming segment.
     */
    fun createSegmentFile(sessionId: String, segmentIndex: Int): File {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val timestampStr = sdf.format(Date())
        val fileName = String.format(Locale.US, "SG_%s_%03d.mp4", timestampStr, segmentIndex)
        return File(vaultDir, fileName)
    }

    /**
     * Creates a new file target for an emergency photo capture.
     */
    fun createEmergencyPhotoFile(): File {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val timestampStr = sdf.format(Date())
        val fileName = String.format(Locale.US, "PHOTO_%s_%s.jpg", timestampStr, UUID.randomUUID().toString().take(4))
        val target = File(vaultDir, fileName)
        return target
    }

    /**
     * Creates a new file target for an emergency audio recording.
     */
    fun createEmergencyAudioFile(): File {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val timestampStr = sdf.format(Date())
        val fileName = String.format(Locale.US, "AUDIO_%s_%s.m4a", timestampStr, UUID.randomUUID().toString().take(4))
        val target = File(vaultDir, fileName)
        return target
    }

    /**
     * Creates a new deterministic file target for an edited media file.
     * Keeps original media completely untouched.
     */
    fun createEditedVaultFile(originalFileName: String, extension: String): File {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val timestampStr = sdf.format(Date())
        val nameWithoutExt = originalFileName.substringBeforeLast(".")
        val safeBaseName = nameWithoutExt.removePrefix("EDITED_")
        val fileName = "EDITED_${safeBaseName}_${timestampStr}.$extension"
        return File(vaultDir, fileName)
    }

    /**
     * Checks storage status and enforces cleanup policy if necessary.
     */
    suspend fun getStorageStatus(): StorageStatus = withContext(Dispatchers.IO) {
        val stat = StatFs(vaultDir.absolutePath)
        val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
        val totalBytes = stat.blockCountLong * stat.blockSizeLong

        val files = vaultDir.listFiles { file -> file.isFile && (file.name.endsWith(".mp4") || file.name.endsWith(".jpg") || file.name.endsWith(".m4a")) } ?: emptyArray()
        val vaultUsedBytes = files.sumOf { it.length() }

        val settings = preferencesRepository.userSettingsFlow.first()
        val quotaBytes = if (settings.storageLimitMb > 0) settings.storageLimitMb * 1024L * 1024L else -1L

        val warningThreshold = if (quotaBytes > 0) (quotaBytes * 0.90).toLong() else (totalBytes * 0.90).toLong()
        val isWarning = if (quotaBytes > 0) vaultUsedBytes >= warningThreshold else availableBytes < (500L * 1024L * 1024L)
        val isExceeded = if (quotaBytes > 0) vaultUsedBytes >= quotaBytes else availableBytes < (100L * 1024L * 1024L)

        StorageStatus(
            deviceAvailableBytes = availableBytes,
            deviceTotalBytes = totalBytes,
            vaultUsedBytes = vaultUsedBytes,
            quotaLimitBytes = quotaBytes,
            warningThresholdReached = isWarning,
            quotaExceeded = isExceeded
        )
    }

    /**
     * Checks if we have sufficient storage to record (minimum 50MB safety margin).
     */
    suspend fun hasStorageForRecording(): Boolean = withContext(Dispatchers.IO) {
        val status = getStorageStatus()
        val settings = preferencesRepository.userSettingsFlow.first()
        val minRequiredBytes = 50L * 1024L * 1024L // 50MB

        if (status.deviceAvailableBytes < minRequiredBytes) {
            return@withContext false
        }

        if (status.quotaLimitBytes > 0 && status.vaultUsedBytes + minRequiredBytes > status.quotaLimitBytes) {
            if (settings.cleanupPolicy == CleanupPolicy.AUTO_DELETE_OLDEST) {
                // Prune oldest recordings to make room
                pruneOldestFilesToFit(minRequiredBytes)
                val newStatus = getStorageStatus()
                return@withContext newStatus.vaultUsedBytes + minRequiredBytes <= newStatus.quotaLimitBytes
            } else {
                return@withContext false
            }
        }

        true
    }

    private fun pruneOldestFilesToFit(requiredBytes: Long) {
        val files = vaultDir.listFiles { file -> file.isFile && file.name.endsWith(".mp4") }?.sortedBy { it.lastModified() } ?: return
        var freedBytes = 0L
        for (file in files) {
            if (freedBytes >= requiredBytes) break
            val length = file.length()
            if (file.delete()) {
                freedBytes += length
                Log.d(TAG, "Pruned oldest recording to respect quota: ${file.name}")
            }
        }
    }

    /**
     * Enumerate all recordings, photos, and audio files in the vault with metadata.
     */
    suspend fun getAllRecordings(): List<RecordingSegment> = withContext(Dispatchers.IO) {
        val files = vaultDir.listFiles { file -> file.isFile && (file.name.endsWith(".mp4") || file.name.endsWith(".jpg") || file.name.endsWith(".m4a")) } ?: emptyArray()
        files.sortedByDescending { it.lastModified() }.map { file ->
            extractRecordingMetadata(file)
        }
    }

    private fun extractRecordingMetadata(file: File): RecordingSegment {
        if (file.name.endsWith(".jpg")) {
            return RecordingSegment(
                id = file.name,
                filePath = file.absolutePath,
                fileName = file.name,
                timestamp = file.lastModified(),
                sizeBytes = file.length(),
                durationMs = 0L,
                segmentIndex = 1,
                sessionId = "photo",
                audioRecorded = false
            )
        }

        var durationMs = 0L
        var hasAudio = false
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationMs = durStr?.toLongOrNull() ?: 0L
            val audioStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            hasAudio = audioStr.equals("yes", ignoreCase = true) || file.name.endsWith(".m4a")
        } catch (e: Exception) {
            Log.w(TAG, "Could not extract metadata for ${file.name}", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }

        val isAudio = file.name.endsWith(".m4a")
        val parts = file.nameWithoutExtension.split("_")
        val segmentIdx = if (parts.size >= 3) parts.last().toIntOrNull() ?: 1 else 1

        return RecordingSegment(
            id = file.name,
            filePath = file.absolutePath,
            fileName = file.name,
            timestamp = file.lastModified(),
            sizeBytes = file.length(),
            durationMs = durationMs,
            segmentIndex = segmentIdx,
            sessionId = if (isAudio) "audio" else if (parts.size >= 2) parts[1] else "session",
            audioRecorded = if (isAudio) true else hasAudio
        )
    }

    /**
     * Extracts and caches a video or photo thumbnail bitmap (audio returns null).
     */
    suspend fun getThumbnail(file: File): Bitmap? = withContext(Dispatchers.IO) {
        if (file.name.endsWith(".m4a")) {
            return@withContext null
        }
        if (file.name.endsWith(".jpg")) {
            return@withContext try {
                android.graphics.BitmapFactory.decodeFile(file.absolutePath)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to decode photo thumbnail for ${file.name}", e)
                null
            }
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(1000000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to extract thumbnail for ${file.name}", e)
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    suspend fun deleteRecording(filePath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(filePath)
            if (file.exists() && file.canonicalPath.startsWith(vaultDir.canonicalPath)) {
                val deleted = file.delete()
                if (deleted) {
                    refreshPhotoCount()
                }
                deleted
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting file $filePath", e)
            false
        }
    }

    /**
     * Exports video, photo, or audio to public storage directory using MediaStore.
     */
    suspend fun exportToPublicStorage(recording: RecordingSegment): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val isPhoto = recording.fileName.endsWith(".jpg")
        val isAudio = recording.fileName.endsWith(".m4a")
        val mime = if (isPhoto) "image/jpeg" else if (isAudio) "audio/mp4" else "video/mp4"
        val folder = if (isPhoto) {
            Environment.DIRECTORY_PICTURES + "/SilentGuard"
        } else if (isAudio) {
            Environment.DIRECTORY_MUSIC + "/SilentGuard"
        } else {
            Environment.DIRECTORY_MOVIES + "/SilentGuard"
        }
        val uriBase = if (isPhoto) {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        } else if (isAudio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, recording.fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(uriBase, contentValues) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(recording.file).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }
            uri
        } catch (e: Exception) {
            Log.e(TAG, "Failed to export recording", e)
            resolver.delete(uri, null, null)
            null
        }
    }

    fun getShareIntent(recording: RecordingSegment): Intent {
        return getShareIntentForFile(recording.file)
    }

    fun getShareIntentForFile(file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val isPhoto = file.name.endsWith(".jpg", ignoreCase = true)
        val isAudio = file.name.endsWith(".m4a", ignoreCase = true)
        val mime = if (isPhoto) "image/jpeg" else if (isAudio) "audio/mp4" else "video/mp4"
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Exports any file (such as newly edited media) to public media storage.
     */
    suspend fun exportCustomFileToPublicStorage(file: File): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val isPhoto = file.name.endsWith(".jpg", ignoreCase = true)
        val isAudio = file.name.endsWith(".m4a", ignoreCase = true)
        val mime = if (isPhoto) "image/jpeg" else if (isAudio) "audio/mp4" else "video/mp4"
        val folder = if (isPhoto) {
            Environment.DIRECTORY_PICTURES + "/SilentGuard"
        } else if (isAudio) {
            Environment.DIRECTORY_MUSIC + "/SilentGuard"
        } else {
            Environment.DIRECTORY_MOVIES + "/SilentGuard"
        }
        val uriBase = if (isPhoto) {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        } else if (isAudio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(uriBase, contentValues) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }
            uri
        } catch (e: Exception) {
            Log.e(TAG, "Failed to export custom file ${file.name}", e)
            resolver.delete(uri, null, null)
            null
        }
    }

    fun getBatchShareIntent(recordings: List<RecordingSegment>): Intent {
        if (recordings.size == 1) {
            return getShareIntent(recordings.first())
        }
        val uris = ArrayList<Uri>()
        for (item in recordings) {
            val u = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                item.file
            )
            uris.add(u)
        }
        return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun exportMultipleToPublicStorage(recordings: List<RecordingSegment>): Int = withContext(Dispatchers.IO) {
        var exported = 0
        for (item in recordings) {
            val uri = exportToPublicStorage(item)
            if (uri != null) {
                exported++
            }
        }
        exported
    }

    fun getPlayIntent(recording: RecordingSegment): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            recording.file
        )
        val isPhoto = recording.fileName.endsWith(".jpg")
        val isAudio = recording.fileName.endsWith(".m4a")
        val mime = if (isPhoto) "image/jpeg" else if (isAudio) "audio/mp4" else "video/mp4"
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Irrevocably destroys all safety vault recordings (video, photos, audio)
     * and thumbnail caches. Triggered by Panic PIN on lock screen.
     */
    fun panicWipeAll(): Int {
        var deletedCount = 0
        try {
            vaultDir.listFiles()?.forEach { file ->
                if (file.isFile && file.delete()) {
                    deletedCount++
                }
            }
            thumbnailDir.listFiles()?.forEach { it.delete() }
            refreshPhotoCount()
            Log.w(TAG, "EMERGENCY PANIC WIPE EXECUTED: $deletedCount files removed from vault")
        } catch (e: Exception) {
            Log.e(TAG, "Error executing panic wipe", e)
        }
        return deletedCount
    }

    companion object {
        private const val TAG = "StorageRepository"
    }
}
