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
import com.example.media.MediaProcessor
import com.example.security.AppSecurityManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.SequenceInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** A vault file considered for quota pruning. */
internal data class PruneCandidate(val name: String, val length: Long, val lastModified: Long)

class StorageRepository(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository
) {
    private val exportRegistry by lazy { ExportRegistry(context) }

    /** Decrypted copies for in-app viewing/editing. Wiped by [clearPlaintextCache]. */
    private val plainDir: File
        get() = File(context.cacheDir, PLAIN_DIR).also { it.mkdirs() }

    /**
     * Decrypted copies handed to other apps (share/view intents). Lives under the
     * FileProvider-exposed "vault_thumbnails/" cache path.
     */
    private val shareDir: File
        get() = File(thumbnailDir, "share").also { it.mkdirs() }

    private val _vaultPhotoCount = MutableStateFlow(0)
    val vaultPhotoCountFlow: StateFlow<Int> = _vaultPhotoCount.asStateFlow()

    private val vaultDir: File by lazy { vaultDirOf(context) }

    private val thumbnailDir: File by lazy {
        File(context.cacheDir, THUMB_DIR).also { if (!it.exists()) it.mkdirs() }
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
        return File(vaultDir, fileName)
    }

    /**
     * Creates a new file target for an emergency audio recording.
     */
    fun createEmergencyAudioFile(): File {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val timestampStr = sdf.format(Date())
        val fileName = String.format(Locale.US, "AUDIO_%s_%s.m4a", timestampStr, UUID.randomUUID().toString().take(4))
        return File(vaultDir, fileName)
    }

    /**
     * Creates a new deterministic file target for an edited media file.
     * Keeps original media completely untouched.
     */
    fun createEditedVaultFile(originalFileName: String, extension: String): File {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val timestampStr = sdf.format(Date())
        val nameWithoutExt = File(originalFileName).name.substringBeforeLast(".")
        val safeBaseName = nameWithoutExt.removePrefix("EDITED_")
        val safeExt = extension.filter { it.isLetterOrDigit() }.ifEmpty { "bin" }
        val fileName = "EDITED_${safeBaseName}_${timestampStr}.$safeExt"
        return File(vaultDir, fileName)
    }

    // ---------------------------------------------------------------------------------
    // Quota
    // ---------------------------------------------------------------------------------

    /**
     * Storage status, cached for a few seconds (the recorder polls it every second).
     * Never throws: on failure it returns the last known status.
     */
    suspend fun getStorageStatus(): StorageStatus = withContext(Dispatchers.IO) {
        val cached = statusCache
        if (cached != null && System.currentTimeMillis() - statusCacheAt < STATUS_TTL_MS) {
            return@withContext cached
        }
        computeStatusSafely()
    }

    private suspend fun computeStatusSafely(): StorageStatus {
        return try {
            computeStatus().also {
                statusCache = it
                statusCacheAt = System.currentTimeMillis()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Storage status unavailable", e)
            statusCache ?: StorageStatus(0L, 0L, 0L, -1L, warningThresholdReached = false, quotaExceeded = false).also {
                statusCache = it
                statusCacheAt = System.currentTimeMillis()
            }
        }
    }

    private suspend fun computeStatus(): StorageStatus {
        val stat = StatFs(vaultDir.absolutePath)
        val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
        val totalBytes = stat.blockCountLong * stat.blockSizeLong

        val files = vaultDir.listFiles { file -> file.isFile && isMediaName(file.name) } ?: emptyArray()
        val vaultUsedBytes = files.sumOf { it.length() }

        val settings = preferencesRepository.userSettingsFlow.first()
        val quotaBytes = if (settings.storageLimitMb > 0) settings.storageLimitMb * 1024L * 1024L else -1L

        val warningThreshold = if (quotaBytes > 0) (quotaBytes * 0.90).toLong() else (totalBytes * 0.90).toLong()
        val isWarning = if (quotaBytes > 0) vaultUsedBytes >= warningThreshold else availableBytes < (500L * 1024L * 1024L)
        val isExceeded = if (quotaBytes > 0) vaultUsedBytes >= quotaBytes else availableBytes < (100L * 1024L * 1024L)

        return StorageStatus(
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
     * Pruning never runs during a decoy session or while [pruningSuspended] is set; the quota is
     * then not enforced so evidence is neither deleted nor blocked.
     */
    suspend fun hasStorageForRecording(): Boolean = withContext(Dispatchers.IO) {
        if (WipeGuard.isWiping(context)) return@withContext false
        val status = computeStatusSafely()
        if (status.deviceTotalBytes == 0L) return@withContext true // status unknown: do not block capture
        val minRequiredBytes = 50L * 1024L * 1024L // 50MB

        if (status.deviceAvailableBytes < minRequiredBytes) {
            return@withContext false
        }

        if (status.quotaLimitBytes > 0 && status.vaultUsedBytes + minRequiredBytes > status.quotaLimitBytes) {
            val policy = try {
                preferencesRepository.userSettingsFlow.first().cleanupPolicy
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CleanupPolicy.STOP_RECORDING
            }
            if (policy != CleanupPolicy.AUTO_DELETE_OLDEST) return@withContext false
            if (isPruningBlocked()) return@withContext true
            val toFree = status.vaultUsedBytes + minRequiredBytes - status.quotaLimitBytes
            pruneOldestFiles(toFree)
            val newStatus = computeStatusSafely()
            return@withContext newStatus.vaultUsedBytes + minRequiredBytes <= newStatus.quotaLimitBytes
        }

        true
    }

    private fun isPruningBlocked(): Boolean =
        pruningSuspended || WipeGuard.isWiping(context) || try {
            AppSecurityManager.isDecoyMode.value
        } catch (_: Exception) {
            true
        }

    private fun pruneOldestFiles(bytesToFree: Long) {
        val files = vaultDir.listFiles { file -> file.isFile && file.name.endsWith(".mp4") } ?: return
        val candidates = files.map { PruneCandidate(it.name, it.length(), it.lastModified()) }
        val chosen = selectPruneCandidates(candidates, bytesToFree, System.currentTimeMillis())
        var pruned = 0
        for (c in chosen) {
            if (isPruningBlocked()) break
            val f = File(vaultDir, c.name)
            if (f.delete()) {
                pruned++
                metaCache.remove(c.name)
                File(plainDir, c.name).delete()
            }
        }
        if (pruned > 0) {
            invalidateCaches()
            Log.i(TAG, "Pruned $pruned oldest recordings to respect quota")
        }
    }

    // ---------------------------------------------------------------------------------
    // Listing / metadata / thumbnails
    // ---------------------------------------------------------------------------------

    /**
     * Enumerate all recordings, photos, and audio files in the vault with metadata.
     */
    suspend fun getAllRecordings(): List<RecordingSegment> = withContext(Dispatchers.IO) {
        val files = vaultDir.listFiles { file -> file.isFile && isMediaName(file.name) } ?: emptyArray()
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
        val length = file.length()
        val mtime = file.lastModified()
        metaCache[file.name]?.let { c ->
            if (c.size == length && c.mtime == mtime) return buildVideoAudioSegment(file, c.durationMs, c.hasAudio)
        }
        val meta = readMetaOnce(file)
        if (meta != null) {
            val hasAudio = meta.hasAudio || file.name.endsWith(".m4a")
            metaCache[file.name] = CachedMeta(length, mtime, meta.durationMs, hasAudio)
            return buildVideoAudioSegment(file, meta.durationMs, hasAudio)
        }
        return buildVideoAudioSegment(file, 0L, file.name.endsWith(".m4a"))
    }

    /** Opens the file once: sealed files yield their embedded metadata, plain files go to the retriever. */
    private fun readMetaOnce(file: File): SealedMeta? {
        try {
            FileInputStream(file).use { input ->
                val magic = ByteArray(8)
                var read = 0
                while (read < magic.size) {
                    val n = input.read(magic, read, magic.size - read)
                    if (n < 0) break
                    read += n
                }
                if (SealedFormat.isSealed(magic, read)) {
                    val stream = SequenceInputStream(ByteArrayInputStream(magic, 0, read), input)
                    return SealedFormat.readMeta(stream, VaultCrypto.keyring)
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Could not read sealed metadata", e)
            return null
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO).equals("yes", ignoreCase = true)
            SealedMeta(durationMs, hasAudio)
        } catch (e: Exception) {
            Log.w(TAG, "Could not extract metadata", e)
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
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
     * At most two decode at a time and concurrent requests for the same file share one load.
     */
    suspend fun getThumbnail(file: File): Bitmap? {
        if (file.name.endsWith(".m4a")) return null
        val key = file.absolutePath + "|" + file.length() + "|" + file.lastModified()
        val mine = CompletableDeferred<Bitmap?>()
        val existing = thumbInflight.putIfAbsent(key, mine)
        if (existing != null) return existing.await()
        try {
            val bmp = thumbPermits.withPermit { withContext(Dispatchers.IO) { loadThumbnail(file) } }
            mine.complete(bmp)
            return bmp
        } catch (e: CancellationException) {
            mine.complete(null)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to extract thumbnail", e)
            mine.complete(null)
            return null
        } finally {
            thumbInflight.remove(key, mine)
        }
    }

    private fun loadThumbnail(file: File): Bitmap? {
        if (!SealedFormat.isSealed(file)) return createThumbnail(file)
        val thumb = FileInputStream(file).use { SealedFormat.readThumbnail(it, VaultCrypto.keyring) }
        if (thumb != null) return decodeSampled(thumb)
        if (!file.name.endsWith(".jpg", ignoreCase = true) || file.length() > MAX_INLINE_PHOTO_BYTES) return null
        // Photo sealed without a thumbnail: decrypt in memory and decode with sampling.
        val bytes = ByteArrayOutputStream().also { out ->
            FileInputStream(file).use { SealedFormat.unseal(it, out, VaultCrypto.keyring) }
        }.toByteArray()
        return decodeSampled(bytes)
    }

    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxDim <= 0) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(maxDim) }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        return MediaProcessor.applyMatrix(bitmap, MediaProcessor.readExifMatrix(bytes))
    }

    private fun createThumbnail(plain: File): Bitmap? {
        if (plain.name.endsWith(".jpg", ignoreCase = true)) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(plain.absolutePath, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim <= 0) return null
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(maxDim) }
            val bitmap = BitmapFactory.decodeFile(plain.absolutePath, opts) ?: return null
            return MediaProcessor.applyMatrix(bitmap, MediaProcessor.readExifMatrix(plain))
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
     * Encrypts a finished media file in place to the vault public key. Needs no PIN.
     * Blocking: call from a background thread. No-op when already sealed or missing.
     * The returned file has the same path; on failure the original plaintext file is kept.
     */
    fun sealMediaFile(file: File): File {
        if (!file.isFile || SealedFormat.isSealed(file)) return file
        if (WipeGuard.isWiping(context)) return file
        val tmp = File(file.parentFile, file.name + SEALING_SUFFIX)
        try {
            val recipient = VaultCrypto.publicKeyForSealing(context)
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
                    SealedFormat.sealV2(input, out, recipient, SealedMeta(durationMs, hasAudio), thumbBytes)
                    out.fd.sync()
                }
            }
            if (WipeGuard.isWiping(context)) {
                tmp.delete()
                return file
            }
            tmp.setLastModified(lastModified)
            if (!tmp.renameTo(file)) {
                throw IOException("rename failed")
            }
            File(plainDir, file.name).delete()
            metaCache.remove(file.name)
            statusCache = null
        } catch (e: Exception) {
            Log.w(TAG, "Sealing failed; file left unencrypted", e)
            tmp.delete()
        }
        return file
    }

    /**
     * Returns a readable plaintext file for [file]: the file itself when unsealed, otherwise a
     * decrypted copy in the private plaintext cache. Blocking. Fails while the vault is locked.
     */
    @Throws(IOException::class)
    fun plaintextFileBlocking(file: File): File {
        if (!SealedFormat.isSealed(file)) return file
        return decryptedCopy(file, plainDir)
    }

    suspend fun plaintextFile(file: File): File = withContext(Dispatchers.IO) { plaintextFileBlocking(file) }

    /** Decrypts (or, for plain files, copies) [file] into [dir]. */
    private fun decryptedCopy(file: File, dir: File): File {
        if (!SafeFiles.isInside(file, vaultDir)) throw IOException("Not a vault file")
        if (!VaultCrypto.isUnlocked() && SealedFormat.isSealed(file)) throw IOException("Vault is locked")
        synchronized(PLAIN_LOCK) {
            dir.mkdirs()
            val dest = File(dir, file.name)
            if (dest.isFile && dest.length() > 0L) {
                dest.setLastModified(System.currentTimeMillis())
                return dest
            }
            val part = File(dir, file.name + PART_SUFFIX)
            try {
                FileOutputStream(part).use { out -> copyPlainTo(file, out) }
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
     * With [keepRecentShares] share copies and EXPORT_* temp files from the last few minutes
     * survive so a share/open that just launched can still read them.
     */
    fun clearPlaintextCache(keepRecentShares: Boolean = false) {
        synchronized(PLAIN_LOCK) {
            plainDir.deleteRecursively()
            val now = System.currentTimeMillis()
            fun expired(f: File) = !keepRecentShares || now - f.lastModified() > SHARE_GRACE_MS
            context.cacheDir.listFiles { f -> f.isFile && f.name.startsWith(EXPORT_PREFIX) }?.forEach {
                if (expired(it)) it.delete()
            }
            File(thumbnailDir, "share").listFiles()?.forEach {
                if (expired(it)) it.deleteRecursively()
            }
        }
    }

    private fun copyPlainTo(file: File, out: OutputStream) {
        FileInputStream(file).use { input ->
            if (SealedFormat.isSealed(file)) {
                SealedFormat.unseal(input, out, VaultCrypto.keyring)
            } else {
                input.copyTo(out)
            }
        }
    }

    suspend fun deleteRecording(filePath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(filePath)
            if (file.exists() && SafeFiles.isInside(file, vaultDir)) {
                val deleted = file.delete()
                if (deleted) {
                    synchronized(PLAIN_LOCK) {
                        File(plainDir, file.name).delete()
                        File(shareDir, file.name).delete()
                    }
                    metaCache.remove(file.name)
                    statusCache = null
                    refreshPhotoCount()
                }
                deleted
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting vault file", e)
            false
        }
    }

    // ---------------------------------------------------------------------------------
    // Export / share
    // ---------------------------------------------------------------------------------

    /**
     * Exports video, photo, or audio to public storage directory using MediaStore.
     * Sealed files are decrypted on the fly; the exported copy is plaintext by design.
     */
    suspend fun exportToPublicStorage(recording: RecordingSegment): Uri? =
        exportFile(recording.fileName) { out -> copyPlainTo(recording.file, out) }

    private suspend fun exportFile(displayName: String, writer: (OutputStream) -> Unit): Uri? =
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

    /** Share copies always live in the FileProvider cache path; the vault itself is never exposed. */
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
        exportFile(file.name) { out -> copyPlainTo(file, out) }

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

    // ---------------------------------------------------------------------------------
    // Panic wipe
    // ---------------------------------------------------------------------------------

    /**
     * Fast first step of a panic wipe: persists the wipe flag (blocks capture and key creation)
     * and crypto-shreds every vault key. Returns true when the keys are verified gone.
     */
    fun destroyEncryptionKey(): Boolean {
        if (!WipeGuard.begin(context)) Log.e(TAG, "Wipe flag not persisted")
        val ok = VaultCrypto.destroyAllVerified(context)
        if (!ok) Log.e(TAG, "Vault key destruction not verified")
        return ok
    }

    /**
     * Irrevocably destroys the vault: stops capture, destroys keys, deletes vault files, decrypted
     * caches, thumbnails and MediaStore exports, then re-lists and verifies. The wipe flag stays set
     * (and the wipe re-runs on next launch) unless the result is [WipeResult.complete]. Blocking.
     */
    fun panicWipe(): WipeResult {
        val result = VaultWiper.wipe(context) { VaultWiper.deleteExportedCopies(context, exportRegistry) }
        _vaultPhotoCount.value = 0
        try {
            refreshPhotoCount()
        } catch (e: Exception) {
            Log.w(TAG, "Photo count refresh failed", e)
        }
        return result
    }

    suspend fun panicWipeSuspend(): WipeResult = withContext(Dispatchers.IO) { panicWipe() }

    /** Compatibility wrapper: number of vault entries deleted. Prefer [panicWipe]. */
    fun panicWipeAll(): Int = panicWipe().deletedFiles

    /** Compatibility wrapper: number of vault entries deleted. Prefer [panicWipeSuspend]. */
    suspend fun panicWipeAllSuspend(): Int = withContext(Dispatchers.IO) { panicWipe().deletedFiles }

    // ---------------------------------------------------------------------------------
    // Startup sweep
    // ---------------------------------------------------------------------------------

    private fun sweep() {
        val now = System.currentTimeMillis()
        val busy = VaultWiper.captureBusy()
        val entries = vaultDir.listFiles()?.filter { it.isFile } ?: emptyList()
        for (f in entries) {
            val name = f.name
            val isTemp = TEMP_SUFFIXES.any { name.endsWith(it) }
            if (isTemp) {
                if (now - f.lastModified() > ACTIVE_FILE_GRACE_MS) f.delete()
                continue
            }
            if (!busy && isMediaName(name) && now - f.lastModified() > ACTIVE_FILE_GRACE_MS &&
                !SealedFormat.isSealed(f)
            ) {
                sealMediaFile(f)
            }
        }
        synchronized(PLAIN_LOCK) {
            File(context.cacheDir, PLAIN_DIR).deleteRecursively()
            File(thumbnailDir, "share").listFiles { f -> f.name.endsWith(PART_SUFFIX) }?.forEach { it.delete() }
        }
        clearPlaintextCache(keepRecentShares = true)
        statusCache = null
    }

    companion object {
        private const val TAG = "StorageRepository"
        private const val THUMB_PX = 256
        private const val SHARE_GRACE_MS = 5 * 60 * 1000L
        private const val STATUS_TTL_MS = 3_000L
        private const val MAX_INLINE_PHOTO_BYTES = 40L * 1024 * 1024

        /** Files touched more recently than this may still be written by an active capture. */
        internal const val ACTIVE_FILE_GRACE_MS = 2 * 60 * 1000L

        internal const val VAULT_DIR = "safety_vault"
        internal const val PLAIN_DIR = "vault_plain"
        internal const val THUMB_DIR = "vault_thumbnails"
        internal const val EXPORT_PREFIX = "EXPORT_"
        internal const val SEALING_SUFFIX = ".sealing"
        internal const val PART_SUFFIX = ".part"
        private val TEMP_SUFFIXES = listOf(SEALING_SUFFIX, PART_SUFFIX, VaultMigrator.TEMP_SUFFIX)

        internal val PLAIN_LOCK = Any()

        /** While true, quota pruning never deletes anything (set for decoy or restricted sessions). */
        @Volatile
        @JvmStatic
        var pruningSuspended: Boolean = false

        @Volatile
        private var statusCache: StorageStatus? = null

        @Volatile
        private var statusCacheAt: Long = 0L

        private class CachedMeta(val size: Long, val mtime: Long, val durationMs: Long, val hasAudio: Boolean)

        private val metaCache = ConcurrentHashMap<String, CachedMeta>()
        private val thumbPermits = Semaphore(2)
        private val thumbInflight = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()
        private val swept = AtomicBoolean(false)

        fun vaultDirOf(context: Context): File =
            File(context.applicationContext.filesDir, VAULT_DIR).also { if (!it.exists()) it.mkdirs() }

        fun isMediaName(name: String): Boolean =
            name.endsWith(".mp4") || name.endsWith(".jpg") || name.endsWith(".m4a")

        internal fun invalidateCaches() {
            statusCache = null
            metaCache.clear()
        }

        internal fun sampleSizeFor(maxDim: Int, target: Int = THUMB_PX): Int {
            var sample = 1
            while (maxDim / (sample * 2) >= target) sample *= 2
            return sample
        }

        /**
         * Oldest first until [bytesToFree] is reached. Files modified within
         * [ACTIVE_FILE_GRACE_MS] of [now] are never chosen (they may be recording).
         */
        internal fun selectPruneCandidates(
            candidates: List<PruneCandidate>,
            bytesToFree: Long,
            now: Long
        ): List<PruneCandidate> {
            if (bytesToFree <= 0) return emptyList()
            val chosen = ArrayList<PruneCandidate>()
            var freed = 0L
            for (c in candidates.sortedWith(compareBy<PruneCandidate> { it.lastModified }.thenBy { it.name })) {
                if (freed >= bytesToFree) break
                if (now - c.lastModified < ACTIVE_FILE_GRACE_MS) continue
                chosen.add(c)
                freed += c.length
            }
            return chosen
        }

        /**
         * Run once per process at app start (IO): resumes an interrupted panic wipe, otherwise seals
         * leftover plaintext media, deletes stale *.sealing / *.part / *.migrating temp files and
         * clears the plaintext cache.
         */
        suspend fun startupSweep(context: Context) = withContext(Dispatchers.IO) {
            if (!swept.compareAndSet(false, true)) return@withContext
            try {
                if (WipeGuard.isWiping(context)) {
                    resumePendingWipe(context)
                    return@withContext
                }
                StorageRepository(context.applicationContext, PreferencesRepository(context.applicationContext)).sweep()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Startup sweep failed", e)
            }
        }

        internal fun resetStartupSweepForTesting() {
            swept.set(false)
        }

        /** Re-runs a panic wipe whose flag is still set. Returns null when no wipe was pending. */
        suspend fun resumePendingWipe(context: Context): WipeResult? = withContext(Dispatchers.IO) {
            if (!WipeGuard.isWiping(context)) return@withContext null
            StorageRepository(context.applicationContext, PreferencesRepository(context.applicationContext)).panicWipe()
        }
    }
}
