package com.example.ui.media

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Filter
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.example.ui.theme.monoFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.media.CropAspectRatio
import com.example.media.MediaProcessor
import com.example.media.PhotoEditOptions
import com.example.media.PhotoFilter
import com.example.storage.RecordingSegment
import com.example.storage.StorageRepository
import com.example.ui.components.CyberCard
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalGlass
import com.example.ui.components.ambientBackground
import com.example.ui.theme.semantic
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MediaEditorDialog(
    recording: RecordingSegment,
    storageRepository: StorageRepository,
    onDismiss: () -> Unit,
    onMediaSavedOrExported: (savedFile: File, wasExported: Boolean) -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isPhoto = recording.fileName.endsWith(".jpg", ignoreCase = true)
    val isAudio = recording.fileName.endsWith(".m4a", ignoreCase = true)

    val onError: (Int) -> Unit = { messageRes ->
        scope.launch { snackbarHostState.showSnackbar(context.getString(messageRes)) }
    }

    // Sealed (encrypted) media is decrypted into the private plaintext cache for editing.
    var editable by remember(recording.id) { mutableStateOf<RecordingSegment?>(null) }
    var decryptFailed by remember(recording.id) { mutableStateOf(false) }
    LaunchedEffect(recording.id) {
        try {
            val plain = storageRepository.plaintextFile(recording.file)
            editable = recording.copy(filePath = plain.absolutePath)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            decryptFailed = true
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .ambientBackground()
                .testTag("media_editor_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar matching app styling
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LocalGlass.current.fillStrong)
                        .border(1.dp, LocalGlass.current.divider)
                        .padding(horizontal = dims.paddingMedium, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                when {
                                    isPhoto -> R.string.media_edit_photo
                                    isAudio -> R.string.media_trim_audio
                                    else -> R.string.media_trim_video
                                }
                            ),
                            color = theme.textPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = stringResource(R.string.media_original_kept),
                            color = theme.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                            .background(theme.surfaceElevated)
                            .testTag("close_editor_btn")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.media_close), tint = theme.textPrimary)
                    }
                }

                // Editor Body
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val ready = editable
                    when {
                        ready == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (decryptFailed) {
                                Text(
                                    stringResource(R.string.media_open_failed),
                                    color = theme.textPrimary,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                                )
                            } else {
                                CircularProgressIndicator(color = theme.textPrimary)
                            }
                        }
                        isPhoto -> PhotoEditorContent(ready, storageRepository, onMediaSavedOrExported, onError)
                        isAudio -> AudioEditorContent(ready, storageRepository, onMediaSavedOrExported, onError)
                        else -> VideoEditorContent(ready, storageRepository, onMediaSavedOrExported, onError)
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 80.dp)
            )
        }
    }
}

/** Tallest the tool panels may grow before they scroll, so the preview keeps some room. */
@Composable
private fun maxPanelHeight(): Dp = (LocalConfiguration.current.screenHeightDp * 0.4f).dp

/** Landscape phones: the editor scrolls as a whole and the preview gets a fixed height. */
@Composable
private fun isShortScreen(): Boolean = LocalConfiguration.current.screenHeightDp < 480

private val ShortScreenPreviewHeight = 220.dp

