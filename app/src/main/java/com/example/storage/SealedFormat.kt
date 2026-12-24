package com.example.storage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInput
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.GeneralSecurityException
import java.security.PublicKey
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Small plaintext facts about a sealed media file, stored encrypted inside the file. */
data class SealedMeta(val durationMs: Long, val hasAudio: Boolean)

/** Supplies the keys needed to open sealed files. Throws [IOException] when a key is unavailable. */
interface SealedKeyring {
    /** Keystore AES key used by version 1 files. */
    @Throws(IOException::class)
    fun legacyKey(): SecretKey

    /** Unwraps the per-file key of a version 2 file. */
    @Throws(IOException::class)
    fun fileKey(header: SealedFormat.V2KeyHeader): SecretKey

    companion object {
        /** Keyring that only opens version 1 files sealed with [key]. */
        fun legacyOnly(key: SecretKey): SealedKeyring = object : SealedKeyring {
            override fun legacyKey(): SecretKey = key
            override fun fileKey(header: SealedFormat.V2KeyHeader): SecretKey =
                throw IOException("No private key available")
        }
    }
}

/**
 * On-disk container for encrypted vault media (AES-256-GCM, chunked).
 *
 * Version 1 ("SGSEAL01"), key is a Keystore AES key:
 *   MAGIC(8) | chunkSize:int
 * Version 2 ("SGSEAL02"), random per-file key encrypted to the vault public key:
 *   MAGIC(8) | chunkSize:int | keyId(8) | ephPubLen:u16 | ephPub | wrapIv(12) | wrappedLen:u16 | wrappedKey
 *   The wrap is authenticated with every header byte before wrapIv as AAD.
 * Both versions continue with:
 *   record(meta)  AAD "M"   -> durationMs:long, hasAudio:byte
 *   record(thumb) AAD "T"   -> JPEG bytes (may be empty)
 *   record(data)* AAD "D"+index+lastFlag; every record but the last holds exactly chunkSize bytes
 * where record = ciphertextLength:int | iv(12) | ciphertext+tag.
 */
object SealedFormat {
    private val MAGIC_V1 = "SGSEAL01".toByteArray(Charsets.US_ASCII)
    private val MAGIC_V2 = "SGSEAL02".toByteArray(Charsets.US_ASCII)
    private const val MAGIC_LEN = 8
    const val DEFAULT_CHUNK_SIZE = 1024 * 1024
    private const val MAX_CHUNK_SIZE = 16 * 1024 * 1024
    private const val MAX_AUX_RECORD = 4 * 1024 * 1024
    private const val MAX_EPH_PUB = 256
    private const val MAX_WRAPPED = 128
    private const val IV_LEN = 12
    private const val TAG_BYTES = 16
    /** Bytes a data record adds to its plaintext: length int + iv + tag. */
    const val RECORD_OVERHEAD = 4 + IV_LEN + TAG_BYTES
    private const val TRANSFORM = "AES/GCM/NoPadding"

    const val VERSION_NONE = 0
    const val VERSION_1 = 1
    const val VERSION_2 = 2

    /** Key material from a version 2 header. [aad] is the authenticated header prefix. */
    class V2KeyHeader(val keyId: ByteArray, val wrapped: WrappedFileKey, val aad: ByteArray)

    /** Parsed header: format version, chunk size, resolved content key, and header byte length. */
    class Header(val version: Int, val chunkSize: Int, val key: SecretKey, val length: Int)

    fun version(header: ByteArray, length: Int = header.size): Int {
        if (length < MAGIC_LEN) return VERSION_NONE
        if (matches(header, MAGIC_V1)) return VERSION_1
        if (matches(header, MAGIC_V2)) return VERSION_2
        return VERSION_NONE
    }

    private fun matches(header: ByteArray, magic: ByteArray): Boolean {
        for (i in magic.indices) if (header[i] != magic[i]) return false
        return true
    }

    fun isSealed(header: ByteArray, length: Int = header.size): Boolean = version(header, length) != VERSION_NONE

