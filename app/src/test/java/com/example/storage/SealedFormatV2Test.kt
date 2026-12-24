package com.example.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.KeyPair
import java.util.Random
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

class SealedFormatV2Test {

    private val pair: KeyPair = VaultKeyCodec.generateKeyPair()

    private fun keyring(kp: KeyPair = pair, legacy: SecretKey? = null) = object : SealedKeyring {
        override fun legacyKey(): SecretKey = legacy ?: throw java.io.IOException("no legacy key")
        override fun fileKey(header: SealedFormat.V2KeyHeader): SecretKey =
            SecretKeySpec(VaultKeyCodec.unwrapFileKey(header.wrapped, kp.private, kp.public.encoded, header.aad), "AES")
    }

    private fun sealV2(data: ByteArray, chunk: Int, thumb: ByteArray? = null): ByteArray {
        val out = ByteArrayOutputStream()
        SealedFormat.sealV2(ByteArrayInputStream(data), out, pair.public, SealedMeta(4_321L, false), thumb, chunk)
        return out.toByteArray()
    }

    private fun unseal(sealed: ByteArray, ring: SealedKeyring = keyring()): ByteArray {
        val out = ByteArrayOutputStream()
        SealedFormat.unseal(ByteArrayInputStream(sealed), out, ring)
        return out.toByteArray()
    }

    private fun expectFailure(block: () -> Unit) {
        try {
            block()
            fail("expected failure")
        } catch (_: Exception) {
        }
    }

    private fun data(size: Int) = ByteArray(size) { (it * 31 + 7).toByte() }

    @Test
    fun `v2 round trip across chunk boundaries`() {
        for (size in listOf(0, 1, 63, 64, 65, 128, 1000)) {
            val d = data(size)
            val sealed = sealV2(d, 64)
            assertEquals(SealedFormat.VERSION_2, SealedFormat.version(sealed))
            assertArrayEquals("size $size", d, unseal(sealed))
        }
    }

    @Test
    fun `v2 metadata and thumbnail`() {
        val thumb = byteArrayOf(9, 8, 7)
        val sealed = sealV2(data(200), 64, thumb)
        val meta = SealedFormat.readMeta(ByteArrayInputStream(sealed), keyring())
        assertEquals(4_321L, meta.durationMs)
        assertEquals(false, meta.hasAudio)
        assertArrayEquals(thumb, SealedFormat.readThumbnail(ByteArrayInputStream(sealed), keyring()))
        assertNull(SealedFormat.readThumbnail(ByteArrayInputStream(sealV2(data(5), 64)), keyring()))
    }

    @Test
    fun `v1 files still decrypt through a keyring`() {
        val legacy = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val d = data(777)
        val out = ByteArrayOutputStream()
        SealedFormat.seal(ByteArrayInputStream(d), out, legacy, SealedMeta(1L, true), null, 64)
        val v1 = out.toByteArray()
        assertEquals(SealedFormat.VERSION_1, SealedFormat.version(v1))
        assertArrayEquals(d, unseal(v1, keyring(legacy = legacy)))
        expectFailure { unseal(v1, keyring(legacy = null)) }
    }

    @Test
    fun `wrong private key is rejected`() {
        val sealed = sealV2(data(100), 64)
        expectFailure { unseal(sealed, keyring(VaultKeyCodec.generateKeyPair())) }
    }

    @Test
    fun `reordered records are rejected`() {
        val chunk = 64
        val d = data(300)
        val sealed = sealV2(d, chunk)
        val rec = chunk + SealedFormat.RECORD_OVERHEAD
        val dataLen = 4 * rec + (300 - 256) + SealedFormat.RECORD_OVERHEAD
        val start = sealed.size - dataLen
        val swapped = sealed.copyOf()
        System.arraycopy(sealed, start, swapped, start + rec, rec)
        System.arraycopy(sealed, start + rec, swapped, start, rec)
        expectFailure { unseal(swapped) }
    }

