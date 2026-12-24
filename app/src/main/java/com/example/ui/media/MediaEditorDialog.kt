package com.example.ui.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Filter
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.media.CropAspectRatio
import com.example.media.MediaProcessor
import com.example.media.PhotoEditOptions
import com.example.media.PhotoFilter
import com.example.storage.RecordingSegment
import com.example.storage.StorageRepository
import com.example.ui.components.CyberCard
import com.example.ui.components.TechBadge
import com.example.ui.theme.GreenSuccess
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.RedEmergency
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val isPhoto = recording.fileName.endsWith(".jpg", ignoreCase = true)
    val isAudio = recording.fileName.endsWith(".m4a", ignoreCase = true)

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
                .background(theme.background)
                .testTag("media_editor_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar matching app styling
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.surface)
                        .border(0.5.dp, theme.border)
                        .padding(horizontal = dims.paddingMedium, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TechBadge(
                            text = when {
                                isPhoto -> "EDIT PHOTO"
                                isAudio -> "TRIM AUDIO"
                                else -> "TRIM VIDEO"
                            },
                            accentColor = theme.primary
                        )

                        Text(
                            text = "Original Kept Intact",
                            color = GreenSuccess,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                            .background(theme.surfaceElevated)
                            .testTag("close_editor_btn")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = theme.textMuted, modifier = Modifier.size(18.dp))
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
                                    "Could not open this item",
                                    color = theme.textPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                            } else {
                                CircularProgressIndicator(color = theme.textPrimary)
                            }
                        }
                        isPhoto -> PhotoEditorContent(
                            recording = ready,
                            storageRepository = storageRepository,
                            onDone = onMediaSavedOrExported,
                            onCancel = onDismiss
                        )
                        isAudio -> AudioEditorContent(
                            recording = ready,
                            storageRepository = storageRepository,
                            onDone = onMediaSavedOrExported,
                            onCancel = onDismiss
                        )
                        else -> VideoEditorContent(
                            recording = ready,
                            storageRepository = storageRepository,
                            onDone = onMediaSavedOrExported,
                            onCancel = onDismiss
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// 1. PHOTO EDITOR
// ==========================================
@Composable
private fun PhotoEditorContent(
    recording: RecordingSegment,
    storageRepository: StorageRepository,
    onDone: (File, Boolean) -> Unit,
    onCancel: () -> Unit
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
    val onPrimaryColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White

    val metrics = context.resources.displayMetrics
    val previewMaxDimension = maxOf(metrics.widthPixels, metrics.heightPixels)

    // recording.file is the decrypted copy, never the sealed vault file.
    LaunchedEffect(recording.id) {
        sourceBitmap = withContext(Dispatchers.IO) {
            MediaProcessor.decodeSampledBitmap(recording.file, previewMaxDimension)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingSmall)
    ) {
        // Preview Canvas Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(dims.cornerRadiusMedium))
                .background(viewportBg)
                .border(1.dp, theme.border, RoundedCornerShape(dims.cornerRadiusMedium)),
            contentAlignment = Alignment.Center
        ) {
            if (sourceBitmap != null) {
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
                    bitmap = sourceBitmap!!.asImageBitmap(),
                    contentDescription = "Editing preview",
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
                            .border(1.dp, theme.primary.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "SG-PROOF • ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}",
                            color = theme.primary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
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
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[activeTab]),
                    color = theme.primary
                )
            },
            modifier = Modifier
                .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                .border(1.dp, theme.border, RoundedCornerShape(dims.cornerRadiusSmall))
        ) {
            Tab(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                text = {
                    Text(
                        "TRANSFORM",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = if (activeTab == 0) FontWeight.Bold else FontWeight.Normal,
                        color = if (activeTab == 0) theme.primary else theme.textMuted
                    )
                },
                icon = {
                    Icon(
                        Icons.Filled.RotateRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (activeTab == 0) theme.primary else theme.textMuted
                    )
                }
            )
            Tab(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                text = {
                    Text(
                        "FILTERS",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = if (activeTab == 1) FontWeight.Bold else FontWeight.Normal,
                        color = if (activeTab == 1) theme.primary else theme.textMuted
                    )
                },
                icon = {
                    Icon(
                        Icons.Filled.Filter,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (activeTab == 1) theme.primary else theme.textMuted
                    )
                }
            )
            Tab(
                selected = activeTab == 2,
                onClick = { activeTab = 2 },
                text = {
                    Text(
                        "ADJUST",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = if (activeTab == 2) FontWeight.Bold else FontWeight.Normal,
                        color = if (activeTab == 2) theme.primary else theme.textMuted
                    )
                },
                icon = {
                    Icon(
                        Icons.Filled.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (activeTab == 2) theme.primary else theme.textMuted
                    )
                }
            )
        }

        // Active Tool Sub-Panel
        CyberCard(
            borderColor = theme.border,
            modifier = Modifier.fillMaxWidth().height(140.dp)
        ) {
            when (activeTab) {
                0 -> {
                    // Transform: Rotate, Flip, Aspect Ratio
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("ROTATION & FLIP", color = theme.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { rotationDegrees = (rotationDegrees + 90) % 360 },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = theme.surfaceElevated,
                                        contentColor = theme.textPrimary
                                    ),
                                    shape = RoundedCornerShape(dims.cornerRadiusSmall),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(14.dp), tint = theme.primary)
                                    Spacer(Modifier.width(4.dp))
                                    Text("+90° ($rotationDegrees°)", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }

                                FilledTonalButton(
                                    onClick = { flipHorizontal = !flipHorizontal },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = if (flipHorizontal) theme.primary.copy(alpha = 0.2f) else theme.surfaceElevated,
                                        contentColor = if (flipHorizontal) theme.primary else theme.textPrimary
                                    ),
                                    shape = RoundedCornerShape(dims.cornerRadiusSmall),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.Filled.Flip, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (flipHorizontal) theme.primary else theme.textSecondary)
                                    Spacer(Modifier.width(4.dp))
                                    Text("FLIP H", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }

                        Text("CROP ASPECT RATIO", color = theme.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CropAspectRatio.entries.forEach { ratio ->
                                val selected = cropRatio == ratio
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                                        .background(if (selected) theme.primary else theme.surfaceElevated)
                                        .border(1.dp, if (selected) theme.primary else theme.border, RoundedCornerShape(dims.cornerRadiusSmall))
                                        .clickable { cropRatio = ratio }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = ratio.label,
                                        color = if (selected) onPrimaryColor else theme.textPrimary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
                1 -> {
                    // Filters & Watermark
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("COLOR PRESETS", color = theme.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PhotoFilter.entries.forEach { f ->
                                val selected = filter == f
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                                        .background(if (selected) theme.primary else theme.surfaceElevated)
                                        .border(1.dp, if (selected) theme.primary else theme.border, RoundedCornerShape(dims.cornerRadiusSmall))
                                        .clickable { filter = f }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = f.name.replace("_", " "),
                                        color = if (selected) onPrimaryColor else theme.textPrimary,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("SECURITY WATERMARK", color = theme.textPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            Switch(
                                checked = addTimestampWatermark,
                                onCheckedChange = { addTimestampWatermark = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = theme.primary,
                                    checkedTrackColor = theme.primary.copy(alpha = 0.3f),
                                    uncheckedThumbColor = theme.textMuted,
                                    uncheckedTrackColor = theme.surfaceElevated
                                )
                            )
                        }
                    }
                }
                2 -> {
                    // Sliders
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("BRIGHTNESS: ${brightness.toInt()}", color = theme.textSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            Text("CONTRAST: ${String.format(Locale.US, "%.1fx", contrast)}", color = theme.textSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        }
                        Slider(
                            value = brightness,
                            onValueChange = { brightness = it },
                            valueRange = -80f..80f,
                            colors = SliderDefaults.colors(
                                thumbColor = theme.primary,
                                activeTrackColor = theme.primary,
                                inactiveTrackColor = theme.border
                            )
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("SATURATION: ${String.format(Locale.US, "%.1fx", saturation)}", color = theme.textSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            TextButton(onClick = { brightness = 0f; contrast = 1f; saturation = 1f }) {
                                Text("RESET", fontSize = 10.sp, color = theme.primary, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Slider(
                            value = saturation,
                            onValueChange = { saturation = it },
                            valueRange = 0f..2.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = theme.primary,
                                activeTrackColor = theme.primary,
                                inactiveTrackColor = theme.border
                            )
                        )
                    }
                }
            }
        }

        // Action Buttons: Save Copy to Vault & Export to Gallery
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    scope.launch {
                        isProcessing = true
                        val editedFile = storageRepository.createEditedVaultFile(recording.fileName, "jpg")
                        val options = PhotoEditOptions(
                            rotationDegrees = rotationDegrees,
                            flipHorizontal = flipHorizontal,
                            cropRatio = cropRatio,
                            filter = filter,
                            brightness = brightness,
                            contrast = contrast,
                            saturation = saturation,
                            overlayText = if (addTimestampWatermark) "SG-VERIFIED • ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}" else null
                        )
                        val success = MediaProcessor.editPhoto(recording.file, editedFile, options)
                        isProcessing = false
                        if (success) {
                            Toast.makeText(context, "Saved edited photo to Vault! Original kept intact.", Toast.LENGTH_LONG).show()
                            withContext(Dispatchers.IO) { storageRepository.sealMediaFile(editedFile) }
                            onDone(editedFile, false)
                        } else {
                            Toast.makeText(context, "Failed to edit photo", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isProcessing && sourceBitmap != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = theme.primary,
                    contentColor = onPrimaryColor
                ),
                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                modifier = Modifier.weight(1f).height(44.dp).testTag("save_photo_vault_btn")
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = onPrimaryColor, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp), tint = onPrimaryColor)
                    Spacer(Modifier.width(6.dp))
                    Text("SAVE TO VAULT", color = onPrimaryColor, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = {
                    scope.launch {
                        isProcessing = true
                        val tempFile = File(context.cacheDir, "EXPORT_PHOTO_${System.currentTimeMillis()}.jpg")
                        val options = PhotoEditOptions(
                            rotationDegrees = rotationDegrees,
                            flipHorizontal = flipHorizontal,
                            cropRatio = cropRatio,
                            filter = filter,
                            brightness = brightness,
                            contrast = contrast,
                            saturation = saturation,
                            overlayText = if (addTimestampWatermark) "SG-VERIFIED • ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}" else null
                        )
                        val processed = MediaProcessor.editPhoto(recording.file, tempFile, options)
                        if (processed) {
                            val uri = storageRepository.exportCustomFileToPublicStorage(tempFile)
                            tempFile.delete()
                            isProcessing = false
                            if (uri != null) {
                                Toast.makeText(context, "Exported photo to Pictures/SilentGuard! Original kept safe in vault.", Toast.LENGTH_LONG).show()
                                onDone(recording.file, true)
                            } else {
                                Toast.makeText(context, "Failed to export photo", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            isProcessing = false
                            Toast.makeText(context, "Processing failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isProcessing && sourceBitmap != null,
                colors = ButtonDefaults.buttonColors(containerColor = GreenSuccess, contentColor = Color.White),
                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                modifier = Modifier.weight(1f).height(44.dp).testTag("export_photo_gallery_btn")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("EXPORT GALLERY", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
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
    onCancel: () -> Unit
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
    val onPrimaryColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White

    DisposableEffect(Unit) {
        onDispose {
            try {
                videoViewRef?.stopPlayback()
            } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingSmall)
    ) {
        // Video Preview Player Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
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
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(theme.primary)
            ) {
                Icon(
                    imageVector = if (isPlayingPreview) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlayingPreview) "Pause" else "Play",
                    tint = onPrimaryColor,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        // Trimmer Control Panel
        CyberCard(
            borderColor = theme.primary.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Time Range Indicators
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("START TIME", color = theme.textMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(formatMs(startMs), color = theme.primary, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("TRIMMED LENGTH", color = theme.textMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(formatMs(endMs - startMs), color = GreenSuccess, fontSize = 14.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text("END TIME", color = theme.textMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(formatMs(endMs), color = theme.primary, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }

                // Range Slider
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

                // Quick Nudge Buttons & Audio Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilledTonalButton(
                            onClick = {
                                startMs = (startMs - 500).coerceAtLeast(0L)
                                videoViewRef?.seekTo(startMs.toInt())
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = theme.surfaceElevated,
                                contentColor = theme.textPrimary
                            ),
                            shape = RoundedCornerShape(dims.cornerRadiusSmall),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("-0.5s", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        }

                        FilledTonalButton(
                            onClick = {
                                startMs = (startMs + 500).coerceAtMost(endMs - 500)
                                videoViewRef?.seekTo(startMs.toInt())
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = theme.surfaceElevated,
                                contentColor = theme.textPrimary
                            ),
                            shape = RoundedCornerShape(dims.cornerRadiusSmall),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("+0.5s", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        }

                        FilledTonalButton(
                            onClick = {
                                endMs = (endMs - 500).coerceAtLeast(startMs + 500)
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = theme.surfaceElevated,
                                contentColor = theme.textPrimary
                            ),
                            shape = RoundedCornerShape(dims.cornerRadiusSmall),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("End -0.5s", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        }
                    }

                    // Audio Mute Toggle
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (muteAudio) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = null,
                            tint = if (muteAudio) RedEmergency else theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (muteAudio) "MUTE" else "AUDIO",
                            color = if (muteAudio) RedEmergency else theme.textPrimary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Switch(
                            checked = muteAudio,
                            onCheckedChange = { muteAudio = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = RedEmergency,
                                checkedTrackColor = RedEmergency.copy(alpha = 0.3f),
                                uncheckedThumbColor = theme.primary,
                                uncheckedTrackColor = theme.surfaceElevated
                            ),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }

        // Action Buttons: Save Trimmed Copy to Vault & Export to Public Movies
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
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
                            Toast.makeText(context, "Trimmed video saved to Vault! Original kept intact.", Toast.LENGTH_LONG).show()
                            withContext(Dispatchers.IO) { storageRepository.sealMediaFile(editedFile) }
                            onDone(editedFile, false)
                        } else {
                            Toast.makeText(context, "Failed to trim video", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = theme.primary,
                    contentColor = onPrimaryColor
                ),
                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                modifier = Modifier.weight(1f).height(44.dp).testTag("save_video_vault_btn")
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = onPrimaryColor, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp), tint = onPrimaryColor)
                    Spacer(Modifier.width(6.dp))
                    Text("SAVE TO VAULT", color = onPrimaryColor, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = {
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
                                Toast.makeText(context, "Exported trimmed video to Movies/SilentGuard! Original kept safe in vault.", Toast.LENGTH_LONG).show()
                                onDone(recording.file, true)
                            } else {
                                Toast.makeText(context, "Failed to export video", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            isProcessing = false
                            Toast.makeText(context, "Trimming failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = GreenSuccess, contentColor = Color.White),
                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                modifier = Modifier.weight(1f).height(44.dp).testTag("export_video_movies_btn")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("EXPORT MOVIES", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
        }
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
    onCancel: () -> Unit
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

    val onPrimaryColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(dims.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(dims.paddingMedium)
    ) {
        // Waveform Animation Card styled with theme
        CyberCard(
            borderColor = theme.primary.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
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
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Total File Length: ${formatMs(totalDurationMs)}",
                    color = theme.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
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
                        containerColor = theme.primary.copy(alpha = 0.15f),
                        contentColor = theme.primary
                    ),
                    shape = RoundedCornerShape(dims.cornerRadiusSmall)
                ) {
                    Icon(
                        imageVector = if (isPlayingRange) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isPlayingRange) "PAUSE PREVIEW" else "PLAY TRIMMED SECTION",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Trimmer Range Slider & Nudge Panel
        CyberCard(
            borderColor = theme.border,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("START TIME", color = theme.textMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(formatMs(startMs), color = theme.primary, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("TRIMMED AUDIO", color = theme.textMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(formatMs(endMs - startMs), color = GreenSuccess, fontSize = 14.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text("END TIME", color = theme.textMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Text(formatMs(endMs), color = theme.primary, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }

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

                // Quick Nudges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FilledTonalButton(
                        onClick = { startMs = (startMs - 500).coerceAtLeast(0L) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Start -0.5s", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }

                    FilledTonalButton(
                        onClick = { startMs = (startMs + 500).coerceAtMost(endMs - 500) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Start +0.5s", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }

                    FilledTonalButton(
                        onClick = { endMs = (endMs - 500).coerceAtLeast(startMs + 500) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("End -0.5s", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }

                    FilledTonalButton(
                        onClick = { endMs = (endMs + 500).coerceAtMost(totalDurationMs) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("End +0.5s", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        // Action Buttons: Save Copy to Vault & Export to Public Music
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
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
                            Toast.makeText(context, "Trimmed audio saved to Vault! Original kept intact.", Toast.LENGTH_LONG).show()
                            withContext(Dispatchers.IO) { storageRepository.sealMediaFile(editedFile) }
                            onDone(editedFile, false)
                        } else {
                            Toast.makeText(context, "Failed to trim audio", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = theme.primary,
                    contentColor = onPrimaryColor
                ),
                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                modifier = Modifier.weight(1f).height(44.dp).testTag("save_audio_vault_btn")
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = onPrimaryColor, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp), tint = onPrimaryColor)
                    Spacer(Modifier.width(6.dp))
                    Text("SAVE TO VAULT", color = onPrimaryColor, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = {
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
                                Toast.makeText(context, "Exported trimmed audio to Music/SilentGuard! Original kept safe in vault.", Toast.LENGTH_LONG).show()
                                onDone(recording.file, true)
                            } else {
                                Toast.makeText(context, "Failed to export audio", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            isProcessing = false
                            Toast.makeText(context, "Audio trimming failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = GreenSuccess, contentColor = Color.White),
                shape = RoundedCornerShape(dims.cornerRadiusSmall),
                modifier = Modifier.weight(1f).height(44.dp).testTag("export_audio_music_btn")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("EXPORT MUSIC", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
        }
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

    val animations = (0 until barCount).map { i ->
        val duration = remember(i) { 350 + (i % 5) * 90 }
        val target = remember(i) { 0.2f + (i % 7) * 0.12f }
        infiniteTransition.animateFloat(
            initialValue = 0.15f,
            targetValue = if (isPlaying) target.coerceIn(0.2f, 1.0f) else 0.15f,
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
