package com.example.storage

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.FakeClock
import com.example.FakeVault
import com.example.data.datastore.PreferencesRepository
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.security.AppSecurityManager
import com.example.security.PinResult
import com.example.security.PinRole
import com.example.security.SecurityChange
import com.example.security.SoftwarePinKeyMaterial
import com.example.security.VerifiedPin
import com.example.service.RecordingService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Stands in for MediaStore and remembers what the wipe asked it to delete. */
class RecordingMediaProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        deletes.add(uri.toString())
        return 1
    }

    companion object {
        val deletes = CopyOnWriteArrayList<String>()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PanicWipeTest {

    /** Notes which vault files still existed the first time the keys were deleted. */
    private class OrderRecordingStore(
        private val vaultDir: File,
        private val inner: InMemoryVaultKeyStore = InMemoryVaultKeyStore()
    ) : VaultKeyStore by inner {
        @Volatile
        var filesAtFirstKeyDelete: List<String>? = null

        @Synchronized
        override fun deleteAll(): Boolean {
            if (filesAtFirstKeyDelete == null) filesAtFirstKeyDelete = vaultDir.list().orEmpty().sorted()
            return inner.deleteAll()
        }
    }

    private lateinit var context: Context
    private lateinit var vaultDir: File
    private lateinit var store: OrderRecordingStore
    private lateinit var repo: StorageRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WipeGuard.resetCacheForTesting()
        WipeGuard.finish(context)
        vaultDir = StorageRepository.vaultDirOf(context)
        store = OrderRecordingStore(vaultDir)
        VaultCrypto.setKeyStoreForTesting(store)
        RecordingSessionController.setServiceRunning(false)
        RecordingSessionController.resetToIdle()
        RecordingMediaProvider.deletes.clear()
        Robolectric.buildContentProvider(RecordingMediaProvider::class.java).create("media")
        repo = StorageRepository(context, PreferencesRepository(context))
    }

    @After
    fun tearDown() {
        RecordingSessionController.setServiceRunning(false)
        RecordingSessionController.resetToIdle()
        AppSecurityManager.resetForTesting(context)
        VaultCrypto.setKeyStoreForTesting(null)
        WipeGuard.finish(context)
        WipeGuard.resetCacheForTesting()
        ExportRegistry(context).clear()
        vaultDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun write(dir: File, name: String): File {
        dir.mkdirs()
        return File(dir, name).apply { writeText("data") }
    }

    @Test
    fun `keys are destroyed before any vault file is deleted`() {
        write(vaultDir, "SG_a_001.mp4")
        write(vaultDir, "PHOTO_b.jpg")

        val result = repo.panicWipe()

        assertEquals(listOf("PHOTO_b.jpg", "SG_a_001.mp4"), store.filesAtFirstKeyDelete)
        assertTrue(result.complete)
        assertEquals(2, result.deletedFiles)
    }

    @Test
    fun `panic PIN destroys the keys before it returns and then wipes the files`() {
        AppSecurityManager.installForTesting(SoftwarePinKeyMaterial(), FakeVault(), FakeClock())
        AppSecurityManager.resetForTesting(context)
        assertEquals(SecurityChange.Ok, AppSecurityManager.setRealPin(context, "1111".toCharArray(), VerifiedPin.NotRequired))
        val token = AppSecurityManager.verifyCurrentRealPin(context, "1111".toCharArray())!!
        assertEquals(SecurityChange.Ok, AppSecurityManager.setRolePin(context, PinRole.PANIC, "9999".toCharArray(), token))
        val file = write(vaultDir, "AUDIO_c.m4a")

        assertEquals(PinResult.PanicWiped, AppSecurityManager.evaluatePinEntry(context, "9999".toCharArray()))

        // Key destruction is synchronous, so it already happened, with the file still on disk.
        assertEquals(listOf("AUDIO_c.m4a"), store.filesAtFirstKeyDelete)
        val result = runBlocking {
            withTimeout(20_000L) { AppSecurityManager.lastWipeResult.first { it != null } }
        }
        assertNotNull(result)
        assertTrue(result!!.complete)
        assertFalse(file.exists())
    }

    @Test
    fun `panic wipe deletes decrypted caches, thumbnails, temp exports and public exports`() {
        val plain = write(File(context.cacheDir, StorageRepository.PLAIN_DIR), "AUDIO_a.m4a")
        val thumb = write(File(context.cacheDir, StorageRepository.THUMB_DIR), "t.jpg")
        val share = write(File(context.cacheDir, StorageRepository.THUMB_DIR + "/share"), "s.mp4")
        val temp = write(context.cacheDir, StorageRepository.EXPORT_PREFIX + "clip.mp4")
        val exported = "content://media/external/images/media/42"
        ExportRegistry(context).record(Uri.parse(exported))

        val result = repo.panicWipe()

        assertTrue(result.complete)
        assertTrue(result.cachesCleared)
        assertTrue(result.exportsCleared)
        assertFalse(plain.exists())
        assertFalse(thumb.exists())
        assertFalse(share.exists())
        assertFalse(temp.exists())
        assertTrue(exported in RecordingMediaProvider.deletes)
        assertTrue(ExportRegistry(context).all().isEmpty())
    }

    @Test
    fun `panic wipe tells a running recording service to stop`() {
        val app = shadowOf(context as Application)
        while (app.nextStartedService != null) {
            // Drop anything started before this test.
        }
        RecordingSessionController.setServiceRunning(true)

        repo.panicWipe()

        val stop = generateSequence { app.nextStartedService }
            .firstOrNull { it.action == RecordingService.ACTION_STOP_RECORDING }
        assertNotNull("recording was not asked to stop", stop)
        assertEquals("panic", stop!!.getStringExtra(RecordingService.EXTRA_REASON))
    }

    @Test
    fun `a capture that will not stop leaves the wipe pending`() {
        RecordingSessionController.updateState(
            RecordingState.Active(
                sessionId = "s",
                segmentIndex = 0,
                totalDurationMs = 0L,
                segmentDurationMs = 0L,
                storageUsedMb = 0.0,
                audioEnabled = true
            )
        )
        val file = write(vaultDir, "SG_a_001.mp4")

        val result = repo.panicWipe() // waits for the capture stop timeout (about 6 s)

        assertFalse(result.captureStopped)
        assertFalse(result.complete)
        assertTrue(result.keysDestroyed)
        assertFalse(file.exists())
        assertTrue(WipeGuard.isWiping(context))
    }
}
