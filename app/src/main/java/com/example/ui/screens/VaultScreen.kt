package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CameraAlt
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.example.ui.media.BuiltInMediaPlayerDialog
import com.example.ui.media.MediaEditorDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.storage.RecordingSegment
import com.example.ui.components.CyberCard
import com.example.ui.components.StorageIndicator
import com.example.ui.components.TechBadge
import com.example.ui.theme.GreenSuccess
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.theme.RedEmergency
import com.example.ui.viewmodel.VaultViewModel
import com.example.ui.viewmodel.VaultFilter

@Composable
fun VaultScreen(
    viewModel: VaultViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current

    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val storageStatus by viewModel.storageStatus.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsStateWithLifecycle()
    val selectedIdsState = viewModel.selectedIds.collectAsStateWithLifecycle()
    val selectedIds by selectedIdsState
    val playingAudioIdState = viewModel.playingAudioId.collectAsStateWithLifecycle()

    var recordingToDelete by remember { mutableStateOf<RecordingSegment?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var activePlayerRecording by remember { mutableStateOf<RecordingSegment?>(null) }
    var activeEditorRecording by remember { mutableStateOf<RecordingSegment?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadVault()
    }

    // Wipe decrypted copies whenever the app leaves the foreground or this screen goes away.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val repo = viewModel.storageRepository
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                kotlin.concurrent.thread(name = "vault-plain-wipe") {
                    repo.clearPlaintextCache(keepRecentShares = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            kotlin.concurrent.thread(name = "vault-plain-wipe") {
                repo.clearPlaintextCache(keepRecentShares = true)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingMedium)
    ) {
        // Vault Header with Multi-Select Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = if (isMultiSelectMode) "${selectedIds.size} / ${recordings.size} SELECTED" else stringResource(R.string.vault_title).uppercase(),
                    color = if (isMultiSelectMode) theme.primary else theme.textPrimary,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Text(
                    text = if (isMultiSelectMode) "Tap items to toggle selection" else "${recordings.size} RECORDINGS STORED",
                    color = theme.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isMultiSelectMode) {
                    FilledTonalButton(
                        onClick = {
                            if (selectedIds.size == recordings.size) viewModel.clearSelection() else viewModel.selectAll()
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.primary.copy(alpha = 0.15f),
                            contentColor = theme.primary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp).testTag("select_all_button")
                    ) {
                        Text(
                            text = if (selectedIds.size == recordings.size) "CLEAR" else "ALL",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalButton(
                        onClick = { viewModel.exitMultiSelectMode() },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp).testTag("cancel_multi_select_button")
                    ) {
                        Text("CANCEL", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                } else if (recordings.isNotEmpty()) {
                    TechBadge(
                        text = "${storageStatus?.formattedVaultUsed ?: "0 MB"}",
                        accentColor = theme.primary
                    )

                    FilledTonalButton(
                        onClick = { viewModel.toggleMultiSelectMode() },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.primary.copy(alpha = 0.15f),
                            contentColor = theme.primary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(32.dp)
                            .testTag("vault_multi_select_toggle_btn")
                    ) {
                        Icon(Icons.Filled.Checklist, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("SELECT", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Filter Tabs
        val filter by viewModel.filter.collectAsStateWithLifecycle()
        androidx.compose.material3.ScrollableTabRow(
            selectedTabIndex = VaultFilter.entries.indexOf(filter),
            containerColor = theme.surface,
            contentColor = theme.primary,
            edgePadding = 0.dp
        ) {
            VaultFilter.entries.forEach { f ->
                androidx.compose.material3.Tab(
                    selected = filter == f,
                    onClick = { viewModel.setFilter(f) },
                    text = { Text(f.name, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
                )
            }
        }

        // Storage Quota Status Bar (shown when not multi-selecting to save space)
        if (!isMultiSelectMode) {
            StorageIndicator(storageStatus = storageStatus)
        }

        // List or Empty View
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = theme.primary)
            }
        } else if (recordings.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = theme.textMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = stringResource(R.string.vault_empty),
                        color = theme.textMuted,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        } else {
            val filteredRecordings by viewModel.filteredRecordings.collectAsStateWithLifecycle()
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .testTag("vault_recordings_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredRecordings, key = { it.id }) { item ->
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
                        onExport = { viewModel.exportRecording(context, item) },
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
                borderColor = if (selectedIds.isNotEmpty()) theme.primary else theme.border,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_batch_actions_bar")
            ) {
                if (selectedIds.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "TAP ITEMS ABOVE TO SELECT • BATCH DELETE, SHARE, OR EXPORT",
                            color = theme.textMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Batch Delete Button
                        Button(
                            onClick = { showBatchDeleteConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = RedEmergency),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("batch_delete_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "DELETE (${selectedIds.size})",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Batch Share Button
                        Button(
                            onClick = { viewModel.shareSelected(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = theme.primary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("batch_share_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "SHARE (${selectedIds.size})",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Batch Export Button
                        Button(
                            onClick = { viewModel.exportSelected(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = GreenSuccess),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("batch_export_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "EXPORT (${selectedIds.size})",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    // Single Deletion Confirmation Dialog
    if (recordingToDelete != null) {
        val target = recordingToDelete!!
        AlertDialog(
            onDismissRequest = { recordingToDelete = null },
            title = {
                Text(
                    text = stringResource(R.string.confirm_delete_title),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = RedEmergency
                )
            },
            text = {
                Text(
                    text = "${stringResource(R.string.confirm_delete_message)}\n\nFile: ${target.fileName}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = theme.textSecondary
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        viewModel.deleteRecording(target)
                        recordingToDelete = null
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = RedEmergency,
                        contentColor = theme.textPrimary
                    ),
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text("Delete", fontFamily = FontFamily.Monospace)
                }
            },
            dismissButton = {
                TextButton(onClick = { recordingToDelete = null }) {
                    Text("Cancel", color = theme.textMuted, fontFamily = FontFamily.Monospace)
                }
            },
            containerColor = theme.surfaceElevated
        )
    }

    // Batch Deletion Confirmation Dialog
    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = {
                Text(
                    text = "DELETE ${selectedIds.size} ITEMS?",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = RedEmergency
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to permanently delete all ${selectedIds.size} selected items from your vault? This cannot be undone.",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = theme.textSecondary
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        viewModel.deleteSelected(context)
                        showBatchDeleteConfirm = false
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = RedEmergency,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_batch_delete_button")
                ) {
                    Text("Delete Selected", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("Cancel", color = theme.textMuted, fontFamily = FontFamily.Monospace)
                }
            },
            containerColor = theme.surfaceElevated
        )
    }

    // Built-in In-App Media Player Dialog
    if (activePlayerRecording != null) {
        BuiltInMediaPlayerDialog(
            recording = activePlayerRecording!!,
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
    if (activeEditorRecording != null) {
        MediaEditorDialog(
            recording = activeEditorRecording!!,
            storageRepository = viewModel.storageRepository,
            onDismiss = { activeEditorRecording = null },
            onMediaSavedOrExported = { _, _ ->
                activeEditorRecording = null
                viewModel.loadVault()
            }
        )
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

    val cardBorderColor = when {
        isSelected -> theme.primary
        isAudio && isPlayingAudio -> theme.primary
        else -> theme.border
    }

    CyberCard(
        borderColor = cardBorderColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = {
                    if (isMultiSelectMode) {
                        onToggleSelect()
                    } else {
                        onPlay()
                    }
                },
                onLongClick = onLongPress
            )
            .testTag("recording_card_${recording.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Multi-Select Checkbox / Indicator
            if (isMultiSelectMode) {
                IconButton(
                    onClick = onToggleSelect,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("select_item_btn_${recording.id}")
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = if (isSelected) "Selected" else "Not Selected",
                        tint = if (isSelected) theme.primary else theme.textMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Thumbnail / Icon
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(theme.surfaceElevated)
                    .border(
                        1.dp,
                        when {
                            isSelected -> theme.primary
                            isAudio && isPlayingAudio -> theme.primary
                            else -> theme.primary.copy(alpha = 0.3f)
                        },
                        RoundedCornerShape(8.dp)
                    )
                    .clickable { onPlay() },
                contentAlignment = Alignment.Center
            ) {
                if (thumbnailBitmap != null) {
                    Image(
                        bitmap = thumbnailBitmap!!.asImageBitmap(),
                        contentDescription = "Thumbnail",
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
                        contentDescription = when {
                            isPhoto -> "Photo"
                            isAudio -> if (isPlayingAudio) "Stop Audio" else "Play Audio"
                            else -> "Play Video"
                        },
                        tint = theme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Info Details
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = recording.fileName,
                    color = when {
                        isSelected -> theme.primary
                        isAudio && isPlayingAudio -> theme.primary
                        else -> theme.textPrimary
                    },
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )

                Text(
                    text = recording.formattedDate,
                    color = theme.textMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            isPhoto -> "📷 PHOTO"
                            isAudio -> if (isPlayingAudio) "▶ PLAYING AUDIO" else "🎙️ AUDIO • ${recording.formattedDuration}"
                            else -> "⏱ ${recording.formattedDuration}"
                        },
                        color = theme.primary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "💾 ${recording.formattedSize}",
                        color = theme.textSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    if (!isPhoto && !isAudio) {
                        Icon(
                            imageVector = if (recording.audioRecorded) Icons.Filled.Mic else Icons.Filled.MicOff,
                            contentDescription = null,
                            tint = if (recording.audioRecorded) theme.primary else theme.textMuted,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            // Action Icons (visible only when not in multi-select mode)
            if (!isMultiSelectMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(32.dp).testTag("edit_btn_${recording.id}")
                    ) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = "Edit Media",
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.size(32.dp).testTag("share_btn_${recording.id}")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = theme.primary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onExport,
                        modifier = Modifier.size(32.dp).testTag("export_btn_${recording.id}")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = "Export", tint = theme.primary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp).testTag("delete_btn_${recording.id}")
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = RedEmergency, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
