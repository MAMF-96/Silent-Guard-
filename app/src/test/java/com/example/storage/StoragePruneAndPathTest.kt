package com.example.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.datastore.CleanupPolicy
import com.example.data.datastore.PreferencesRepository
import com.example.security.AppSecurityManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StoragePruneAndPathTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesRepository
    private lateinit var repo: StorageRepository
    private lateinit var vault: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WipeGuard.resetCacheForTesting()
        WipeGuard.finish(context)
        AppSecurityManager.setDecoyMode(false)
        StorageRepository.pruningSuspended = false
        StorageRepository.invalidateCaches()
        prefs = PreferencesRepository(context)
        repo = StorageRepository(context, prefs)
        vault = StorageRepository.vaultDirOf(context)
        // 4 KiB blocks: about 2 GB free, far above the 50 MB safety margin.
        ShadowStatFs.registerStats(vault.absolutePath, 1_000_000, 500_000, 500_000)
    }

    @After
    fun tearDown() {
        AppSecurityManager.setDecoyMode(false)
        runBlocking {
            prefs.setStorageLimitMb(2048L)
            prefs.setCleanupPolicy(CleanupPolicy.STOP_RECORDING)
        }
        StorageRepository.invalidateCaches()
        vault.listFiles()?.forEach { it.delete() }
    }

    private fun aged(name: String, megabytes: Int, ageMinutes: Int): File {
        val file = File(vault, name)
        RandomAccessFile(file, "rw").use { it.setLength(megabytes * 1024L * 1024L) }
        file.setLastModified(System.currentTimeMillis() - ageMinutes * 60_000L)
        return file
    }

    /** 3 MB of video against a 51 MB quota: 2 MB must go to keep the 50 MB margin. */
    private fun overQuota(policy: CleanupPolicy): List<File> {
        runBlocking {
            assertTrue(prefs.setStorageLimitMb(51L))
            assertTrue(prefs.setCleanupPolicy(policy))
        }
        return listOf(
            aged("SG_new_003.mp4", 1, 10),
            aged("SG_old_001.mp4", 1, 60),
            aged("SG_mid_002.mp4", 1, 30),
            aged("PHOTO_ancient.jpg", 0, 500),
            aged("AUDIO_ancient.m4a", 0, 500)
        )
    }

    @Test
    fun `pruning removes the oldest videos first and never photos or audio`() = runBlocking {
        val (newest, oldest, middle, photo, audio) = overQuota(CleanupPolicy.AUTO_DELETE_OLDEST)

        assertTrue(repo.hasStorageForRecording())

        assertFalse(oldest.exists())
        assertFalse(middle.exists())
        assertTrue(newest.exists())
        assertTrue(photo.exists())
        assertTrue(audio.exists())
    }

    @Test
    fun `nothing is pruned in a decoy session`() = runBlocking {
        val files = overQuota(CleanupPolicy.AUTO_DELETE_OLDEST)
        AppSecurityManager.setDecoyMode(true)

        assertTrue(repo.hasStorageForRecording())

        assertTrue(files.all { it.exists() })
    }

    @Test
    fun `stop recording policy refuses instead of pruning`() = runBlocking {
        val files = overQuota(CleanupPolicy.STOP_RECORDING)

        assertFalse(repo.hasStorageForRecording())

        assertTrue(files.all { it.exists() })
    }

    @Test
    fun `delete rejects the vault itself, a prefix sibling and a symlink that escapes`() = runBlocking {
        assertFalse(repo.deleteRecording(vault.path))
        assertTrue(vault.isDirectory)

        val prefixSibling = File(context.filesDir, StorageRepository.VAULT_DIR + "_evil.mp4").apply { writeText("x") }
        assertFalse(repo.deleteRecording(prefixSibling.path))
        assertFalse(repo.deleteRecording(File(vault, "sub/../../" + prefixSibling.name).path))
        assertTrue(prefixSibling.exists())

        val outside = File(context.filesDir, "outside.mp4").apply { writeText("x") }
        val link = File(vault, "SG_link_001.mp4")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        assertFalse(repo.deleteRecording(link.path))
        assertTrue(outside.exists())

        link.delete()
        outside.delete()
        prefixSibling.delete()
        Unit
    }

    @Test
    fun `isInside accepts only strict descendants`() {
        assertTrue(SafeFiles.isInside(File(vault, "a.mp4"), vault))
        assertTrue(SafeFiles.isInside(File(vault, "sub/a.mp4"), vault))
        assertFalse(SafeFiles.isInside(vault, vault))
        assertFalse(SafeFiles.isInside(File(vault, ".."), vault))
        assertEquals(false, SafeFiles.isInside(File(vault.path + "2", "a.mp4"), vault))
    }
}