    fun version(file: File): Int {
        if (!file.isFile || file.length() < MAGIC_LEN) return VERSION_NONE
        return try {
            FileInputStream(file).use { input ->
                val buf = ByteArray(MAGIC_LEN)
                val read = readFully(input, buf, 0, buf.size)
                version(buf, read)
            }
        } catch (_: IOException) {
            VERSION_NONE
        }
    }

    fun isSealed(file: File): Boolean = version(file) != VERSION_NONE

    // ---------------------------------------------------------------------------------
    // Writing
    // ---------------------------------------------------------------------------------

    /** Writes a version 1 file. Kept for compatibility tests; new files use [sealV2]. */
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
        out.write(MAGIC_V1)
        out.writeInt(chunkSize)
        writeBody(input, out, RecordWriter(key, explicitIv = false), meta, thumbnail, chunkSize)
    }

    /** Writes a version 2 file whose random content key is encrypted to [recipient]. */
    fun sealV2(
        input: InputStream,
        output: OutputStream,
        recipient: PublicKey,
        meta: SealedMeta,
        thumbnail: ByteArray?,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ) {
        require(chunkSize in 1..MAX_CHUNK_SIZE)
        val fileKey = VaultKeyCodec.randomBytes(VaultKeyCodec.FILE_KEY_BYTES)
        try {
            val keyId = VaultKeyCodec.keyId(recipient.encoded)
            val wrapped = VaultKeyCodec.wrapFileKey(fileKey, recipient) { ephPub ->
                if (ephPub.size > MAX_EPH_PUB) throw IOException("Unexpected public key size")
                v2Aad(chunkSize, keyId, ephPub)
            }
            sealV2WithWrap(input, output, fileKey, keyId, wrapped, meta, thumbnail, chunkSize)
        } finally {
            fileKey.fill(0)
        }
    }

    private fun sealV2WithWrap(
        input: InputStream,
        output: OutputStream,
        fileKey: ByteArray,
        keyId: ByteArray,
        wrapped: WrappedFileKey,
        meta: SealedMeta,
        thumbnail: ByteArray?,
        chunkSize: Int
    ) {
        if (wrapped.wrapped.size > MAX_WRAPPED) throw IOException("Unexpected wrapped key size")
        val out = DataOutputStream(output)
        out.write(v2Aad(chunkSize, keyId, wrapped.ephemeralPublic))
        out.write(wrapped.iv)
        out.writeShort(wrapped.wrapped.size)
        out.write(wrapped.wrapped)
        val key = SecretKeySpec(fileKey, "AES")
        writeBody(input, out, RecordWriter(key, explicitIv = true), meta, thumbnail, chunkSize)
    }

    private fun v2Aad(chunkSize: Int, keyId: ByteArray, ephPub: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream(MAGIC_LEN + 4 + keyId.size + 2 + ephPub.size)
        DataOutputStream(bos).apply {
            write(MAGIC_V2)
            writeInt(chunkSize)
            write(keyId)
            writeShort(ephPub.size)
            write(ephPub)
        }
        return bos.toByteArray()
    }

    private fun writeBody(
        input: InputStream,
        out: DataOutputStream,
        writer: RecordWriter,
        meta: SealedMeta,
        thumbnail: ByteArray?,
        chunkSize: Int
    ) {
        val metaBytes = ByteArrayOutputStream().also {
            DataOutputStream(it).apply {
                writeLong(meta.durationMs)
                writeByte(if (meta.hasAudio) 1 else 0)
            }
        }.toByteArray()
        writer.write(out, AAD_META, metaBytes, 0, metaBytes.size)
        val thumb = thumbnail ?: ByteArray(0)
        if (thumb.size > MAX_AUX_RECORD - TAG_BYTES) throw IOException("Thumbnail too large")
        writer.write(out, AAD_THUMB, thumb, 0, thumb.size)

        // Double buffering: the next chunk is read before the current one is written, so the
        // last chunk is known without peeking at the stream.
        var cur = ByteArray(chunkSize)
        var next = ByteArray(chunkSize)
        val aad = ByteArray(10)
        var n = readFully(input, cur, 0, chunkSize)
        var index = 0L
        while (true) {
            var nextN = 0
            val last = if (n < chunkSize) {
                true
            } else {
                nextN = readFully(input, next, 0, chunkSize)
                nextN == 0
            }
            fillDataAad(aad, index, last)
            writer.write(out, aad, cur, 0, n)
            index++
            if (last) break
            val t = cur
            cur = next
            next = t
            n = nextN
        }
        out.flush()
        cur.fill(0)
        next.fill(0)
    }

    /** Reuses one Cipher and one output buffer for every record of a stream. */
    private class RecordWriter(private val key: SecretKey, private val explicitIv: Boolean) {
        private val cipher: Cipher = Cipher.getInstance(TRANSFORM)
        private var outBuf = ByteArray(0)

        fun write(out: DataOutputStream, aad: ByteArray, plain: ByteArray, off: Int, len: Int) {
            if (explicitIv) {
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, VaultKeyCodec.randomBytes(IV_LEN)))
            } else {
                cipher.init(Cipher.ENCRYPT_MODE, key)
            }
            val iv = cipher.iv
            if (iv == null || iv.size != IV_LEN) throw IOException("Unexpected IV length")
            cipher.updateAAD(aad)
            val need = cipher.getOutputSize(len)
            if (outBuf.size < need) outBuf = ByteArray(need)
            val ctLen = cipher.doFinal(plain, off, len, outBuf, 0)
            out.writeInt(ctLen)
            out.write(iv)
            out.write(outBuf, 0, ctLen)
        }
    }

    // ---------------------------------------------------------------------------------
    // Reading (streaming)
    // ---------------------------------------------------------------------------------

    /** Parses the header of either version and resolves the content key via [keyring]. */
    @Throws(IOException::class)
    fun readHeader(input: DataInput, keyring: SealedKeyring): Header {
        val magic = ByteArray(MAGIC_LEN)
        input.readFully(magic)
        val version = version(magic)
        val chunkSize = input.readInt()
        if (chunkSize !in 1..MAX_CHUNK_SIZE) throw IOException("Corrupt sealed header")
        return when (version) {
            VERSION_1 -> Header(VERSION_1, chunkSize, keyring.legacyKey(), MAGIC_LEN + 4)
            VERSION_2 -> {
                val keyId = ByteArray(8)
                input.readFully(keyId)
                val ephLen = input.readUnsignedShort()
                if (ephLen !in 1..MAX_EPH_PUB) throw IOException("Corrupt sealed header")
                val eph = ByteArray(ephLen)
                input.readFully(eph)
                val iv = ByteArray(IV_LEN)
                input.readFully(iv)
                val wrappedLen = input.readUnsignedShort()
                if (wrappedLen !in TAG_BYTES..MAX_WRAPPED) throw IOException("Corrupt sealed header")
                val wrapped = ByteArray(wrappedLen)
                input.readFully(wrapped)
                val kh = V2KeyHeader(keyId, WrappedFileKey(eph, iv, wrapped), v2Aad(chunkSize, keyId, eph))
                val length = MAGIC_LEN + 4 + 8 + 2 + ephLen + IV_LEN + 2 + wrappedLen
                Header(VERSION_2, chunkSize, keyring.fileKey(kh), length)
            }
            else -> throw IOException("Not a sealed file")
        }
    }

    @Throws(IOException::class)
    fun readMeta(input: InputStream, keyring: SealedKeyring): SealedMeta {
        val din = DataInputStream(input)
        val header = readHeader(din, keyring)
        val reader = RecordReader(header.key)
        return decodeMeta(reader.readAux(din, AAD_META))
    }

    fun readMeta(input: InputStream, key: SecretKey): SealedMeta = readMeta(input, SealedKeyring.legacyOnly(key))

    /** Returns the embedded thumbnail JPEG or null when none was stored. */
    @Throws(IOException::class)
    fun readThumbnail(input: InputStream, keyring: SealedKeyring): ByteArray? {
        val din = DataInputStream(input)
        val header = readHeader(din, keyring)
        val reader = RecordReader(header.key)
        reader.readAux(din, AAD_META)
        val thumb = reader.readAux(din, AAD_THUMB)
        return if (thumb.isEmpty()) null else thumb
    }

    fun readThumbnail(input: InputStream, key: SecretKey): ByteArray? =
        readThumbnail(input, SealedKeyring.legacyOnly(key))

    /** Decrypts the media payload. Throws on tampering, reordering or truncation. */
    @Throws(IOException::class)
    fun unseal(input: InputStream, output: OutputStream, keyring: SealedKeyring) {
        UnsealingInputStream(input, keyring).use { plain ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = plain.read(buf, 0, buf.size)
                if (n < 0) break
                output.write(buf, 0, n)
            }
        }
        output.flush()
    }

    fun unseal(input: InputStream, output: OutputStream, key: SecretKey) =
        unseal(input, output, SealedKeyring.legacyOnly(key))

    private fun decodeMeta(bytes: ByteArray): SealedMeta {
        val d = DataInputStream(ByteArrayInputStream(bytes))
        return SealedMeta(d.readLong(), d.readByte().toInt() != 0)
    }

    /**
     * Streams the plaintext payload of a sealed file. [meta] and [thumbnail] are available right
     * after construction. Closing this stream closes [source].
     */
    class UnsealingInputStream(private val source: InputStream, keyring: SealedKeyring) : InputStream() {
        private val din = DataInputStream(source)
        private val header = readHeader(din, keyring)
        private val reader = RecordReader(header.key)
        val meta: SealedMeta = decodeMeta(reader.readAux(din, AAD_META))
        val thumbnail: ByteArray? = reader.readAux(din, AAD_THUMB).let { if (it.isEmpty()) null else it }
        private val chunkSize = header.chunkSize
        private val ct = ByteArray(chunkSize + TAG_BYTES)
        private val plain = ByteArray(chunkSize + TAG_BYTES)
        private val iv = ByteArray(IV_LEN)
        private val aad = ByteArray(10)
        private var plainLen = 0
        private var plainPos = 0
        private var index = 0L
        private var finished = false
        private var pendingLen: Int = readFirstLength()

        private fun readFirstLength(): Int = try {
            din.readInt()
        } catch (e: EOFException) {
            throw IOException("Truncated sealed file", e)
        }

        /** Reads the next record length; -1 means clean end of stream. */
        private fun readNextLength(): Int {
            val b0 = din.read()
            if (b0 < 0) return -1
            val b1 = din.read()
            val b2 = din.read()
            val b3 = din.read()
            if ((b1 or b2 or b3) < 0) throw IOException("Truncated sealed file")
            return (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }

        private fun decodeNext() {
            val n = pendingLen
            if (n < TAG_BYTES || n > chunkSize + TAG_BYTES) throw IOException("Corrupt sealed record")
            din.readFully(iv)
            din.readFully(ct, 0, n)
            pendingLen = readNextLength()
            val last = pendingLen < 0
            if (!last && n != chunkSize + TAG_BYTES) throw IOException("Corrupt sealed record")
            fillDataAad(aad, index, last)
            plainLen = reader.decrypt(iv, aad, ct, n, plain)
            plainPos = 0
            index++
            if (last) finished = true
        }

        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n <= 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (plainPos >= plainLen) {
                if (finished) return -1
                decodeNext()
            }
            val n = minOf(len, plainLen - plainPos)
            System.arraycopy(plain, plainPos, b, off, n)
            plainPos += n
            return n
        }

        override fun close() {
            plain.fill(0)
            source.close()
        }
    }

    /** Reuses one Cipher for every record of a stream. */
    internal class RecordReader(private val key: SecretKey) {
        private val cipher: Cipher = Cipher.getInstance(TRANSFORM)

        fun decrypt(iv: ByteArray, aad: ByteArray, ct: ByteArray, ctLen: Int, out: ByteArray): Int {
            try {
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, iv))
                cipher.updateAAD(aad)
                return cipher.doFinal(ct, 0, ctLen, out, 0)
            } catch (e: GeneralSecurityException) {
                throw IOException("Sealed record authentication failed", e)
            }
        }

        fun readAux(input: DataInput, aad: ByteArray): ByteArray {
            val n = input.readInt()
            if (n < TAG_BYTES || n > MAX_AUX_RECORD) throw IOException("Corrupt sealed record")
            val iv = ByteArray(IV_LEN)
            input.readFully(iv)
            val ct = ByteArray(n)
            input.readFully(ct)
            val out = ByteArray(n)
            val len = decrypt(iv, aad, ct, n, out)
            return out.copyOf(len)
        }
    }

    // ---------------------------------------------------------------------------------
    // Reading (random access)
    // ---------------------------------------------------------------------------------

    /**
     * Random-access view of a sealed file: data record i starts at a fixed offset because every
     * record except the last holds exactly chunkSize bytes.
     */
    class RandomAccessReader(private val raf: RandomAccessFile, keyring: SealedKeyring) {
        val chunkSize: Int
        val recordCount: Long
        val plainSize: Long
        private val dataStart: Long
        private val headerLength: Long
        private val lastPlainLen: Int
        private val reader: RecordReader
        private val ct: ByteArray
        private val iv = ByteArray(IV_LEN)
        private val aad = ByteArray(10)

        init {
            raf.seek(0)
            val header = readHeader(raf, keyring)
            chunkSize = header.chunkSize
            reader = RecordReader(header.key)
            headerLength = header.length.toLong()
            var pos = headerLength
            for (i in 0 until 2) {
                raf.seek(pos)
                val n = raf.readInt()
                if (n < TAG_BYTES || n > MAX_AUX_RECORD) throw IOException("Corrupt sealed record")
                pos += 4 + IV_LEN + n
            }
            dataStart = pos
            val recLen = chunkSize.toLong() + RECORD_OVERHEAD
            val bodyLen = raf.length() - dataStart
            if (bodyLen < RECORD_OVERHEAD) throw IOException("Truncated sealed file")
            recordCount = (bodyLen + recLen - 1) / recLen
            val lastRec = bodyLen - (recordCount - 1) * recLen
            lastPlainLen = (lastRec - RECORD_OVERHEAD).toInt()
            if (lastPlainLen < 0) throw IOException("Truncated sealed file")
            plainSize = (recordCount - 1) * chunkSize + lastPlainLen
            ct = ByteArray(chunkSize + TAG_BYTES)
        }

        /** Reads the auxiliary metadata record. */
        fun meta(): SealedMeta {
            raf.seek(headerLength)
            return decodeMeta(reader.readAux(raf, AAD_META))
        }

        /** Decrypts data record [index] into [out] (size >= chunkSize + 16). Returns its plaintext length. */
        fun readChunk(index: Long, out: ByteArray): Int {
            if (index < 0 || index >= recordCount) throw IOException("Chunk out of range")
            val last = index == recordCount - 1
            val expected = (if (last) lastPlainLen else chunkSize) + TAG_BYTES
            raf.seek(dataStart + index * (chunkSize.toLong() + RECORD_OVERHEAD))
            val n = raf.readInt()
            if (n != expected) throw IOException("Corrupt sealed record")
            raf.readFully(iv)
            raf.readFully(ct, 0, n)
            fillDataAad(aad, index, last)
            return reader.decrypt(iv, aad, ct, n, out)
        }
    }

    // ---------------------------------------------------------------------------------

    private fun readFully(input: InputStream, buf: ByteArray, off: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val n = input.read(buf, off + total, len - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private val AAD_META = byteArrayOf('M'.code.toByte())
    private val AAD_THUMB = byteArrayOf('T'.code.toByte())

    private fun fillDataAad(bytes: ByteArray, index: Long, last: Boolean) {
        bytes[0] = 'D'.code.toByte()
        for (i in 0 until 8) bytes[1 + i] = (index ushr (56 - 8 * i)).toByte()
        bytes[9] = if (last) 1 else 0
    }
}
