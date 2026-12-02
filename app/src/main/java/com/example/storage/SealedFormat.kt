package com.example.storage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small plaintext facts about a sealed media file, stored encrypted inside the file. */
data class SealedMeta(val durationMs: Long, val hasAudio: Boolean)

/**
 * On-disk container for encrypted vault media (AES-256-GCM, chunked).
 *
 * Layout:
 *   MAGIC(8) | chunkSize:int
 *   record(meta)  AAD "M"   -> durationMs:long, hasAudio:byte
 *   record(thumb) AAD "T"   -> JPEG bytes (may be empty)
 *   record(data)* AAD "D"+index+lastFlag, each up to chunkSize plaintext bytes
 * where record = ciphertextLength:int | iv(12) | ciphertext+tag.
 *
 * Pure javax.crypto: the key is supplied by the caller (Android Keystore in production).
 */
object SealedFormat {
    private val MAGIC = byteArrayOf(
        'S'.code.toByte(), 'G'.code.toByte(), 'S'.code.toByte(), 'E'.code.toByte(),
        'A'.code.toByte(), 'L'.code.toByte(), '0'.code.toByte(), '1'.code.toByte()
    )
    const val DEFAULT_CHUNK_SIZE = 1024 * 1024
    private const val MAX_CHUNK_SIZE = 16 * 1024 * 1024
    private const val MAX_AUX_RECORD = 4 * 1024 * 1024
    private const val IV_LEN = 12
    private const val TAG_BYTES = 16
    private const val TRANSFORM = "AES/GCM/NoPadding"

    fun isSealed(header: ByteArray, length: Int = header.size): Boolean {
        if (length < MAGIC.size) return false
        for (i in MAGIC.indices) if (header[i] != MAGIC[i]) return false
        return true
    }

    fun isSealed(file: File): Boolean {
        if (!file.isFile || file.length() < MAGIC.size) return false
        return try {
            FileInputStream(file).use { input ->
                val buf = ByteArray(MAGIC.size)
                var read = 0
                while (read < buf.size) {
                    val n = input.read(buf, read, buf.size - read)
                    if (n < 0) break
                    read += n
                }
                isSealed(buf, read)
            }
        } catch (_: IOException) {
            false
        }
    }

    fun seal(
        input: InputStream,
        output: OutputStream,
        key: SecretKey,
        meta: SealedMeta,
        thumbnail: ByteArray?,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ) {
        require(chunkSize in 1..MAX_CHUNK_SIZE)
        val out = DataOutputStream(output)
        out.write(MAGIC)
        out.writeInt(chunkSize)

        val metaBytes = ByteArrayOutputStream().also {
            DataOutputStream(it).apply {
                writeLong(meta.durationMs)
                writeByte(if (meta.hasAudio) 1 else 0)
            }
        }.toByteArray()
        writeRecord(out, key, AAD_META, metaBytes, 0, metaBytes.size)
        val thumb = thumbnail ?: ByteArray(0)
        writeRecord(out, key, AAD_THUMB, thumb, 0, thumb.size)

        val pb = PushbackInputStream(input, 1)
        val buf = ByteArray(chunkSize)
        var index = 0L
        while (true) {
            val n = readFully(pb, buf)
            var last = n < chunkSize
            if (!last) {
                val peek = pb.read()
                if (peek == -1) last = true else pb.unread(peek)
            }
            writeRecord(out, key, dataAad(index, last), buf, 0, n)
            index++
            if (last) break
        }
        out.flush()
    }

    fun readMeta(input: InputStream, key: SecretKey): SealedMeta {
        val din = DataInputStream(input)
        readHeader(din)
        val bytes = readRecord(din, key, AAD_META, MAX_AUX_RECORD)
        val d = DataInputStream(ByteArrayInputStream(bytes))
        return SealedMeta(d.readLong(), d.readByte().toInt() != 0)
    }

    /** Returns the embedded thumbnail JPEG or null when none was stored. */
    fun readThumbnail(input: InputStream, key: SecretKey): ByteArray? {
        val din = DataInputStream(input)
        readHeader(din)
        readRecord(din, key, AAD_META, MAX_AUX_RECORD)
        val thumb = readRecord(din, key, AAD_THUMB, MAX_AUX_RECORD)
        return if (thumb.isEmpty()) null else thumb
    }

    /** Decrypts the media payload. Throws on tampering or truncation. */
    fun unseal(input: InputStream, output: OutputStream, key: SecretKey) {
        val pb = PushbackInputStream(input, 1)
        val din = DataInputStream(pb)
        val chunkSize = readHeader(din)
        readRecord(din, key, AAD_META, MAX_AUX_RECORD)
        readRecord(din, key, AAD_THUMB, MAX_AUX_RECORD)
        var index = 0L
        while (true) {
            // A record is "last" iff nothing follows it; peek after reading it.
            val plain = readRecordDeferred(din, pb, key, index, chunkSize + TAG_BYTES)
            output.write(plain.data)
            index++
            if (plain.last) break
        }
        output.flush()
    }

    private class DataRecord(val data: ByteArray, val last: Boolean)

    private fun readRecordDeferred(
        din: DataInputStream,
        pb: PushbackInputStream,
        key: SecretKey,
        index: Long,
        maxLen: Int
    ): DataRecord {
        val n = din.readInt()
        if (n < TAG_BYTES || n > maxLen) throw IOException("Corrupt sealed record")
        val iv = ByteArray(IV_LEN)
        din.readFully(iv)
        val ct = ByteArray(n)
        din.readFully(ct)
        val peek = pb.read()
        val last = peek == -1
        if (!last) pb.unread(peek)
        return DataRecord(decrypt(key, iv, dataAad(index, last), ct), last)
    }

    private fun readHeader(din: DataInputStream): Int {
        val magic = ByteArray(MAGIC.size)
        din.readFully(magic)
        if (!isSealed(magic)) throw IOException("Not a sealed file")
        val chunkSize = din.readInt()
        if (chunkSize !in 1..MAX_CHUNK_SIZE) throw IOException("Corrupt sealed header")
        return chunkSize
    }

    private fun writeRecord(
        out: DataOutputStream,
        key: SecretKey,
        aad: ByteArray,
        plain: ByteArray,
        off: Int,
        len: Int
    ) {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plain, off, len)
        val iv = cipher.iv
        if (iv == null || iv.size != IV_LEN) throw IOException("Unexpected IV length")
        out.writeInt(ct.size)
        out.write(iv)
        out.write(ct)
    }

    private fun readRecord(din: DataInputStream, key: SecretKey, aad: ByteArray, maxLen: Int): ByteArray {
        val n = din.readInt()
        if (n < TAG_BYTES || n > maxLen) throw IOException("Corrupt sealed record")
        val iv = ByteArray(IV_LEN)
        din.readFully(iv)
        val ct = ByteArray(n)
        din.readFully(ct)
        return decrypt(key, iv, aad, ct)
    }

    private fun decrypt(key: SecretKey, iv: ByteArray, aad: ByteArray, ct: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ct)
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private val AAD_META = byteArrayOf('M'.code.toByte())
    private val AAD_THUMB = byteArrayOf('T'.code.toByte())

    private fun dataAad(index: Long, last: Boolean): ByteArray {
        val bytes = ByteArray(10)
        bytes[0] = 'D'.code.toByte()
        for (i in 0 until 8) bytes[1 + i] = (index ushr (56 - 8 * i)).toByte()
        bytes[9] = if (last) 1 else 0
        return bytes
    }
}