/** The "save to vault" and "export" pair shared by the three editors. */
@Composable
private fun EditorActions(
    isProcessing: Boolean,
    enabled: Boolean,
    saveIcon: ImageVector,
    saveTag: String,
    exportLabel: Int,
    exportTag: String,
    onSave: () -> Unit,
    onExport: () -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current

    if (isProcessing) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(color = theme.primary, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.media_processing), color = theme.textPrimary)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onSave,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = theme.primary,
                contentColor = MaterialTheme.semantic.onAccent
            ),
            shape = RoundedCornerShape(dims.cornerRadiusSmall),
            contentPadding = PaddingValues(8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(saveTag)
        ) {
            Icon(saveIcon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.media_save_vault), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }

        OutlinedButton(
            onClick = onExport,
            enabled = enabled,
            shape = RoundedCornerShape(dims.cornerRadiusSmall),
            contentPadding = PaddingValues(8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(exportTag)
        ) {
            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(exportLabel), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

// ==========================================
// 1. PHOTO EDITOR
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoEditorContent(
    recording: RecordingSegment,
    storageRepository: StorageRepository,
    onDone: (File, Boolean) -> Unit,
    onError: (Int) -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var flipHorizontal by remember { mutableStateOf(false) }
    var cropRatio by remember { mutableStateOf(CropAspectRatio.ORIGINAL) }
    var filter by remember { mutableStateOf(PhotoFilter.NONE) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1.0f) }
    var saturation by remember { mutableFloatStateOf(1.0f) }
    var addTimestampWatermark by remember { mutableStateOf(false) }

    var isProcessing by remember { mutableStateOf(false) }
    var activeTab by remember { mutableIntStateOf(0) } // 0: Crop/Rotate, 1: Filters, 2: Adjust

    val viewportBg = if (theme.isDark) Color(0xFF04060A) else Color(0xFF0F172A)

    val metrics = context.resources.displayMetrics
    val previewMaxDimension = maxOf(metrics.widthPixels, metrics.heightPixels)

    // recording.file is the decrypted copy, never the sealed vault file.
    LaunchedEffect(recording.id) {
        sourceBitmap = withContext(Dispatchers.IO) {
            // Oriented like the saved result, which bakes EXIF rotation in before editing.
            MediaProcessor.decodeSampledBitmap(recording.file, previewMaxDimension)
                ?.let { applyExifOrientation(recording.file, it) }
        }
    }

    fun options() = PhotoEditOptions(
        rotationDegrees = rotationDegrees,
        flipHorizontal = flipHorizontal,
        cropRatio = cropRatio,
        filter = filter,
        brightness = brightness,
        contrast = contrast,
        saturation = saturation,
        overlayText = if (addTimestampWatermark) "SG-VERIFIED • ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}" else null
    )

    val shortScreen = isShortScreen()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (shortScreen) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingSmall)
    ) {
        // Preview Canvas Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (shortScreen) Modifier.height(ShortScreenPreviewHeight) else Modifier.weight(1f))
                .clip(RoundedCornerShape(dims.cornerRadiusMedium))
                .background(viewportBg)
                .border(1.dp, theme.border, RoundedCornerShape(dims.cornerRadiusMedium)),
            contentAlignment = Alignment.Center
        ) {
            val preview = sourceBitmap
            if (preview != null) {
                // Color Matrix for live rendering
                val cm = remember(brightness, contrast, saturation, filter) {
                    val matrix = ColorMatrix()
                    if (saturation != 1.0f) {
                        matrix.setToSaturation(saturation)
                    }
                    if (contrast != 1.0f || brightness != 0f) {
                        val scale = contrast
                        val translate = brightness + (1f - scale) * 128f
                        val contrastMat = ColorMatrix(
                            floatArrayOf(
                                scale, 0f, 0f, 0f, translate,
                                0f, scale, 0f, 0f, translate,
                                0f, 0f, scale, 0f, translate,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                        matrix.timesAssign(contrastMat)
                    }
                    when (filter) {
                        PhotoFilter.MONOCHROME -> {
                            val mono = ColorMatrix()
                            mono.setToSaturation(0f)
                            matrix.timesAssign(mono)
                        }
                        PhotoFilter.SEPIA -> {
                            val sepia = ColorMatrix(
                                floatArrayOf(
                                    0.393f, 0.769f, 0.189f, 0f, 0f,
                                    0.349f, 0.686f, 0.168f, 0f, 0f,
                                    0.272f, 0.534f, 0.131f, 0f, 0f,
                                    0f, 0f, 0f, 1f, 0f
                                )
                            )
                            matrix.timesAssign(sepia)
                        }
                        PhotoFilter.CYBER_CYAN -> {
                            val cyan = ColorMatrix(
                                floatArrayOf(
                                    0.2f, 0.5f, 0.3f, 0f, -20f,
                                    0.1f, 1.2f, 0.2f, 0f, 30f,
                                    0.1f, 0.4f, 1.3f, 0f, 40f,
                                    0f, 0f, 0f, 1f, 0f
                                )
                            )
                            matrix.timesAssign(cyan)
                        }
                        PhotoFilter.NIGHT_VISION -> {
                            val green = ColorMatrix(
                                floatArrayOf(
                                    0.1f, 0.1f, 0.1f, 0f, -30f,
                                    0.4f, 1.4f, 0.4f, 0f, 40f,
                                    0.1f, 0.1f, 0.1f, 0f, -30f,
                                    0f, 0f, 0f, 1f, 0f
                                )
                            )
                            matrix.timesAssign(green)
                        }
                        PhotoFilter.VIVID_CONTRAST -> {
                            val vivid = ColorMatrix()
                            vivid.setToSaturation(1.6f)
                            matrix.timesAssign(vivid)
                        }
                        PhotoFilter.NONE -> {}
                    }
                    matrix
                }

                Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = stringResource(R.string.media_preview_description),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .graphicsLayer {
                            this.rotationZ = rotationDegrees.toFloat()
                            this.scaleX = if (flipHorizontal) -1f else 1f
                        },
                    colorFilter = ColorFilter.colorMatrix(cm),
                    contentScale = if (cropRatio == CropAspectRatio.SQUARE_1_1) ContentScale.Crop else ContentScale.Fit
                )

                if (addTimestampWatermark) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xBB000000))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "SG-VERIFIED • ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontFamily = monoFont,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                CircularProgressIndicator(color = theme.primary)
            }
        }

        // Tabs Styled to match App
        TabRow(
            selectedTabIndex = activeTab,
            containerColor = theme.surface,
            contentColor = theme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                .border(1.dp, theme.border, RoundedCornerShape(dims.cornerRadiusSmall))
        ) {
            val tabs = listOf(
                R.string.media_tab_transform to Icons.Filled.RotateRight,
                R.string.media_tab_filters to Icons.Filled.Filter,
                R.string.media_tab_adjust to Icons.Filled.Tune
            )
            tabs.forEachIndexed { index, (label, icon) ->
                val tint = if (activeTab == index) theme.primary else theme.textSecondary
                Tab(
                    selected = activeTab == index,
                    onClick = { activeTab = index },
                    text = {
                        Text(
                            stringResource(label),
                            fontWeight = if (activeTab == index) FontWeight.Bold else FontWeight.Normal,
                            color = tint
                        )
                    },
                    icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint) }
                )
            }
        }

        // Active Tool Sub-Panel
        CyberCard(
            borderColor = null,
            modifier = Modifier.fillMaxWidth().heightIn(max = maxPanelHeight())
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        // Transform: Rotate, Flip, Aspect Ratio
                        SectionLabel(R.string.media_rotation)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { rotationDegrees = (rotationDegrees + 90) % 360 },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = theme.surfaceElevated,
                                    contentColor = theme.textPrimary
                                ),
                                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.media_rotate, rotationDegrees))
                            }

                            FilterChip(
                                selected = flipHorizontal,
                                onClick = { flipHorizontal = !flipHorizontal },
                                label = { Text(stringResource(R.string.media_flip)) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }

                        SectionLabel(R.string.media_crop)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CropAspectRatio.entries.forEach { ratio ->
                                FilterChip(
                                    selected = cropRatio == ratio,
                                    onClick = { cropRatio = ratio },
                                    label = {
                                        Text(
                                            if (ratio == CropAspectRatio.ORIGINAL) {
                                                stringResource(R.string.media_crop_original)
                                            } else {
                                                ratio.label
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    }
                    1 -> {
                        // Filters & Watermark
                        SectionLabel(R.string.media_presets)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PhotoFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = filter == f,
                                    onClick = { filter = f },
                                    label = { Text(stringResource(filterLabel(f))) }
                                )
                            }
                        }

                        SwitchRow(
                            label = R.string.media_watermark,
                            checked = addTimestampWatermark,
                            onCheckedChange = { addTimestampWatermark = it }
                        )
                    }
                    2 -> {
                        // Sliders
                        LabeledSlider(
                            label = stringResource(R.string.media_brightness, brightness.toInt()),
                            value = brightness,
                            range = -80f..80f,
                            onValueChange = { brightness = it }
                        )
                        LabeledSlider(
                            label = stringResource(R.string.media_contrast, String.format(Locale.US, "%.1fx", contrast)),
                            value = contrast,
                            range = 0.5f..2.0f,
                            onValueChange = { contrast = it }
                        )
                        LabeledSlider(
                            label = stringResource(R.string.media_saturation, String.format(Locale.US, "%.1fx", saturation)),
                            value = saturation,
                            range = 0f..2.0f,
                            onValueChange = { saturation = it }
                        )
                        TextButton(
                            onClick = { brightness = 0f; contrast = 1f; saturation = 1f },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.media_reset), color = theme.primary)
                        }
                    }
                }
            }
        }

        // Action Buttons: Save Copy to Vault & Export to Gallery
        EditorActions(
            isProcessing = isProcessing,
            enabled = !isProcessing && sourceBitmap != null,
            saveIcon = Icons.Filled.Save,
            saveTag = "save_photo_vault_btn",
            exportLabel = R.string.media_export_gallery,
            exportTag = "export_photo_gallery_btn",
            onSave = {
                scope.launch {
                    isProcessing = true
                    val editedFile = storageRepository.createEditedVaultFile(recording.fileName, "jpg")
                    val success = MediaProcessor.editPhoto(recording.file, editedFile, options())
                    isProcessing = false
                    if (success) {
                        withContext(Dispatchers.IO) { storageRepository.sealMediaFile(editedFile) }
                        onDone(editedFile, false)
                    } else {
                        onError(R.string.media_save_failed)
                    }
                }
            },
            onExport = {
                scope.launch {
                    isProcessing = true
                    val tempFile = File(context.cacheDir, "EXPORT_PHOTO_${System.currentTimeMillis()}.jpg")
                    val processed = MediaProcessor.editPhoto(recording.file, tempFile, options())
                    if (processed) {
                        val uri = storageRepository.exportCustomFileToPublicStorage(tempFile)
                        tempFile.delete()
                        isProcessing = false
                        if (uri != null) {
                            onDone(recording.file, true)
                        } else {
                            onError(R.string.media_export_failed)
                        }
                    } else {
                        isProcessing = false
                        onError(R.string.media_processing_failed)
                    }
                }
            }
        )
    }
}

