package com.example.ui.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.datastore.PreferencesRepository
import com.example.domain.usecase.DeleteRecordingUseCase
import com.example.domain.usecase.GetRecordingsUseCase
import com.example.security.AppSecurityManager
import com.example.storage.StorageRepository
import com.example.storage.WipeGuard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultViewModelDecoyTest {

    private lateinit var context: Context
    private lateinit var file: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WipeGuard.resetCacheForTesting()
        WipeGuard.finish(context)
        AppSecurityManager.setDecoyMode(false)
        file = File(StorageRepository.vaultDirOf(context), "PHOTO_secret.jpg").apply { writeText("secret") }
    }

    @After
    fun tearDown() {
        AppSecurityManager.setDecoyMode(false)
        file.delete()
    }

    private fun newViewModel(): VaultViewModel {
        val repo = StorageRepository(context, PreferencesRepository(context))
        return VaultViewModel(repo, GetRecordingsUseCase(repo), DeleteRecordingUseCase(repo))
    }

    private fun awaitOnMain(done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (true) {
            ShadowLooper.idleMainLooper()
            if (done()) return
            assertTrue("condition not reached in time", System.nanoTime() < deadline)
            Thread.sleep(5)
        }
    }

    @Test
    fun `decoy session shows an empty vault and leaves the files alone`() {
        AppSecurityManager.setDecoyMode(true)

        val viewModel = newViewModel()
        awaitOnMain { viewModel.storageStatus.value != null && !viewModel.isLoading.value }

        assertTrue(viewModel.recordings.value.isEmpty())
        assertTrue(viewModel.filteredRecordings.value.isEmpty())
        assertEquals(0L, viewModel.storageStatus.value!!.vaultUsedBytes)
        assertTrue(file.exists())
    }

    @Test
    fun `switching to a decoy session clears an already loaded list`() {
        val viewModel = newViewModel()
        awaitOnMain { viewModel.recordings.value.size == 1 && viewModel.storageStatus.value != null }

        AppSecurityManager.setDecoyMode(true)
        viewModel.loadVault()
        awaitOnMain { viewModel.recordings.value.isEmpty() }
        viewModel.selectAll()

        assertTrue(viewModel.selectedIds.value.isEmpty())
        assertTrue(file.exists())
    }
}
