package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.domain.usecase.DeleteRecordingUseCase
import com.example.domain.usecase.GetRecordingsUseCase
import com.example.storage.RecordingSegment
import com.example.storage.StorageRepository
import com.example.storage.StorageStatus
import com.example.ui.media.VaultPlayer
import com.example.ui.media.openVaultPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class VaultFilter { ALL, VIDEO, AUDIO, PHOTO }

enum class VaultSort { NEWEST, OLDEST }

/** A one-off result for the vault screen to announce. The screen owns the wording. */
sealed interface VaultMessage {
    data class DeleteFailed(val count: Int) : VaultMessage
    data class Exported(val count: Int) : VaultMessage
    data class SavedToFolder(val folder: String) : VaultMessage
    data object ExportFailed : VaultMessage
    data object ShareFailed : VaultMessage
    data object PlayFailed : VaultMessage
}

/** Items hidden from the list whose files are deleted unless the user undoes in time. */
data class PendingDelete(val token: Long, val items: List<RecordingSegment>)

private fun RecordingSegment.matches(filter: VaultFilter): Boolean = when (filter) {
    VaultFilter.ALL -> true
    VaultFilter.PHOTO -> fileName.endsWith(".jpg")
    VaultFilter.VIDEO -> fileName.endsWith(".mp4")
    VaultFilter.AUDIO -> fileName.endsWith(".m4a")
}

