package com.example.storage

import android.content.Context
import android.provider.MediaStore
import android.util.Log
import com.example.audio.EmergencyAudioRecordingController
import com.example.camera.EmergencyPhotoCaptureController
import com.example.camera.PhotoCaptureState
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import java.io.File

/** Outcome of a panic wipe. [complete] is true only when everything was verified gone. */
data class WipeResult(
    val deletedFiles: Int,
    /** Names (not paths) of vault entries that could not be deleted. */
    val remainingFiles: List<String>,
    val keysDestroyed: Boolean,
    val cachesCleared: Boolean,
    val captureStopped: Boolean,
    /** MediaStore copies the app exported. Not part of [complete]: the user may have moved them. */
    val exportsCleared: Boolean
) {
    val complete: Boolean
        get() = remainingFiles.isEmpty() && keysDestroyed && cachesCleared && captureStopped
}

/** Panic wipe: sets the persistent flag, stops capture, destroys keys, deletes and verifies. */
internal object VaultWiper {
    private const val TAG = "VaultWiper"
    private const val CAPTURE_STOP_TIMEOUT_MS = 6_000L
    private const val VERIFY_PASSES = 3
    private const val VERIFY_DELAY_MS = 400L

    private val wipeLock = Any()

    fun captureBusy(): Boolean {
        val recBusy = !isIdle(RecordingSessionController.recordingState.value)
        val audioBusy = EmergencyAudioRecordingController.isRecording.value
        val photoBusy = EmergencyPhotoCaptureController.photoCaptureState.value is PhotoCaptureState.Capturing
        return recBusy || audioBusy || photoBusy
    }

    private fun stopCapture(app: Context) {
        val rec = RecordingSessionController.recordingState.value
        if (RecordingSessionController.isServiceRunning.value || !isIdle(rec)) {
            try {
                RecordingSessionController.stopRecording(app, "panic")
            } catch (e: Exception) {
                Log.w(TAG, "Stop video failed", e)
            }
        }
        try {
            EmergencyAudioRecordingController.stopRecording(app)
        } catch (e: Exception) {
            Log.w(TAG, "Stop audio failed", e)
        }
        if (EmergencyPhotoCaptureController.isServiceRunning.value ||
            EmergencyPhotoCaptureController.photoCaptureState.value is PhotoCaptureState.Capturing
        ) {
            try {
                EmergencyPhotoCaptureController.stopPhotoCapture(app, "panic")
            } catch (e: Exception) {
                Log.w(TAG, "Stop photo failed", e)
            }
        }
    }

    private fun isIdle(rec: RecordingState): Boolean =
        rec is RecordingState.Idle || rec is RecordingState.Completed || rec is RecordingState.Error

    fun wipe(context: Context, exportCleaner: () -> Boolean): WipeResult = synchronized(wipeLock) {
        val app = context.applicationContext
        if (!WipeGuard.begin(app)) Log.e(TAG, "Wipe flag not persisted")

        stopCapture(app)

        val keysDestroyed = VaultCrypto.destroyAllVerified(app)
        if (!keysDestroyed) Log.e(TAG, "Key destruction not verified")

        val deadline = System.currentTimeMillis() + CAPTURE_STOP_TIMEOUT_MS
        var deleted = deleteVaultEntries(app)
        while (captureBusy() && System.currentTimeMillis() < deadline) {
            sleepQuietly(150)
            deleted += deleteVaultEntries(app)
        }
        val captureStopped = !captureBusy()
        if (!captureStopped) Log.e(TAG, "Capture still running after wipe timeout")

        // A capture that was finishing may still write its last file; re-list a few times.
        repeat(VERIFY_PASSES) {
            sleepQuietly(VERIFY_DELAY_MS)
            deleted += deleteVaultEntries(app)
        }

        val cachesCleared = clearCaches(app)
        val exportsCleared = try {
            exportCleaner()
        } catch (e: Exception) {
            Log.w(TAG, "Export cleanup failed", e)
            false
        }

        val remaining = StorageRepository.vaultDirOf(app).list()?.toList().orEmpty()
        // Keys are re-checked last: nothing may have recreated them.
        val keysStillGone = keysDestroyed && VaultCrypto.destroyAllVerified(app)
        StorageRepository.invalidateCaches()
        val result = WipeResult(deleted, remaining, keysStillGone, cachesCleared, captureStopped, exportsCleared)
        if (result.complete) {
            if (!WipeGuard.finish(app)) Log.e(TAG, "Wipe verified but flag could not be cleared")
        } else {
            Log.e(TAG, "Wipe incomplete: remaining=${remaining.size} keys=$keysStillGone caches=$cachesCleared capture=$captureStopped")
        }
        result
    }

    private fun deleteVaultEntries(context: Context): Int {
        var count = 0
        StorageRepository.vaultDirOf(context).listFiles()?.forEach { f ->
            val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
            if (ok) count++
        }
        return count
    }

    private fun clearCaches(context: Context): Boolean {
        var ok = true
        synchronized(StorageRepository.PLAIN_LOCK) {
            for (dir in listOf(File(context.cacheDir, StorageRepository.PLAIN_DIR), File(context.cacheDir, StorageRepository.THUMB_DIR))) {
                if (dir.exists() && !dir.deleteRecursively()) ok = false
                if (dir.exists()) ok = false
            }
            context.cacheDir.listFiles { f -> f.name.startsWith(StorageRepository.EXPORT_PREFIX) }?.forEach {
                if (!it.delete() && it.exists()) ok = false
            }
        }
        return ok
    }

    /** Deletes MediaStore copies made by the app. Returns false when any delete failed. */
    fun deleteExportedCopies(context: Context, registry: ExportRegistry): Boolean {
        val resolver = context.contentResolver
        var ok = true
        for (uri in registry.all()) {
            try {
                resolver.delete(uri, null, null)
            } catch (e: Exception) {
                ok = false
                Log.w(TAG, "Export delete failed", e)
            }
        }
        registry.clear()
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
            } catch (e: Exception) {
                ok = false
                Log.w(TAG, "Export sweep failed", e)
            }
        }
        return ok
    }

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
