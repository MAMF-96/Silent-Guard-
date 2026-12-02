package com.example.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class SealedFormatTest {

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun seal(data: ByteArray, key: SecretKey, chunk: Int, thumb: ByteArray? = null): ByteArray {
        val out = ByteArrayOutputStream()
        SealedFormat.seal(ByteArrayInputStream(data), out, key, SealedMeta(12_345L, true), thumb, chunk)
        return out.toByteArray()
    }

    private fun unseal(sealed: ByteArray, key: SecretKey): ByteArray {
        val out = ByteArrayOutputStream()
        SealedFormat.unseal(ByteArrayInputStream(sealed), out, key)
        return out.toByteArray()
    }

    @Test
    fun `round trip across chunk boundaries`() {
        val key = newKey()
        for (size in listOf(0, 1, 63, 64, 65, 128, 1000)) {
            val data = ByteArray(size) { (it * 7).toByte() }
            val sealed = seal(data, key, chunk = 64)
            assertTrue(SealedFormat.isSealed(sealed))
            assertArrayEquals("size $size", data, unseal(sealed, key))
        }
    }

    @Test
    fun `metadata and thumbnail are readable without payload`() {
        val key = newKey()
        val thumb = byteArrayOf(1, 2, 3)
        val sealed = seal(ByteArray(500), key, 64, thumb)
        val meta = SealedFormat.readMeta(ByteArrayInputStream(sealed), key)
        assertEquals(12_345L, meta.durationMs)
        assertTrue(meta.hasAudio)
        assertArrayEquals(thumb, SealedFormat.readThumbnail(ByteArrayInputStream(sealed), key))
        val none = seal(ByteArray(10), key, 64, null)
        assertNull(SealedFormat.readThumbnail(ByteArrayInputStream(none), key))
    }

    @Test
    fun `plain data is not detected as sealed`() {
        assertFalse(SealedFormat.isSealed("ftypmp42 not sealed".toByteArray()))
        assertFalse(SealedFormat.isSealed(ByteArray(3)))
        val f = File.createTempFile("plain", ".mp4")
        try {
            f.writeBytes(ByteArray(100))
            assertFalse(SealedFormat.isSealed(f))
            f.writeBytes(seal(ByteArray(10), newKey(), 64))
            assertTrue(SealedFormat.isSealed(f))
        } finally {
            f.delete()
        }
    }

    @Test
    fun `wrong key tampering and truncation are rejected`() {
        val key = newKey()
        val data = ByteArray(300) { it.toByte() }
        val sealed = seal(data, key, 64)
        assertNotNull(sealed)
        expectFailure { unseal(sealed, newKey()) }

        val tampered = sealed.copyOf().also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }
        expectFailure { unseal(tampered, key) }

        // Dropping the final record must fail (last-chunk flag is authenticated).
        val lastRecordLen = 4 + 12 + (300 % 64) + 16
        expectFailure { unseal(sealed.copyOf(sealed.size - lastRecordLen), key) }
    }

    private fun expectFailure(block: () -> Unit) {
        try {
            block()
            fail("expected failure")
        } catch (_: Exception) {
            // expected: GeneralSecurityException or IOException
        }
    }
}