class VaultViewModel(
    val storageRepository: StorageRepository,
    private val getRecordingsUseCase: GetRecordingsUseCase,
    private val deleteRecordingUseCase: DeleteRecordingUseCase
) : ViewModel() {

    private val _recordings = MutableStateFlow<List<RecordingSegment>>(emptyList())
    val recordings: StateFlow<List<RecordingSegment>> = _recordings.asStateFlow()

    private val _filter = MutableStateFlow(VaultFilter.ALL)
    val filter: StateFlow<VaultFilter> = _filter.asStateFlow()

    private val _sort = MutableStateFlow(VaultSort.NEWEST)
    val sort: StateFlow<VaultSort> = _sort.asStateFlow()

    val filteredRecordings: StateFlow<List<RecordingSegment>> =
        combine(_recordings, _filter, _sort) { list, filter, sort ->
            val matching = list.filter { it.matches(filter) }
            when (sort) {
                VaultSort.NEWEST -> matching.sortedByDescending { it.timestamp }
                VaultSort.OLDEST -> matching.sortedBy { it.timestamp }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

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

    private val _pendingDelete = MutableStateFlow<PendingDelete?>(null)
    val pendingDelete: StateFlow<PendingDelete?> = _pendingDelete.asStateFlow()

    private val messageChannel = Channel<VaultMessage>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    private var audioPlayer: VaultPlayer? = null
    private var audioJob: Job? = null
    private var loadJob: Job? = null
    private var pendingDeleteJob: Job? = null
    private var pendingDeleteToken = 0L
    // Ids awaiting deletion, so that a reload does not bring them back. Main thread only.
    private val hiddenIds = HashSet<String>()
    // Outlives viewModelScope so a confirmed delete still happens when the view model is cleared.
    private val commitScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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
            // Refreshing a list that is already shown keeps it on screen (and its scroll position).
            _isLoading.value = _recordings.value.isEmpty()
            if (com.example.security.AppSecurityManager.isDecoyMode.value) {
                // No undo prompt for real items may survive into the decoy vault.
                commitPendingDelete()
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
                _recordings.value = getRecordingsUseCase.getRecordings().filterNot { it.id in hiddenIds }
                _storageStatus.value = getRecordingsUseCase.getStorageStatus()
                withContext(Dispatchers.IO) { storageRepository.refreshPhotoCount() }
            }
            _isLoading.value = false
        }
    }

    fun setFilter(filter: VaultFilter) {
        _filter.value = filter
        // Never keep an item selected that the user can no longer see.
        val visible = _recordings.value.filter { it.matches(filter) }.map { it.id }.toSet()
        _selectedIds.value = _selectedIds.value.intersect(visible)
    }

    fun toggleSort() {
        _sort.value = if (_sort.value == VaultSort.NEWEST) VaultSort.OLDEST else VaultSort.NEWEST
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
    }

    /** Selects every item that the current filter shows. */
    fun selectAll() {
        _selectedIds.value = _recordings.value.filter { it.matches(_filter.value) }.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    /** Hides [targets] at once and deletes their files after [undoWindowMs] unless undone. */
    fun requestDelete(targets: List<RecordingSegment>, undoWindowMs: Long) {
        if (targets.isEmpty()) return
        commitPendingDelete()
        val ids = targets.map { it.id }.toSet()
        if (_playingAudioId.value in ids) stopAudioPlayback()
        hiddenIds.addAll(ids)
        _recordings.value = _recordings.value.filterNot { it.id in ids }
        exitMultiSelectMode()
        _pendingDelete.value = PendingDelete(++pendingDeleteToken, targets)
        pendingDeleteJob = viewModelScope.launch {
            delay(undoWindowMs)
            commitPendingDelete()
        }
    }

    fun requestDeleteSelected(undoWindowMs: Long) {
        requestDelete(_recordings.value.filter { _selectedIds.value.contains(it.id) }, undoWindowMs)
    }

    fun undoDelete() {
        val pending = _pendingDelete.value ?: return
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        _pendingDelete.value = null
        hiddenIds.removeAll(pending.items.map { it.id }.toSet())
        loadVault()
    }

    /** Deletes the pending items now. Called when the undo window ends or the vault is left. */
    fun commitPendingDelete() {
        val pending = _pendingDelete.value ?: return
        _pendingDelete.value = null
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        commitScope.launch {
            var failed = 0
            for (item in pending.items) {
                if (deleteRecordingUseCase(item.filePath)) {
                    thumbnailCache.remove(item.id)
                } else {
                    failed++
                }
                hiddenIds.remove(item.id)
            }
            if (failed > 0) messageChannel.trySend(VaultMessage.DeleteFailed(failed))
            loadVault()
        }
    }

    fun shareSelected(context: Context) {
        val targets = _recordings.value.filter { _selectedIds.value.contains(it.id) }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            try {
                val shareIntent = storageRepository.buildBatchShareIntent(targets)
                context.startActivity(
                    android.content.Intent.createChooser(shareIntent, context.getString(R.string.vault_share_chooser))
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messageChannel.trySend(VaultMessage.ShareFailed)
            }
        }
    }

    fun exportSelected() {
        val targets = _recordings.value.filter { _selectedIds.value.contains(it.id) }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            val count = storageRepository.exportMultipleToPublicStorage(targets)
            if (count > 0) {
                messageChannel.trySend(VaultMessage.Exported(count))
                exitMultiSelectMode()
            } else {
                messageChannel.trySend(VaultMessage.ExportFailed)
            }
        }
    }

    fun togglePlayAudio(recording: RecordingSegment) {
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
                messageChannel.trySend(VaultMessage.PlayFailed)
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

    fun shareRecording(context: Context, recording: RecordingSegment) {
        viewModelScope.launch {
            try {
                val shareIntent = storageRepository.buildShareIntent(recording)
                context.startActivity(
                    android.content.Intent.createChooser(shareIntent, context.getString(R.string.vault_share_chooser))
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messageChannel.trySend(VaultMessage.ShareFailed)
            }
        }
    }

    fun exportRecording(recording: RecordingSegment) {
        viewModelScope.launch {
            val uri = storageRepository.exportToPublicStorage(recording)
            if (uri != null) {
                val dest = when {
                    recording.fileName.endsWith(".jpg") -> "Pictures/SilentGuard"
                    recording.fileName.endsWith(".m4a") -> "Music/SilentGuard"
                    else -> "Movies/SilentGuard"
                }
                messageChannel.trySend(VaultMessage.SavedToFolder(dest))
            } else {
                messageChannel.trySend(VaultMessage.ExportFailed)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        commitPendingDelete()
        stopAudioPlayback()
        thumbnailCache.evictAll()
    }
}
