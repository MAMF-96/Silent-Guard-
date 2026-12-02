package com.example.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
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
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class StorageRepository(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val keyProvider: VaultKeyProvider = AndroidKeystoreKeyProvider()
) {
    private val exportRegistry by lazy { ExportRegistry(context) }

    /** Decrypted copies for in-app viewing/editing. Wiped by [clearPlaintextCache]. */
    private val plainDir: File
        get() = File(context.cacheDir, "vault_plain").also { it.mkdirs() }

    /**
     * Decrypted copies handed to other apps (share/view intents). Lives under the
     * FileProvider-exposed "vault_thumbnails/" cache path.
     */
    private val shareDir: File
        get() = File(thumbnailDir, "share").also { it.mkdirs() }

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
        if (SealedFormat.isSealed(file)) {
            try {
                val meta = FileInputStream(file).use { SealedFormat.readMeta(it, keyProvider.getOrCreateKey()) }
                durationMs = meta.durationMs
                hasAudio = meta.hasAudio || file.name.endsWith(".m4a")
            } catch (e: Exception) {
                Log.w(TAG, "Could not read sealed metadata", e)
            }
            return buildVideoAudioSegment(file, durationMs, hasAudio)
        }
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

        return buildVideoAudioSegment(file, durationMs, hasAudio)
    }

    private fun buildVideoAudioSegment(file: File, durationMs: Long, hasAudio: Boolean): RecordingSegment {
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
     * Returns a small (about 256px) thumbnail for a video or photo; audio returns null.
     * Sealed files carry an encrypted thumbnail, so nothing is decrypted in full.
     */
    suspend fun getThumbnail(file: File): Bitmap? = withContext(Dispatchers.IO) {
        if (file.name.endsWith(".m4a")) {
            return@withContext null
        }
        try {
            if (SealedFormat.isSealed(file)) {
                val bytes = FileInputStream(file).use {
                    SealedFormat.readThumbnail(it, keyProvider.getOrCreateKey())
                } ?: return@withContext null
                return@withContext BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            createThumbnail(file)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to extract thumbnail", e)
            null
        }
    }

    private fun createThumbnail(plain: File): Bitmap? {
        if (plain.name.endsWith(".jpg", ignoreCase = true)) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(plain.absolutePath, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim <= 0) return null
            var sample = 1
            while (maxDim / (sample * 2) >= THUMB_PX) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            return BitmapFactory.decodeFile(plain.absolutePath, opts)
        }
        if (!plain.name.endsWith(".mp4", ignoreCase = true)) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(plain.absolutePath)
            retriever.getScaledFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB_PX, THUMB_PX)
                ?: retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB_PX, THUMB_PX)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to extract video frame", e)
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // Encryption at rest
    // ---------------------------------------------------------------------------------

    /** True when [file] is stored encrypted by [sealMediaFile]. */
    fun isSealed(file: File): Boolean = SealedFormat.isSealed(file)

    /**
     * Encrypts a finished media file in place (AES-256-GCM, key in Android Keystore).
     * Blocking: call from a background thread. No-op when already sealed or missing.
     * The returned file has the same path; on failure the original plaintext file is kept.
     */
    fun sealMediaFile(file: File): File {
        if (!file.isFile || SealedFormat.isSealed(file)) return file
        val tmp = File(file.parentFile, file.name + ".sealing")
        try {
            val key = keyProvider.getOrCreateKey()
            var durationMs = 0L
            var hasAudio = file.name.endsWith(".m4a", ignoreCase = true)
            if (!file.name.endsWith(".jpg", ignoreCase = true)) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    hasAudio = hasAudio ||
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO).equals("yes", ignoreCase = true)
                } catch (_: Exception) {
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }
            }
            val thumbBytes: ByteArray? = try {
                createThumbnail(file)?.let { bmp ->
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 70, baos)
                    bmp.recycle()
                    baos.toByteArray()
                }
            } catch (_: Exception) {
                null
            }
            val lastModified = file.lastModified()
            FileInputStream(file).use { input ->
                FileOutputStream(tmp).use { out ->
                    SealedFormat.seal(input, out, key, SealedMeta(durationMs, hasAudio), thumbBytes)
                    out.fd.sync()
                }
            }
            tmp.setLastModified(lastModified)
            if (!tmp.renameTo(file)) {
                throw IOException("rename failed")
            }
            File(plainDir, file.name).delete()
        } catch (e: Exception) {
            Log.w(TAG, "Sealing failed; file left unencrypted", e)
            tmp.delete()
        }
        return file
    }

    /**
     * Returns a readable plaintext file for [file]: the file itself when unsealed, otherwise a
     * decrypted copy in the private plaintext cache. Blocking.
     */
    @Throws(IOException::class)
    fun plaintextFileBlocking(file: File): File = decryptedCopy(file, plainDir)

    suspend fun plaintextFile(file: File): File = withContext(Dispatchers.IO) { plaintextFileBlocking(file) }

    private fun decryptedCopy(file: File, dir: File): File {
        if (!SealedFormat.isSealed(file)) return file
        synchronized(PLAIN_LOCK) {
            dir.mkdirs()
            val dest = File(dir, file.name)
            if (dest.isFile && dest.length() > 0L) {
                dest.setLastModified(System.currentTimeMillis())
                return dest
            }
            val part = File(dir, file.name + ".part")
            try {
                FileInputStream(file).use { input ->
                    FileOutputStream(part).use { out ->
                        SealedFormat.unseal(input, out, keyProvider.getOrCreateKey())
                    }
                }
                if (!part.renameTo(dest)) throw IOException("rename failed")
            } catch (e: Exception) {
                part.delete()
                throw if (e is IOException) e else IOException("Decryption failed", e)
            }
            return dest
        }
    }

    /**
     * Deletes decrypted copies. Call when the app backgrounds or locks.
     * With [keepRecentShares] copies handed to other apps in the last few minutes survive so
     * a share/open that just launched can still read them.
     */
    fun clearPlaintextCache(keepRecentShares: Boolean = false) {
        synchronized(PLAIN_LOCK) {
            plainDir.deleteRecursively()
            context.cacheDir.listFiles { f -> f.isFile && f.name.startsWith("EXPORT_") }?.forEach { it.delete() }
            val now = System.currentTimeMillis()
            File(thumbnailDir, "share").listFiles()?.forEach {
                if (!keepRecentShares || now - it.lastModified() > SHARE_GRACE_MS) it.deleteRecursively()
            }
        }
    }

    private fun copyPlainTo(file: File, out: OutputStream) {
        FileInputStream(file).use { input ->
            if (SealedFormat.isSealed(file)) {
                SealedFormat.unseal(input, out, keyProvider.getOrCreateKey())
            } else {
                input.copyTo(out)
            }
        }
    }

    suspend fun deleteRecording(filePath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(filePath)
            if (file.exists() && file.canonicalPath.startsWith(vaultDir.canonicalPath)) {
                val deleted = file.delete()
                if (deleted) {
                    File(plainDir, file.name).delete()
                    File(thumbnailDir, "share/${file.name}").delete()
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
     * Sealed files are decrypted on the fly; the exported copy is plaintext by design.
     */
    suspend fun exportToPublicStorage(recording: RecordingSegment): Uri? =
        exportFile(recording.file, recording.fileName) { out -> copyPlainTo(recording.file, out) }

    private suspend fun exportFile(source: File, displayName: String, writer: (OutputStream) -> Unit): Uri? =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val isPhoto = displayName.endsWith(".jpg", ignoreCase = true)
            val isAudio = displayName.endsWith(".m4a", ignoreCase = true)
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
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val uri = resolver.insert(uriBase, contentValues) ?: return@withContext null
            exportRegistry.record(uri)
            try {
                resolver.openOutputStream(uri)?.use { out -> writer(out) }
                    ?: throw IOException("No output stream")
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
                uri
            } catch (e: Exception) {
                Log.e(TAG, "Failed to export recording", e)
                resolver.delete(uri, null, null)
                null
            }
        }

    /** Blocking when the file is sealed (decrypts a temporary copy); prefer [buildShareIntent]. */
    fun getShareIntent(recording: RecordingSegment): Intent {
        return getShareIntentForFile(recording.file)
    }

    suspend fun buildShareIntent(recording: RecordingSegment): Intent =
        withContext(Dispatchers.IO) { getShareIntentForFile(recording.file) }

    suspend fun buildBatchShareIntent(recordings: List<RecordingSegment>): Intent =
        withContext(Dispatchers.IO) { getBatchShareIntent(recordings) }

    suspend fun buildPlayIntent(recording: RecordingSegment): Intent =
        withContext(Dispatchers.IO) { getPlayIntent(recording) }

    private fun shareUri(file: File): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        decryptedCopy(file, shareDir)
    )

    fun getShareIntentForFile(file: File): Intent {
        val uri = shareUri(file)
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
    suspend fun exportCustomFileToPublicStorage(file: File): Uri? =
        exportFile(file, file.name) { out -> copyPlainTo(file, out) }

    fun getBatchShareIntent(recordings: List<RecordingSegment>): Intent {
        if (recordings.size == 1) {
            return getShareIntent(recordings.first())
        }
        val uris = ArrayList<Uri>()
        for (item in recordings) {
            uris.add(shareUri(item.file))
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
        val uri = shareUri(recording.file)
        val isPhoto = recording.fileName.endsWith(".jpg")
        val isAudio = recording.fileName.endsWith(".m4a")
        val mime = if (isPhoto) "image/jpeg" else if (isAudio) "audio/mp4" else "video/mp4"
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Crypto-shreds the vault key: every sealed file becomes permanently unreadable. */
    fun destroyEncryptionKey() {
        keyProvider.destroyKey()
    }

    /**
     * Irrevocably destroys the vault: stops any active recording, destroys the encryption key,
     * deletes vault files, decrypted caches, thumbnails and MediaStore exports made by the app.
     * Blocking; call from a background thread or use [panicWipeAllSuspend].
     */
    fun panicWipeAll(): Int {
        var deletedCount = 0
        try {
            com.example.recording.RecordingSessionController.stopRecording(context, "panic")
        } catch (_: Exception) {
        }
        try {
            com.example.audio.EmergencyAudioRecordingController.stopRecording(context)
        } catch (_: Exception) {
        }
        try {
            keyProvider.destroyKey()
        } catch (_: Exception) {
        }
        try {
            vaultDir.listFiles()?.forEach { file ->
                if (file.isFile && file.delete()) {
                    deletedCount++
                }
            }
            synchronized(PLAIN_LOCK) {
                plainDir.deleteRecursively()
                thumbnailDir.deleteRecursively()
            }
            deleteExportedCopies()
            refreshPhotoCount()
        } catch (e: Exception) {
            Log.e(TAG, "Error executing panic wipe", e)
        }
        return deletedCount
    }

    suspend fun panicWipeAllSuspend(): Int = withContext(Dispatchers.IO) { panicWipeAll() }

    private fun deleteExportedCopies() {
        val resolver = context.contentResolver
        for (uri in exportRegistry.all()) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
        }
        exportRegistry.clear()
        // Safety net for exports whose URIs were not recorded (e.g. made by an older version).
        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        )
        for (collection in collections) {
            try {
                resolver.delete(
                    collection,
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                    arrayOf("%/SilentGuard/%")
                )
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val TAG = "StorageRepository"
        private const val THUMB_PX = 256
        private const val SHARE_GRACE_MS = 5 * 60 * 1000L
        private val PLAIN_LOCK = Any()
    }
}
