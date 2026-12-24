package com.example.storage

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Small file helpers shared by the storage layer. */
internal object SafeFiles {

    /** Writes [bytes] to [target] via a synced temp file and rename, so readers never see a partial file. */
    @Throws(IOException::class)
    fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) throw IOException("rename failed")
        } catch (e: IOException) {
            tmp.delete()
            throw e
        }
    }

    fun readOrNull(file: File): ByteArray? = try {
        if (file.isFile) file.readBytes() else null
    } catch (_: IOException) {
        null
    }

    /** True when [file] resolves to a path strictly inside [dir] (symlinks and ".." resolved). */
    fun isInside(file: File, dir: File): Boolean = try {
        val base = dir.canonicalPath + File.separator
        file.canonicalPath.startsWith(base)
    } catch (_: IOException) {
        false
    }
}
