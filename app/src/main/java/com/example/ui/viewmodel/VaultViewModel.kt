package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.DeleteRecordingUseCase
import com.example.domain.usecase.GetRecordingsUseCase
import com.example.storage.RecordingSegment
import com.example.storage.StorageRepository
import com.example.storage.StorageStatus
import com.example.ui.media.VaultPlayer
import com.example.ui.media.openVaultPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class VaultFilter { ALL, PHOTO, VIDEO, AUDIO }

class VaultViewModel(
    val storageRepository: StorageRepository,
    private val getRecordingsUseCase: GetRecordingsUseCase,
    private val deleteRecordingUseCase: DeleteRecordingUseCase
) : ViewModel() {

    private val _recordings = MutableStateFlow<List<RecordingSegment>>(emptyList())
    val recordings: StateFlow<List<RecordingSegment>> = _recordings.asStateFlow()

    private val _filter = MutableStateFlow(VaultFilter.ALL)
    val filter: StateFlow<VaultFilter> = _filter.asStateFlow()

    val filteredRecordings = kotlinx.coroutines.flow.combine(_recordings, _filter) { list, filter ->
        when (filter) {
            VaultFilter.ALL -> list
            VaultFilter.PHOTO -> list.filter { it.fileName.endsWith(".jpg") }
            VaultFilter.VIDEO -> list.filter { it.fileName.endsWith(".mp4") }
            VaultFilter.AUDIO -> list.filter { it.fileName.endsWith(".m4a") }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<RecordingSegment>())

    private val _storageStatus = MutableStateFlow<StorageStatus?>(null)
    val storageStatus: StateFlow<StorageStatus?> = _storageStatus.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isMultiSelectMode = MutableStateFlow(false)
    val isMultiSelectMode: StateFlow<Boolean> = _isMultiSelectMode.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _playingAudioId = MutableStateFlow<String?>(null)
    val playingAudioId: StateFlow<String?> = _playingAudioId.asStateFlow()

    private var audioPlayer: VaultPlayer? = null
    private var audioJob: Job? = null
    private var loadJob: Job? = null
    private val thumbnailPermits = Semaphore(3)
    // Accessed from the main thread only.
    private val thumbnailLocks = HashMap<String, Mutex>()
    private val thumbnailCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 16L).coerceIn(1L shl 20, Int.MAX_VALUE.toLong()).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    init {
        loadVault()
    }

    fun loadVault() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            if (com.example.security.AppSecurityManager.isDecoyMode.value) {
                _recordings.value = emptyList()
                _storageStatus.value = com.example.storage.StorageStatus(
                    deviceAvailableBytes = 64L * 1024L * 1024L * 1024L,
                    deviceTotalBytes = 128L * 1024L * 1024L * 1024L,
                    vaultUsedBytes = 0L,
                    quotaLimitBytes = -1L,
                    warningThresholdReached = false,
                    quotaExceeded = false
                )
            } else {
                _recordings.value = getRecordingsUseCase.getRecordings()
                _storageStatus.value = getRecordingsUseCase.getStorageStatus()
                withContext(Dispatchers.IO) { storageRepository.refreshPhotoCount() }
            }
            _isLoading.value = false
        }
    }

    fun setFilter(filter: VaultFilter) {
        _filter.value = filter
    }

    fun toggleMultiSelectMode() {
        val next = !_isMultiSelectMode.value
        _isMultiSelectMode.value = next
        if (!next) {
            _selectedIds.value = emptySet()
        }
    }

    fun exitMultiSelectMode() {
        _isMultiSelectMode.value = false
        _selectedIds.value = emptySet()
    }

    fun toggleItemSelection(id: String) {
        val current = _selectedIds.value.toMutableSet()
        if (current.contains(id)) {
            current.remove(id)
        } else {
            current.add(id)
        }
        _selectedIds.value = current
        if (current.isEmpty() && !_isMultiSelectMode.value) {
            // Keep state consistent
        }
    }

    fun selectAll() {
        _selectedIds.value = _recordings.value.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun deleteSelected(context: Context? = null) {
        val targets = _recordings.value.filter { _selectedIds.value.contains(it.id) }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            var count = 0
            for (item in targets) {
                if (deleteRecordingUseCase(item.filePath)) {
                    thumbnailCache.remove(item.id)
                    count++
                }
            }
            exitMultiSelectMode()
            loadVault()
            if (context != null && count > 0) {
                Toast.makeText(context, "$count item(s) deleted from vault", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun shareSelected(context: Context) {
        val targets = _recordings.value.filter { _selectedIds.value.contains(it.id) }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            try {
                val shareIntent = storageRepository.buildBatchShareIntent(targets)
                context.startActivity(android.content.Intent.createChooser(shareIntent, "Share ${targets.size} Vault Items"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Could not share items: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun exportSelected(context: Context) {
        val targets = _recordings.value.filter { _selectedIds.value.contains(it.id) }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            val count = storageRepository.exportMultipleToPublicStorage(targets)
            if (count > 0) {
                Toast.makeText(context, "$count item(s) saved to device storage (Movies/Pictures/Music)", Toast.LENGTH_LONG).show()
                exitMultiSelectMode()
            } else {
                Toast.makeText(context, "Failed to export selected items", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun togglePlayAudio(context: Context, recording: RecordingSegment) {
        if (_playingAudioId.value == recording.id) {
            stopAudioPlayback()
            return
        }
        stopAudioPlayback()
        audioJob = viewModelScope.launch {
            var opened: VaultPlayer? = null
            try {
                withContext(Dispatchers.IO) { opened = openVaultPlayer(recording.file, storageRepository) }
                val ready = opened ?: return@launch
                ready.player.setOnCompletionListener {
                    _playingAudioId.value = null
                }
                ready.player.start()
                audioPlayer = ready
                opened = null
                _playingAudioId.value = recording.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Error playing audio: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                _playingAudioId.value = null
            } finally {
                opened?.release()
            }
        }
    }

    fun stopAudioPlayback() {
        audioJob?.cancel()
        audioJob = null
        audioPlayer?.release()
        audioPlayer = null
        _playingAudioId.value = null
    }

    /** Loads at most a few thumbnails at a time, and each item only once. Call on the main thread. */
    suspend fun getThumbnail(recording: RecordingSegment): Bitmap? {
        thumbnailCache.get(recording.id)?.let { return it }
        val lock = thumbnailLocks.getOrPut(recording.id) { Mutex() }
        try {
            return lock.withLock {
                thumbnailCache.get(recording.id) ?: thumbnailPermits.withPermit {
                    storageRepository.getThumbnail(recording.file)
                        ?.also { thumbnailCache.put(recording.id, it) }
                }
            }
        } finally {
            if (!lock.isLocked) thumbnailLocks.remove(recording.id)
        }
    }

    fun deleteRecording(recording: RecordingSegment) {
        if (_playingAudioId.value == recording.id) {
            stopAudioPlayback()
        }
        viewModelScope.launch {
            val deleted = deleteRecordingUseCase(recording.filePath)
            if (deleted) {
                thumbnailCache.remove(recording.id)
                loadVault()
            }
        }
    }

    fun shareRecording(context: Context, recording: RecordingSegment) {
        viewModelScope.launch {
            try {
                val shareIntent = storageRepository.buildShareIntent(recording)
                context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Safety Recording"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Could not open share sheet: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun playRecording(context: Context, recording: RecordingSegment) {
        if (recording.fileName.endsWith(".m4a")) {
            togglePlayAudio(context, recording)
            return
        }
        viewModelScope.launch {
            try {
                val playIntent = storageRepository.buildPlayIntent(recording)
                context.startActivity(playIntent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "No media player application found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun exportRecording(context: Context, recording: RecordingSegment) {
        viewModelScope.launch {
            val uri = storageRepository.exportToPublicStorage(recording)
            if (uri != null) {
                val dest = when {
                    recording.fileName.endsWith(".jpg") -> "Pictures/SilentGuard"
                    recording.fileName.endsWith(".m4a") -> "Music/SilentGuard"
                    else -> "Movies/SilentGuard"
                }
                Toast.makeText(context, "Saved to $dest", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Failed to export item", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAudioPlayback()
        thumbnailCache.evictAll()
    }
}
