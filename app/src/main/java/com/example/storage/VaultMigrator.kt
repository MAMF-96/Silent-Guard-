package com.example.storage

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Re-seals version 1 vault files to version 2 after an unlock. Each file is written to a temp
 * file, verified by decrypting it again, and atomically renamed over the original. The old
 * Keystore key is deleted only when no version 1 file remains.
 */
internal object VaultMigrator {
    private const val TAG = "VaultMigrator"
    const val TEMP_SUFFIX = ".migrating"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)

    fun schedule(context: Context) {
        if (VaultCrypto.legacyKeyOrNull() == null) return
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                migrate(app, StorageRepository.vaultDirOf(app))
            } catch (e: Exception) {
                Log.w(TAG, "Migration stopped", e)
            } finally {
                running.set(false)
            }
        }
    }

    /** Migrates every version 1 file in [vaultDir]. Returns how many files were migrated. */
    @Synchronized
    fun migrate(context: Context, vaultDir: File): Int {
        if (VaultCrypto.legacyKeyOrNull() == null) return 0
        var migrated = 0
        var failures = 0
        val files = vaultDir.listFiles { f -> f.isFile && StorageRepository.isMediaName(f.name) } ?: return 0
        for (file in files) {
            if (!VaultCrypto.isUnlocked() || WipeGuard.isWiping(context)) return migrated
            if (SealedFormat.version(file) != SealedFormat.VERSION_1) continue
            try {
                if (migrateFile(context, file)) migrated++ else failures++
            } catch (e: Exception) {
                failures++
                Log.w(TAG, "File migration failed; original kept", e)
            }
        }
        if (failures == 0 && VaultCrypto.isUnlocked() && !WipeGuard.isWiping(context)) {
            val remaining = vaultDir.listFiles { f -> f.isFile && StorageRepository.isMediaName(f.name) }
                ?.count { SealedFormat.version(it) == SealedFormat.VERSION_1 } ?: 0
            if (remaining == 0) {
                if (VaultCrypto.deleteLegacyKey()) {
                    Log.i(TAG, "Legacy vault key removed")
                } else {
                    Log.e(TAG, "Legacy vault key could not be removed")
                }
            }
        }
        if (migrated > 0) StorageRepository.invalidateCaches()
        return migrated
    }

    private fun migrateFile(context: Context, file: File): Boolean {
        val tmp = File(file.parentFile, file.name + TEMP_SUFFIX)
        val originalLength = file.length()
        val originalMtime = file.lastModified()
        try {
            val recipient = VaultCrypto.publicKeyForSealing(context)
            val sourceDigest = MessageDigest.getInstance("SHA-256")
            var meta: SealedMeta? = null
            FileInputStream(file).use { raw ->
                SealedFormat.UnsealingInputStream(raw, VaultCrypto.keyring).use { plain ->
                    meta = plain.meta
                    FileOutputStream(tmp).use { out ->
                        SealedFormat.sealV2(DigestInputStream(plain, sourceDigest), out, recipient, plain.meta, plain.thumbnail)
                        out.fd.sync()
                    }
                }
            }
            // Verify the new file decrypts to the same bytes before replacing the original.
            val checkDigest = MessageDigest.getInstance("SHA-256")
            FileInputStream(tmp).use { raw ->
                SealedFormat.UnsealingInputStream(raw, VaultCrypto.keyring).use { plain ->
                    if (plain.meta != meta) throw IOException("Metadata mismatch")
                    drain(DigestInputStream(plain, checkDigest))
                }
            }
            if (!MessageDigest.isEqual(sourceDigest.digest(), checkDigest.digest())) {
                throw IOException("Verification mismatch")
            }
            if (WipeGuard.isWiping(context)) throw WipeInProgressException()
            // Skip if the original was deleted or changed meanwhile.
            if (!file.isFile || file.length() != originalLength || file.lastModified() != originalMtime) {
                tmp.delete()
                return false
            }
            tmp.setLastModified(originalMtime)
            if (!tmp.renameTo(file)) throw IOException("rename failed")
            return true
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    private fun drain(input: InputStream) {
        val buf = ByteArray(64 * 1024)
        while (input.read(buf) >= 0) { /* digest only */ }
    }
}
