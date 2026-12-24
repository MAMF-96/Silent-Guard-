package com.example.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.datastore.PreferencesRepository
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Random
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultCryptoTest {

    private lateinit var context: Context
    private lateinit var store: InMemoryVaultKeyStore
    private lateinit var repo: StorageRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WipeGuard.resetCacheForTesting()
        WipeGuard.finish(context)
        store = InMemoryVaultKeyStore()
        VaultCrypto.setKeyStoreForTesting(store)
        VaultCrypto.pinIterations = 1_000
        repo = StorageRepository(context, PreferencesRepository(context))
    }

    @After
    fun tearDown() {
        VaultCrypto.destroyAllVerified(context)
        VaultCrypto.setKeyStoreForTesting(null)
        WipeGuard.finish(context)
        WipeGuard.resetCacheForTesting()
        StorageRepository.vaultDirOf(context).listFiles()?.forEach { it.delete() }
    }

    private fun payload(size: Int) = ByteArray(size).also { Random(7).nextBytes(it) }

    private fun vaultFile(name: String, bytes: ByteArray): File =
        File(StorageRepository.vaultDirOf(context), name).also { it.writeBytes(bytes) }

    private fun expectIo(block: () -> Unit) {
        try {
            block()
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }

    @Test
    fun `sealing needs no unlock but viewing does`() {
        val data = payload(3_000)
        val f = vaultFile("AUDIO_a.m4a", data)
        assertFalse(VaultCrypto.isUnlocked())
        repo.sealMediaFile(f)
        assertEquals(SealedFormat.VERSION_2, SealedFormat.version(f))
        expectIo { repo.plaintextFileBlocking(f) }

        assertTrue(VaultCrypto.unlockWithoutPin(context))
        assertArrayEquals(data, repo.plaintextFileBlocking(f).readBytes())

        VaultCrypto.lock()
        repo.clearPlaintextCache()
        expectIo { repo.plaintextFileBlocking(f) }
    }

    @Test
    fun `pin wrap requires the right pin`() {
        assertTrue(VaultCrypto.unlockWithoutPin(context))
        assertTrue(VaultCrypto.onPinChanged(context, "1234".toCharArray()))
        VaultCrypto.lock()
        assertFalse(VaultCrypto.unlockWithoutPin(context))
        assertFalse(VaultCrypto.unlockWithPin(context, "9999".toCharArray()))
        assertFalse(VaultCrypto.isUnlocked())
        assertTrue(VaultCrypto.unlockWithPin(context, "1234".toCharArray()))

        assertTrue(VaultCrypto.onPinChanged(context, null))
        VaultCrypto.lock()
        assertTrue(VaultCrypto.unlockWithoutPin(context))
    }

    @Test
    fun `key created while locked moves to pin wrap on first pin unlock`() {
        val f = vaultFile("AUDIO_b.m4a", payload(500))
        repo.sealMediaFile(f)
        assertTrue(VaultCrypto.unlockWithPin(context, "1111".toCharArray()))
        assertTrue(VaultCrypto.hasPinWrap(context))
        VaultCrypto.lock()
        assertFalse(VaultCrypto.unlockWithoutPin(context))
        assertTrue(VaultCrypto.unlockWithPin(context, "1111".toCharArray()))
        assertEquals(500, repo.plaintextFileBlocking(f).length().toInt())
    }

    @Test
    fun `biometric wrap unlocks and can be cleared`() {
        assertTrue(VaultCrypto.unlockWithoutPin(context))
        val enroll = VaultCrypto.createBiometricEnrollCipher(context)
        assertNotNull(enroll)
        assertTrue(VaultCrypto.completeBiometricEnroll(context, enroll!!))
        VaultCrypto.lock()
        val unlock = VaultCrypto.createBiometricUnlockCipher(context)
        assertNotNull(unlock)
        assertTrue(VaultCrypto.unlockWithBiometricCipher(context, unlock!!))
        VaultCrypto.clearBiometric(context)
        assertNull(VaultCrypto.createBiometricUnlockCipher(context))
    }

    @Test
    fun `wipe flag blocks key creation and unlock`() {
        WipeGuard.begin(context)
        expectIo { VaultCrypto.publicKeyForSealing(context) }
        assertFalse(VaultCrypto.unlockWithoutPin(context))
        val f = vaultFile("AUDIO_c.m4a", payload(10))
        repo.sealMediaFile(f)
        assertEquals(SealedFormat.VERSION_NONE, SealedFormat.version(f))
        WipeGuard.finish(context)
    }

    @Test
    fun `destroyed keys make old files unreadable`() {
        val f = vaultFile("AUDIO_d.m4a", payload(100))
        repo.sealMediaFile(f)
        assertTrue(VaultCrypto.destroyAllVerified(context))
        assertTrue(VaultCrypto.unlockWithoutPin(context)) // creates a fresh key pair
        expectIo { repo.plaintextFileBlocking(f) }
    }

    @Test
    fun `v1 files decrypt and migrate to v2`() {
        val legacy = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        store.legacyKey = legacy
        VaultCrypto.setKeyStoreForTesting(store)
        val data = payload(5_000)
        val f = File(StorageRepository.vaultDirOf(context), "SG_20240101_000000_001.mp4")
        FileOutputStream(f).use {
            SealedFormat.seal(ByteArrayInputStream(data), it, legacy, SealedMeta(9L, true), null, 1024)
        }
        assertEquals(SealedFormat.VERSION_1, SealedFormat.version(f))
        assertTrue(VaultCrypto.unlockWithoutPin(context))
        assertArrayEquals(data, repo.plaintextFileBlocking(f).readBytes())

        VaultMigrator.migrate(context, StorageRepository.vaultDirOf(context))
        assertEquals(SealedFormat.VERSION_2, SealedFormat.version(f))
        repo.clearPlaintextCache()
        assertArrayEquals(data, repo.plaintextFileBlocking(f).readBytes())
        assertNull(store.legacyKey)
    }

    @Test
    fun `data source random reads match plaintext`() {
        val data = payload(SealedFormat.DEFAULT_CHUNK_SIZE * 2 + 12_345)
        val f = vaultFile("AUDIO_e.m4a", data)
        repo.sealMediaFile(f)
        assertTrue(SealedMediaDataSource.isSealed(f))
        assertTrue(VaultCrypto.unlockWithoutPin(context))
        val src = SealedMediaDataSource(f)
        try {
            assertEquals(data.size.toLong(), src.size)
            val rnd = Random(3)
            repeat(100) {
                val pos = rnd.nextInt(data.size).toLong()
                val len = 1 + rnd.nextInt(300_000)
                val buf = ByteArray(len)
                var got = 0
                while (got < len) {
                    val n = src.readAt(pos + got, buf, got, len - got)
                    if (n <= 0) break
                    got += n
                }
                val expectedLen = minOf(len.toLong(), data.size - pos).toInt()
                assertEquals(expectedLen, got)
                assertArrayEquals(data.copyOfRange(pos.toInt(), pos.toInt() + got), buf.copyOf(got))
            }
            assertEquals(-1, src.readAt(data.size.toLong(), ByteArray(4), 0, 4))
            VaultCrypto.lock()
            expectIo { src.readAt(0, ByteArray(4), 0, 4) }
        } finally {
            src.close()
        }
        expectIo { SealedMediaDataSource(f) }
    }
}
