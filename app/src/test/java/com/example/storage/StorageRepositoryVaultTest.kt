package com.example.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.datastore.PreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageRepositoryVaultTest {

    private lateinit var context: Context
    private lateinit var repo: StorageRepository
    private lateinit var vault: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WipeGuard.resetCacheForTesting()
        WipeGuard.finish(context)
        VaultCrypto.setKeyStoreForTesting(InMemoryVaultKeyStore())
        StorageRepository.resetStartupSweepForTesting()
        repo = StorageRepository(context, PreferencesRepository(context))
        vault = StorageRepository.vaultDirOf(context)
    }

    @After
    fun tearDown() {
        VaultCrypto.destroyAllVerified(context)
        VaultCrypto.setKeyStoreForTesting(null)
        WipeGuard.finish(context)
        WipeGuard.resetCacheForTesting()
        vault.listFiles()?.forEach { it.deleteRecursively() }
    }

    @Test
    fun `delete rejects paths outside the vault`() = runBlocking {
        val outside = File(context.filesDir, "secret.mp4").apply { writeText("x") }
        val traversal = File(vault, "../secret.mp4").path
        assertFalse(repo.deleteRecording(traversal))
        assertTrue(outside.exists())

        val sibling = File(context.filesDir, "safety_vault2").apply { mkdirs() }
        val siblingFile = File(sibling, "a.mp4").apply { writeText("x") }
        assertFalse(repo.deleteRecording(siblingFile.path))
        assertTrue(siblingFile.exists())

        val inside = File(vault, "SG_x_001.mp4").apply { writeText("x") }
        assertTrue(repo.deleteRecording(inside.path))
        assertFalse(inside.exists())
        sibling.deleteRecursively()
        outside.delete()
        Unit
    }

    @Test(expected = java.io.IOException::class)
    fun `plaintext copy refuses files outside the vault`() {
        VaultCrypto.unlockWithoutPin(context)
        val outside = File(context.filesDir, "x.m4a").apply { writeText("plain") }
        val sealedOutside = File(vault, "AUDIO_z.m4a").apply { writeText("plain") }
        repo.sealMediaFile(sealedOutside)
        sealedOutside.copyTo(outside, overwrite = true)
        repo.plaintextFileBlocking(outside)
    }

    @Test
    fun `prune picks oldest first and skips active files`() {
        val now = 10_000_000L
        val files = listOf(
            PruneCandidate("c.mp4", 100, now - 3_000_000),
            PruneCandidate("a.mp4", 100, now - 9_000_000),
            PruneCandidate("b.mp4", 100, now - 5_000_000),
            PruneCandidate("live.mp4", 1_000, now - 1_000)
        )
        val chosen = StorageRepository.selectPruneCandidates(files, 150, now)
        assertEquals(listOf("a.mp4", "b.mp4"), chosen.map { it.name })
        val all = StorageRepository.selectPruneCandidates(files, 10_000, now)
        assertFalse(all.any { it.name == "live.mp4" })
        assertTrue(StorageRepository.selectPruneCandidates(files, 0, now).isEmpty())
    }

    @Test
    fun `panic wipe verifies and clears the flag`() {
        File(vault, "SG_a_001.mp4").writeText("a")
        File(vault, "AUDIO_b.m4a").writeText("b")
        File(vault, "AUDIO_b.m4a.sealing").writeText("t")
        VaultCrypto.unlockWithoutPin(context)
        val result = repo.panicWipe()
        assertTrue(result.complete)
        assertTrue(result.keysDestroyed)
        assertEquals(3, result.deletedFiles)
        assertTrue(result.remainingFiles.isEmpty())
        assertFalse(WipeGuard.isWiping(context))
        assertFalse(VaultCrypto.isUnlocked())
    }

    @Test
    fun `pending wipe resumes on next launch`() = runBlocking {
        File(vault, "PHOTO_a.jpg").writeText("a")
        WipeGuard.begin(context)
        WipeGuard.resetCacheForTesting()
        val result = StorageRepository.resumePendingWipe(context)
        assertNotNull(result)
        assertTrue(result!!.complete)
        assertFalse(WipeGuard.isWiping(context))
        assertEquals(0, vault.listFiles()?.size ?: 0)
        assertNull(StorageRepository.resumePendingWipe(context))
    }

    @Test
    fun `startup sweep seals leftovers and removes temp files`() = runBlocking {
        val old = System.currentTimeMillis() - 10 * 60 * 1000L
        val leftover = File(vault, "AUDIO_left.m4a").apply { writeText("plain audio"); setLastModified(old) }
        val fresh = File(vault, "AUDIO_fresh.m4a").apply { writeText("still recording") }
        val temp = File(vault, "AUDIO_left.m4a.sealing").apply { writeText("t"); setLastModified(old) }
        val plainCache = File(context.cacheDir, "vault_plain").apply { mkdirs() }
        File(plainCache, "AUDIO_left.m4a").writeText("decrypted")

        StorageRepository.startupSweep(context)

        assertTrue(SealedFormat.isSealed(leftover))
        assertFalse(SealedFormat.isSealed(fresh))
        assertFalse(temp.exists())
        assertFalse(File(plainCache, "AUDIO_left.m4a").exists())
    }

    @Test
    fun `storage status never throws and is cached`() = runBlocking {
        val first = repo.getStorageStatus()
        val second = repo.getStorageStatus()
        assertTrue(first === second)
    }
}
