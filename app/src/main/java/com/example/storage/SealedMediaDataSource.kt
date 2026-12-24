package com.example.storage

import android.media.MediaDataSource
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Seekable, decrypt-on-read [MediaDataSource] for sealed vault files (both formats). Only the one
 * or two chunks around the read position are held in memory. Plain (unsealed) files are passed
 * through. Every read fails with [IOException] while the vault is locked.
 */
class SealedMediaDataSource(file: File) : MediaDataSource() {
    private val raf: RandomAccessFile
    private val reader: SealedFormat.RandomAccessReader?
    private val totalSize: Long

    private val slotIndex = longArrayOf(-1L, -1L)
    private val slotLen = intArrayOf(0, 0)
    private val slotData: Array<ByteArray>
    private var nextEvict = 0
    private var closed = false

    init {
        if (!VaultCrypto.isUnlocked()) throw IOException("Vault is locked")
        raf = RandomAccessFile(file, "r")
        try {
            if (isSealed(file)) {
                val r = SealedFormat.RandomAccessReader(raf, VaultCrypto.keyring)
                reader = r
                totalSize = r.plainSize
                val bufLen = r.chunkSize + 16
                slotData = arrayOf(ByteArray(bufLen), ByteArray(bufLen))
            } else {
                reader = null
                totalSize = raf.length()
                slotData = arrayOf(ByteArray(0), ByteArray(0))
            }
        } catch (e: Exception) {
            raf.close()
            throw if (e is IOException) e else IOException("Cannot open sealed file", e)
        }
    }

    override fun getSize(): Long = totalSize

    @Synchronized
    @Throws(IOException::class)
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed) throw IOException("Data source closed")
        if (!VaultCrypto.isUnlocked()) throw IOException("Vault is locked")
        if (size == 0) return 0
        if (position < 0) throw IOException("Negative position")
        if (position >= totalSize) return -1
        val r = reader
        if (r == null) {
            raf.seek(position)
            return raf.read(buffer, offset, size)
        }
        var pos = position
        var written = 0
        while (written < size && pos < totalSize) {
            val chunkIndex = pos / r.chunkSize
            val within = (pos % r.chunkSize).toInt()
            val slot = slotFor(r, chunkIndex)
            val available = slotLen[slot] - within
            if (available <= 0) break
            val n = minOf(available, size - written)
            System.arraycopy(slotData[slot], within, buffer, offset + written, n)
            written += n
            pos += n
        }
        return if (written == 0) -1 else written
    }

    private fun slotFor(r: SealedFormat.RandomAccessReader, chunkIndex: Long): Int {
        for (i in 0..1) {
            if (slotIndex[i] == chunkIndex) {
                nextEvict = 1 - i
                return i
            }
        }
        val slot = nextEvict
        slotIndex[slot] = -1L
        slotLen[slot] = r.readChunk(chunkIndex, slotData[slot])
        slotIndex[slot] = chunkIndex
        // Next miss evicts the other slot, keeping this most recent chunk.
        nextEvict = 1 - slot
        return slot
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        for (b in slotData) b.fill(0)
        slotIndex[0] = -1L
        slotIndex[1] = -1L
        raf.close()
    }

    companion object {
        fun isSealed(file: File): Boolean = SealedFormat.isSealed(file)
    }
}
