package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.storage.RecordingSegment
import com.example.ui.components.CyberCard
import com.example.ui.components.IconTile
import com.example.ui.components.StorageIndicator
import com.example.ui.components.TechBadge
import com.example.ui.media.BuiltInMediaPlayerDialog
import com.example.ui.media.MediaEditorDialog
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.monoFont
import com.example.ui.theme.semantic
import com.example.ui.viewmodel.VaultFilter
import com.example.ui.viewmodel.VaultMessage
import com.example.ui.viewmodel.VaultSort
import com.example.ui.viewmodel.VaultViewModel
import kotlinx.coroutines.launch

private const val UNDO_WINDOW_MS = 6000

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    viewModel: VaultViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current

    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val visibleRecordings by viewModel.filteredRecordings.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val storageStatus by viewModel.storageStatus.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsStateWithLifecycle()
    val selectedIdsState = viewModel.selectedIds.collectAsStateWithLifecycle()
    val selectedIds by selectedIdsState
    val playingAudioIdState = viewModel.playingAudioId.collectAsStateWithLifecycle()
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()

    var recordingToDelete by remember { mutableStateOf<RecordingSegment?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var activePlayerRecording by remember { mutableStateOf<RecordingSegment?>(null) }
    var activeEditorRecording by remember { mutableStateOf<RecordingSegment?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.loadVault()
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val resources = context.resources
            val text = when (message) {
                is VaultMessage.DeleteFailed ->
                    resources.getQuantityString(R.plurals.vault_delete_failed, message.count, message.count)
                is VaultMessage.Exported ->
                    resources.getQuantityString(R.plurals.vault_exported, message.count, message.count)
                is VaultMessage.SavedToFolder -> context.getString(R.string.vault_saved_to, message.folder)
                VaultMessage.ExportFailed -> context.getString(R.string.vault_export_failed)
                VaultMessage.ShareFailed -> context.getString(R.string.vault_share_failed)
                VaultMessage.PlayFailed -> context.getString(R.string.vault_play_failed)
            }
            snackbarHostState.showSnackbar(text)
        }
    }

    // The view model owns the undo timer; the snackbar stays up exactly as long as undo works.
    LaunchedEffect(pendingDelete?.token) {
        val count = pendingDelete?.items?.size ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = context.resources.getQuantityString(R.plurals.vault_deleted, count, count),
            actionLabel = context.getString(R.string.vault_undo),
            duration = SnackbarDuration.Indefinite
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete()
    }

    // Longer for users who told Android they need more time to act.
    fun undoWindowMs(): Long {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        return (manager?.getRecommendedTimeoutMillis(
            UNDO_WINDOW_MS,
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
        ) ?: UNDO_WINDOW_MS).toLong()
    }

    // Wipe decrypted copies whenever the app leaves the foreground or this screen goes away.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val repo = viewModel.storageRepository
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.commitPendingDelete()
                kotlin.concurrent.thread(name = "vault-plain-wipe") {
                    repo.clearPlaintextCache(keepRecentShares = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.commitPendingDelete()
            kotlin.concurrent.thread(name = "vault-plain-wipe") {
                repo.clearPlaintextCache(keepRecentShares = true)
            }
        }
    }

    // Transparent: the navigation scaffold draws the ambient glass backdrop.
    Box(
        modifier = modifier
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = dims.paddingMedium + 4.dp, vertical = dims.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val allVisibleSelected = visibleRecordings.isNotEmpty() && selectedIds.size == visibleRecordings.size

            // Vault Header with Multi-Select Toolbar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isMultiSelectMode) {
                            pluralStringResource(R.plurals.vault_selected, selectedIds.size, selectedIds.size)
                        } else {
                            stringResource(R.string.vault_heading)
                        },
                        color = if (isMultiSelectMode) theme.primary else theme.textPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics {
                            heading()
                            if (isMultiSelectMode) liveRegion = LiveRegionMode.Polite
                        }
                    )
                    Text(
                        text = if (isMultiSelectMode) {
                            stringResource(R.string.vault_select_hint)
                        } else {
                            pluralStringResource(R.plurals.vault_item_count, recordings.size, recordings.size)
                        },
                        color = theme.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                if (isMultiSelectMode) {
                    TextButton(
                        onClick = {
                            if (allVisibleSelected) viewModel.clearSelection() else viewModel.selectAll()
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("select_all_button")
                    ) {
                        Text(stringResource(if (allVisibleSelected) R.string.vault_clear else R.string.vault_select_all))
                    }
                    TextButton(
                        onClick = { viewModel.exitMultiSelectMode() },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("cancel_multi_select_button")
                    ) {
                        Text(stringResource(R.string.vault_cancel), color = theme.textPrimary)
                    }
                } else if (recordings.isNotEmpty()) {
                    TechBadge(
                        text = storageStatus?.formattedVaultUsed ?: "0 MB",
                        accentColor = theme.primary
                    )
                    TextButton(
                        onClick = { viewModel.toggleMultiSelectMode() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("vault_multi_select_toggle_btn")
                    ) {
                        Icon(Icons.Filled.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            stringResource(R.string.vault_select),
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }

            // Filter chips and sort order
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VaultFilter.entries.forEach { f ->
                    val selected = filter == f
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.setFilter(f) },
                        label = {
                            Text(
                                stringResource(
                                    when (f) {
                                        VaultFilter.ALL -> R.string.vault_filter_all
                                        VaultFilter.VIDEO -> R.string.vault_filter_video
                                        VaultFilter.AUDIO -> R.string.vault_filter_audio
                                        VaultFilter.PHOTO -> R.string.vault_filter_photo
                                    }
                                )
                            )
                        },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.testTag("vault_filter_${f.name.lowercase()}")
                    )
                }
                AssistChip(
                    onClick = { viewModel.toggleSort() },
                    label = {
                        Text(
                            stringResource(
                                if (sort == VaultSort.NEWEST) R.string.vault_sort_newest else R.string.vault_sort_oldest
                            )
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.testTag("vault_sort_chip")
                )
            }

            // Storage Quota Status Bar (left out when space is short: selecting, or landscape)
            if (!isMultiSelectMode && LocalConfiguration.current.screenHeightDp >= 480) {
                StorageIndicator(storageStatus = storageStatus)
            }

            // List or Empty View
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = theme.primary)
                }
            } else if (visibleRecordings.isEmpty()) {
                val nothingStored = recordings.isEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                ) {
                    IconTile(
                        icon = Icons.Filled.Videocam,
                        color = theme.primary,
                        size = 80.dp,
                        iconSize = 36.dp,
                        radius = 24.dp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(if (nothingStored) R.string.vault_empty_title else R.string.vault_filter_empty),
                        color = theme.textPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }
                    )
                    if (nothingStored) {
                        Text(
                            text = stringResource(R.string.vault_empty_help),
                            color = theme.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        TextButton(
                            onClick = { viewModel.setFilter(VaultFilter.ALL) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.vault_show_all))
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("vault_recordings_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleRecordings, key = { it.id }) { item ->
                        // Derived per row, so a row recomposes only when its own flags change.
                        val isSelected by remember(item.id) { derivedStateOf { item.id in selectedIdsState.value } }
                        val isPlayingAudio by remember(item.id) { derivedStateOf { playingAudioIdState.value == item.id } }
                        RecordingItemCard(
                            recording = item,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = isSelected,
                            isPlayingAudio = isPlayingAudio,
                            onToggleSelect = { viewModel.toggleItemSelection(item.id) },
                            onLongPress = {
                                if (!isMultiSelectMode) {
                                    viewModel.toggleMultiSelectMode()
                                    viewModel.toggleItemSelection(item.id)
                                }
                            },
                            loadThumbnail = { viewModel.getThumbnail(item) },
                            onPlay = { activePlayerRecording = item },
                            onEdit = { activeEditorRecording = item },
                            onShare = { viewModel.shareRecording(context, item) },
                            onExport = { viewModel.exportRecording(item) },
                            onDelete = { recordingToDelete = item }
                        )
                    }
                }
            }

            // Batch Actions Bottom Bar
            AnimatedVisibility(
                visible = isMultiSelectMode,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                CyberCard(
                    borderColor = if (selectedIds.isNotEmpty()) theme.primary else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_batch_actions_bar")
                ) {
                    if (selectedIds.isEmpty()) {
                        Text(
                            text = stringResource(R.string.vault_batch_hint),
                            color = theme.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BatchButton(
                                icon = Icons.Filled.Delete,
                                label = stringResource(R.string.vault_delete),
                                onClick = { showBatchDeleteConfirm = true },
                                destructive = true,
                                modifier = Modifier.weight(1f).testTag("batch_delete_button")
                            )
                            BatchButton(
                                icon = Icons.Filled.Share,
                                label = stringResource(R.string.vault_share),
                                onClick = { viewModel.shareSelected(context) },
                                modifier = Modifier.weight(1f).testTag("batch_share_button")
                            )
                            BatchButton(
                                icon = Icons.Filled.Download,
                                label = stringResource(R.string.vault_export),
                                onClick = { viewModel.exportSelected() },
                                modifier = Modifier.weight(1f).testTag("batch_export_button")
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Single Deletion Confirmation Dialog
    recordingToDelete?.let { target ->
        DeleteConfirmDialog(
            title = stringResource(R.string.vault_delete_one_title),
            message = stringResource(R.string.vault_delete_one_message, target.fileName),
            confirmTag = "confirm_delete_button",
            onDismiss = { recordingToDelete = null },
            onConfirm = {
                recordingToDelete = null
                viewModel.requestDelete(listOf(target), undoWindowMs())
            }
        )
    }

    // Batch Deletion Confirmation Dialog
    if (showBatchDeleteConfirm) {
        DeleteConfirmDialog(
            title = pluralStringResource(R.plurals.vault_delete_many_title, selectedIds.size, selectedIds.size),
            message = stringResource(R.string.vault_delete_many_message),
            confirmTag = "confirm_batch_delete_button",
            onDismiss = { showBatchDeleteConfirm = false },
            onConfirm = {
                showBatchDeleteConfirm = false
                viewModel.requestDeleteSelected(undoWindowMs())
            }
        )
    }

    // Built-in In-App Media Player Dialog
    activePlayerRecording?.let { playing ->
        BuiltInMediaPlayerDialog(
            recording = playing,
            storageRepository = viewModel.storageRepository,
            onDismiss = { activePlayerRecording = null },
            onEditRequested = { target ->
                activePlayerRecording = null
                activeEditorRecording = target
            },
            onDeleteRequested = { target ->
                activePlayerRecording = null
                recordingToDelete = target
            }
        )
    }

    // In-App Media Editor Dialog (Photo, Video, Audio)
    activeEditorRecording?.let { editing ->
        MediaEditorDialog(
            recording = editing,
            storageRepository = viewModel.storageRepository,
            onDismiss = { activeEditorRecording = null },
            onMediaSavedOrExported = { _, wasExported ->
                activeEditorRecording = null
                viewModel.loadVault()
                val message = context.getString(
                    if (wasExported) R.string.vault_copy_exported else R.string.vault_copy_saved
                )
                scope.launch { snackbarHostState.showSnackbar(message) }
            }
        )
    }
}

@Composable
private fun DeleteConfirmDialog(
    title: String,
    message: String,
    confirmTag: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val theme = LocalCustomTheme.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = theme.textSecondary) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.heightIn(min = 48.dp).testTag(confirmTag)
            ) {
                Text(stringResource(R.string.vault_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.vault_cancel), color = theme.textPrimary)
            }
        },
        containerColor = theme.surfaceElevated
    )
}

@Composable
private fun BatchButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (destructive) scheme.error else scheme.primary,
            contentColor = if (destructive) scheme.onError else scheme.onPrimary
        ),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(4.dp),
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordingItemCard(
    recording: RecordingSegment,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    isPlayingAudio: Boolean = false,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    loadThumbnail: suspend () -> Bitmap?,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalCustomTheme.current
    var thumbnailBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val isPhoto = recording.fileName.endsWith(".jpg")
    val isAudio = recording.fileName.endsWith(".m4a")

    LaunchedEffect(recording.id) {
        if (!isAudio) {
            thumbnailBitmap = loadThumbnail()
        }
    }

    val highlighted = isSelected || (isAudio && isPlayingAudio)
    // Decorative type colour for the thumbnail tile (audio keeps its violet identity).
    val typeTint = when {
        isAudio -> MaterialTheme.semantic.audio
        else -> theme.primary
    }

    // In selection mode the whole row is one checkbox; otherwise it opens the item.
    val interaction = if (isMultiSelectMode) {
        Modifier.toggleable(value = isSelected, role = Role.Checkbox, onValueChange = { onToggleSelect() })
    } else {
        Modifier.combinedClickable(
            onClickLabel = stringResource(R.string.vault_open),
            role = Role.Button,
            onLongClickLabel = stringResource(R.string.vault_select),
            onLongClick = onLongPress,
            onClick = onPlay
        )
    }

    CyberCard(
        borderColor = if (highlighted) theme.primary else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .then(interaction)
                    .testTag("recording_card_${recording.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Multi-Select Indicator; the row carries the checkbox semantics
                if (isMultiSelectMode) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("select_item_btn_${recording.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (isSelected) theme.primary else theme.textSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Thumbnail / Icon (decorative: the text beside it names the type)
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.surfaceElevated)
                        .background(typeTint.copy(alpha = 0.14f))
                        .border(
                            1.dp,
                            if (highlighted) theme.primary else typeTint.copy(alpha = 0.3f),
                            RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val bitmap = thumbnailBitmap
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = when {
                                isPhoto -> Icons.Filled.CameraAlt
                                isAudio -> if (isPlayingAudio) Icons.Filled.GraphicEq else Icons.Filled.Audiotrack
                                else -> Icons.Filled.PlayArrow
                            },
                            contentDescription = null,
                            tint = typeTint,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Info Details
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = when {
                            isPhoto -> stringResource(R.string.vault_type_photo)
                            isAudio -> stringResource(
                                if (isPlayingAudio) R.string.vault_type_audio_playing else R.string.vault_type_audio,
                                recording.formattedDuration
                            )
                            else -> stringResource(R.string.vault_type_video, recording.formattedDuration)
                        },
                        color = if (highlighted) theme.primary else theme.textPrimary,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = recording.formattedDate,
                        color = theme.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = recording.formattedSize,
                            color = theme.textSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = monoFont
                        )
                        if (!isPhoto && !isAudio) {
                            Icon(
                                imageVector = if (recording.audioRecorded) Icons.Filled.Mic else Icons.Filled.MicOff,
                                contentDescription = stringResource(
                                    if (recording.audioRecorded) R.string.vault_with_audio else R.string.vault_no_audio
                                ),
                                tint = if (recording.audioRecorded) theme.primary else theme.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = recording.fileName,
                        color = theme.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Actions on their own row so each keeps a 48dp target
            if (!isMultiSelectMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(48.dp).testTag("edit_btn_${recording.id}")) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.vault_edit), tint = theme.primary)
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(48.dp).testTag("share_btn_${recording.id}")) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.vault_share), tint = theme.primary)
                    }
                    IconButton(onClick = onExport, modifier = Modifier.size(48.dp).testTag("export_btn_${recording.id}")) {
                        Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.vault_export), tint = theme.primary)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp).testTag("delete_btn_${recording.id}")) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.vault_delete),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}