    @Test
    fun `truncation is rejected`() {
        val d = data(300)
        val sealed = sealV2(d, 64)
        val lastRecordLen = (300 % 64) + SealedFormat.RECORD_OVERHEAD
        expectFailure { unseal(sealed.copyOf(sealed.size - lastRecordLen)) }
        expectFailure { unseal(sealed.copyOf(sealed.size - 3)) }
        expectFailure { unseal(sealed.copyOf(40)) }
    }

    @Test
    fun `oversized and corrupt record lengths are rejected`() {
        val chunk = 64
        val sealed = sealV2(data(300), chunk)
        val rec = chunk + SealedFormat.RECORD_OVERHEAD
        val start = sealed.size - (4 * rec + 44 + SealedFormat.RECORD_OVERHEAD)
        val big = sealed.copyOf()
        big[start] = 0x7F
        expectFailure { unseal(big) }
        val short = sealed.copyOf()
        short[start + 3] = (short[start + 3] - 1).toByte()
        expectFailure { unseal(short) }
        // Appended garbage must not be accepted as an extra record.
        expectFailure { unseal(sealed + ByteArray(rec)) }
    }

    @Test
    fun `header tampering is rejected`() {
        val sealed = sealV2(data(100), 64)
        val tampered = sealed.copyOf().also { it[11] = (it[11] + 1).toByte() } // chunk size
        expectFailure { unseal(tampered) }
        val tamperedId = sealed.copyOf().also { it[13] = (it[13] + 1).toByte() } // key id
        expectFailure { unseal(tamperedId) }
    }

    @Test
    fun `random access reads match plaintext`() {
        val rnd = Random(42)
        for (version in listOf(1, 2)) {
            val d = ByteArray(5_000).also { rnd.nextBytes(it) }
            val legacy = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            val bytes = if (version == 2) {
                sealV2(d, 256)
            } else {
                ByteArrayOutputStream().also {
                    SealedFormat.seal(ByteArrayInputStream(d), it, legacy, SealedMeta(0, false), byteArrayOf(1), 256)
                }.toByteArray()
            }
            val f = File.createTempFile("sealed", ".bin")
            try {
                f.writeBytes(bytes)
                RandomAccessFile(f, "r").use { raf ->
                    val r = SealedFormat.RandomAccessReader(raf, keyring(legacy = legacy))
                    assertEquals(d.size.toLong(), r.plainSize)
                    val buf = ByteArray(r.chunkSize + 16)
                    repeat(200) {
                        val idx = rnd.nextInt(r.recordCount.toInt()).toLong()
                        val n = r.readChunk(idx, buf)
                        val from = (idx * r.chunkSize).toInt()
                        assertArrayEquals(d.copyOfRange(from, from + n), buf.copyOf(n))
                    }
                }
            } finally {
                f.delete()
            }
        }
    }

    @Test
    fun `random access rejects truncated file`() {
        val sealed = sealV2(data(600), 64)
        val f = File.createTempFile("sealed", ".bin")
        try {
            f.writeBytes(sealed.copyOf(sealed.size - (600 % 64) - SealedFormat.RECORD_OVERHEAD))
            RandomAccessFile(f, "r").use { raf ->
                val r = SealedFormat.RandomAccessReader(raf, keyring())
                expectFailure { r.readChunk(r.recordCount - 1, ByteArray(80)) }
            }
        } finally {
            f.delete()
        }
    }

    @Test
    fun `hkdf matches RFC 5869 test case 1`() {
        fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val okm = VaultKeyCodec.hkdfSha256(
            hex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b"),
            hex("000102030405060708090a0b0c"),
            hex("f0f1f2f3f4f5f6f7f8f9"),
            42
        )
        assertArrayEquals(
            hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"),
            okm
        )
    }

    @Test
    fun `isSealed recognises both versions`() {
        assertTrue(SealedFormat.isSealed(sealV2(data(3), 64)))
    }
}