private fun filterLabel(filter: PhotoFilter): Int = when (filter) {
    PhotoFilter.NONE -> R.string.media_filter_none
    PhotoFilter.MONOCHROME -> R.string.media_filter_monochrome
    PhotoFilter.SEPIA -> R.string.media_filter_sepia
    PhotoFilter.CYBER_CYAN -> R.string.media_filter_cyan
    PhotoFilter.NIGHT_VISION -> R.string.media_filter_night
    PhotoFilter.VIVID_CONTRAST -> R.string.media_filter_vivid
}

@Composable
private fun SectionLabel(label: Int) {
    Text(
        text = stringResource(label),
        color = LocalCustomTheme.current.textSecondary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.semantics { heading() }
    )
}

/** A labelled switch that is one focusable node covering the whole row. */
@Composable
private fun SwitchRow(label: Int, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(label),
            color = LocalCustomTheme.current.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val theme = LocalCustomTheme.current
    Column {
        Text(label, color = theme.textSecondary, style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = theme.primary,
                activeTrackColor = theme.primary,
                inactiveTrackColor = theme.border
            ),
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}

/** Start, length and end readouts above a trim slider. */
@Composable
private fun TrimTimes(startMs: Long, endMs: Long) {
    val theme = LocalCustomTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(
            R.string.media_start_time to startMs,
            R.string.media_trimmed_length to endMs - startMs,
            R.string.media_end_time to endMs
        ).forEach { (label, value) ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}
            ) {
                Text(
                    stringResource(label),
                    color = theme.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
                Text(
                    formatMs(value),
                    color = theme.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = monoFont,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Single-tap alternatives to dragging the trim handles. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NudgeButtons(
    startMs: Long,
    endMs: Long,
    totalMs: Long,
    onStart: (Long) -> Unit,
    onEnd: (Long) -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf<Pair<Int, () -> Unit>>(
            R.string.media_start_earlier to { onStart((startMs - 500).coerceAtLeast(0L)) },
            R.string.media_start_later to { onStart((startMs + 500).coerceAtMost((endMs - 500).coerceAtLeast(0L))) },
            R.string.media_end_earlier to { onEnd((endMs - 500).coerceAtLeast((startMs + 500).coerceAtMost(totalMs))) },
            R.string.media_end_later to { onEnd((endMs + 500).coerceAtMost(totalMs)) }
        ).forEach { (label, action) ->
            FilledTonalButton(
                onClick = action,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = theme.surfaceElevated,
                    contentColor = theme.textPrimary
                ),
                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(label))
            }
        }
    }
}

// ==========================================
// 2. VIDEO EDITOR (TRIMMER & MUTE)
// ==========================================
@Composable
private fun VideoEditorContent(
    recording: RecordingSegment,
    storageRepository: StorageRepository,
    onDone: (File, Boolean) -> Unit,
    onError: (Int) -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val totalDurationMs = remember(recording.durationMs) {
        if (recording.durationMs > 0) recording.durationMs else 10000L
    }

    var startMs by remember { mutableLongStateOf(0L) }
    var endMs by remember { mutableLongStateOf(totalDurationMs) }
    var muteAudio by remember { mutableStateOf(!recording.audioRecorded) }
    var isProcessing by remember { mutableStateOf(false) }

    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPlayingPreview by remember { mutableStateOf(false) }

    val viewportBg = if (theme.isDark) Color(0xFF04060A) else Color(0xFF0F172A)

    DisposableEffect(Unit) {
        onDispose {
            try {
                videoViewRef?.stopPlayback()
            } catch (_: Exception) {}
        }
    }

    val shortScreen = isShortScreen()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (shortScreen) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingSmall)
    ) {
        // Video Preview Player Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (shortScreen) Modifier.height(ShortScreenPreviewHeight) else Modifier.weight(1f))
                .clip(RoundedCornerShape(dims.cornerRadiusMedium))
                .background(viewportBg)
                .border(1.dp, theme.border, RoundedCornerShape(dims.cornerRadiusMedium)),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoPath(recording.filePath)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            seekTo(startMs.toInt())
                            start()
                            isPlayingPreview = true
                        }
                        videoViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Play / Pause Overlay Button
            IconButton(
                onClick = {
                    videoViewRef?.let { vv ->
                        if (vv.isPlaying) {
                            vv.pause()
                            isPlayingPreview = false
                        } else {
                            vv.seekTo(startMs.toInt())
                            vv.start()
                            isPlayingPreview = true
                        }
                    }
                },
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(theme.primary)
            ) {
                Icon(
                    imageVector = if (isPlayingPreview) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(if (isPlayingPreview) R.string.media_pause else R.string.media_play),
                    tint = MaterialTheme.semantic.onAccent,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        // Trimmer Control Panel
        CyberCard(
            borderColor = theme.primary.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth().heightIn(max = maxPanelHeight())
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrimTimes(startMs, endMs)

                RangeSlider(
                    value = startMs.toFloat()..endMs.toFloat(),
                    onValueChange = { range ->
                        startMs = range.start.toLong().coerceAtLeast(0L)
                        endMs = range.endInclusive.toLong().coerceAtMost(totalDurationMs)
                        videoViewRef?.seekTo(startMs.toInt())
                    },
                    valueRange = 0f..totalDurationMs.toFloat().coerceAtLeast(1000f),
                    colors = SliderDefaults.colors(
                        thumbColor = theme.primary,
                        activeTrackColor = theme.primary,
                        inactiveTrackColor = theme.border
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                NudgeButtons(
                    startMs = startMs,
                    endMs = endMs,
                    totalMs = totalDurationMs,
                    onStart = {
                        startMs = it
                        videoViewRef?.seekTo(it.toInt())
                    },
                    onEnd = { endMs = it }
                )

                SwitchRow(
                    label = R.string.media_mute,
                    checked = muteAudio,
                    onCheckedChange = { muteAudio = it }
                )
            }
        }

        // Action Buttons: Save Trimmed Copy to Vault & Export to Public Movies
        EditorActions(
            isProcessing = isProcessing,
            enabled = !isProcessing,
            saveIcon = Icons.Filled.ContentCut,
            saveTag = "save_video_vault_btn",
            exportLabel = R.string.media_export_movies,
            exportTag = "export_video_movies_btn",
            onSave = {
                scope.launch {
                    isProcessing = true
                    val editedFile = storageRepository.createEditedVaultFile(recording.fileName, "mp4")
                    val success = MediaProcessor.trimVideo(
                        sourceFile = recording.file,
                        outputFile = editedFile,
                        startMs = startMs,
                        endMs = endMs,
                        muteAudio = muteAudio
                    )
                    isProcessing = false
                    if (success) {
                        withContext(Dispatchers.IO) { storageRepository.sealMediaFile(editedFile) }
                        onDone(editedFile, false)
                    } else {
                        onError(R.string.media_save_failed)
                    }
                }
            },
            onExport = {
                scope.launch {
                    isProcessing = true
                    val tempFile = File(context.cacheDir, "EXPORT_VIDEO_${System.currentTimeMillis()}.mp4")
                    val trimmed = MediaProcessor.trimVideo(
                        sourceFile = recording.file,
                        outputFile = tempFile,
                        startMs = startMs,
                        endMs = endMs,
                        muteAudio = muteAudio
                    )
                    if (trimmed) {
                        val uri = storageRepository.exportCustomFileToPublicStorage(tempFile)
                        tempFile.delete()
                        isProcessing = false
                        if (uri != null) {
                            onDone(recording.file, true)
                        } else {
                            onError(R.string.media_export_failed)
                        }
                    } else {
                        isProcessing = false
                        onError(R.string.media_processing_failed)
                    }
                }
            }
        )
    }
}

// ==========================================
// 3. AUDIO EDITOR (TRIMMER)
// ==========================================
@Composable
private fun AudioEditorContent(
    recording: RecordingSegment,
    storageRepository: StorageRepository,
    onDone: (File, Boolean) -> Unit,
    onError: (Int) -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val totalDurationMs = remember(recording.durationMs) {
        if (recording.durationMs > 0) recording.durationMs else 10000L
    }

    var startMs by remember { mutableLongStateOf(0L) }
    var endMs by remember { mutableLongStateOf(totalDurationMs) }
    var isProcessing by remember { mutableStateOf(false) }

    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlayingRange by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val mp = MediaPlayer().apply {
            try {
                setDataSource(context, Uri.fromFile(recording.file))
                prepare()
            } catch (_: Exception) {}
        }
        mediaPlayer = mp
        onDispose {
            try {
                mp.stop()
                mp.release()
            } catch (_: Exception) {}
        }
    }

    // Monitor playback when previewing range
    LaunchedEffect(isPlayingRange) {
        if (isPlayingRange) {
            while (isActive && isPlayingRange) {
                val current = mediaPlayer?.currentPosition ?: 0
                if (current >= endMs) {
                    mediaPlayer?.pause()
                    mediaPlayer?.seekTo(startMs.toInt())
                    isPlayingRange = false
                }
                delay(100)
            }
        }
    }

    val shortScreen = isShortScreen()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (shortScreen) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingSmall)
    ) {
        // Waveform Animation Card styled with theme
        CyberCard(
            borderColor = theme.primary.copy(alpha = 0.5f),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (shortScreen) Modifier.height(ShortScreenPreviewHeight) else Modifier.weight(1f))
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Waveform equalizer bars
                AudioEqualizerAnimation(
                    isPlaying = isPlayingRange,
                    barColor = theme.primary,
                    modifier = Modifier.height(80.dp).fillMaxWidth()
                )

                Spacer(Modifier.height(14.dp))

                Text(
                    text = recording.fileName,
                    color = theme.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = stringResource(R.string.media_total_length, formatMs(totalDurationMs)),
                    color = theme.textSecondary,
                    style = MaterialTheme.typography.bodySmall
                )

                Spacer(Modifier.height(14.dp))

                // Play / Pause Preview Range
                FilledTonalButton(
                    onClick = {
                        mediaPlayer?.let { mp ->
                            if (isPlayingRange) {
                                mp.pause()
                                isPlayingRange = false
                            } else {
                                mp.seekTo(startMs.toInt())
                                mp.start()
                                isPlayingRange = true
                            }
                        }
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = theme.surfaceElevated,
                        contentColor = theme.textPrimary
                    ),
                    shape = RoundedCornerShape(dims.cornerRadiusSmall),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = if (isPlayingRange) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isPlayingRange) R.string.media_pause_preview else R.string.media_play_section
                        ),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Trimmer Range Slider & Nudge Panel
        CyberCard(
            borderColor = null,
            modifier = Modifier.fillMaxWidth().heightIn(max = maxPanelHeight())
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrimTimes(startMs, endMs)

                RangeSlider(
                    value = startMs.toFloat()..endMs.toFloat(),
                    onValueChange = { range ->
                        startMs = range.start.toLong().coerceAtLeast(0L)
                        endMs = range.endInclusive.toLong().coerceAtMost(totalDurationMs)
                    },
                    valueRange = 0f..totalDurationMs.toFloat().coerceAtLeast(1000f),
                    colors = SliderDefaults.colors(
                        thumbColor = theme.primary,
                        activeTrackColor = theme.primary,
                        inactiveTrackColor = theme.border
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                NudgeButtons(
                    startMs = startMs,
                    endMs = endMs,
                    totalMs = totalDurationMs,
                    onStart = { startMs = it },
                    onEnd = { endMs = it }
                )
            }
        }

        // Action Buttons: Save Copy to Vault & Export to Public Music
        EditorActions(
            isProcessing = isProcessing,
            enabled = !isProcessing,
            saveIcon = Icons.Filled.ContentCut,
            saveTag = "save_audio_vault_btn",
            exportLabel = R.string.media_export_music,
            exportTag = "export_audio_music_btn",
            onSave = {
                scope.launch {
                    isProcessing = true
                    val editedFile = storageRepository.createEditedVaultFile(recording.fileName, "m4a")
                    val success = MediaProcessor.trimAudio(
                        sourceFile = recording.file,
                        outputFile = editedFile,
                        startMs = startMs,
                        endMs = endMs
                    )
                    isProcessing = false
                    if (success) {
                        withContext(Dispatchers.IO) { storageRepository.sealMediaFile(editedFile) }
                        onDone(editedFile, false)
                    } else {
                        onError(R.string.media_save_failed)
                    }
                }
            },
            onExport = {
                scope.launch {
                    isProcessing = true
                    val tempFile = File(context.cacheDir, "EXPORT_AUDIO_${System.currentTimeMillis()}.m4a")
                    val trimmed = MediaProcessor.trimAudio(
                        sourceFile = recording.file,
                        outputFile = tempFile,
                        startMs = startMs,
                        endMs = endMs
                    )
                    if (trimmed) {
                        val uri = storageRepository.exportCustomFileToPublicStorage(tempFile)
                        tempFile.delete()
                        isProcessing = false
                        if (uri != null) {
                            onDone(recording.file, true)
                        } else {
                            onError(R.string.media_export_failed)
                        }
                    } else {
                        isProcessing = false
                        onError(R.string.media_processing_failed)
                    }
                }
            }
        )
    }
}

@Composable
fun AudioEqualizerAnimation(
    isPlaying: Boolean,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val barCount = 18
    val infiniteTransition = rememberInfiniteTransition(label = "audio_bars")
    val animate = isPlaying && !rememberReducedMotion()

    val animations = (0 until barCount).map { i ->
        val duration = remember(i) { 350 + (i % 5) * 90 }
        val target = remember(i) { 0.2f + (i % 7) * 0.12f }
        infiniteTransition.animateFloat(
            initialValue = 0.15f,
            targetValue = if (animate) target.coerceIn(0.2f, 1.0f) else 0.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = duration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar_$i"
        )
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom
    ) {
        animations.forEach { animatedHeight ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight(animatedHeight.value)
                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                    .background(barColor)
            )
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    val dec = (ms % 1000) / 100
    return String.format(Locale.US, "%02d:%02d.%d", min, sec, dec)
}
