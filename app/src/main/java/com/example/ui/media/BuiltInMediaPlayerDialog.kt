package com.example.ui.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.storage.RecordingSegment
import com.example.storage.StorageRepository
import com.example.ui.components.CyberCard
import com.example.ui.components.TechBadge
import com.example.ui.theme.GreenSuccess
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.RedEmergency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun BuiltInMediaPlayerDialog(
    recording: RecordingSegment,
    storageRepository: StorageRepository,
    onDismiss: () -> Unit,
    onEditRequested: (RecordingSegment) -> Unit,
    onDeleteRequested: (RecordingSegment) -> Unit
) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isPhoto = recording.fileName.endsWith(".jpg", ignoreCase = true)
    val isAudio = recording.fileName.endsWith(".m4a", ignoreCase = true)
    val isVideo = !isPhoto && !isAudio

    val onPrimaryColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White

    // Sealed (encrypted) media is decrypted into the private plaintext cache before playback.
    var playable by remember(recording.id) { mutableStateOf<RecordingSegment?>(null) }
    var decryptFailed by remember(recording.id) { mutableStateOf(false) }
    LaunchedEffect(recording.id) {
        try {
            val plain = storageRepository.plaintextFile(recording.file)
            playable = recording.copy(filePath = plain.absolutePath)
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
                .testTag("builtin_media_player_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        TechBadge(
                            text = when {
                                isPhoto -> "PHOTO"
                                isAudio -> "AUDIO"
                                else -> "VIDEO"
                            },
                            accentColor = theme.primary
                        )

                        Column(modifier = Modifier.padding(start = 4.dp)) {
                            Text(
                                text = recording.fileName,
                                color = theme.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "${recording.formattedSize} • ${recording.formattedDate}",
                                color = theme.textMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Quick Edit Icon
                        IconButton(
                            onClick = { onEditRequested(recording) },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                                .background(theme.primary.copy(alpha = 0.12f))
                                .border(1.dp, theme.primary.copy(alpha = 0.3f), RoundedCornerShape(dims.cornerRadiusSmall))
                                .testTag("top_edit_btn")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit", tint = theme.primary, modifier = Modifier.size(18.dp))
                        }

                        // Close Dialog
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(dims.cornerRadiusSmall))
                                .background(theme.surfaceElevated)
                                .testTag("close_player_dialog_btn")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = theme.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Media Viewer Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(dims.cornerRadiusMedium))
                        .border(1.dp, theme.border, RoundedCornerShape(dims.cornerRadiusMedium))
                ) {
                    val ready = playable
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
                        isPhoto -> BuiltInPhotoViewer(recording = ready)
                        isAudio -> BuiltInAudioPlayer(recording = ready)
                        else -> BuiltInVideoPlayer(recording = ready)
                    }
                }

                // Bottom Controls & Action Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.surface)
                        .border(0.5.dp, theme.border)
                        .padding(horizontal = dims.paddingMedium, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Edit Media Button (Primary)
                    Button(
                        onClick = { onEditRequested(recording) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.primary,
                            contentColor = onPrimaryColor
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("in_app_edit_action_btn")
                    ) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = onPrimaryColor
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isPhoto -> "EDIT PHOTO"
                                isAudio -> "TRIM AUDIO"
                                else -> "TRIM VIDEO"
                            },
                            color = onPrimaryColor,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Export to public device storage
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                val uri = storageRepository.exportToPublicStorage(recording)
                                if (uri != null) {
                                    val folder = when {
                                        isPhoto -> "Pictures/SilentGuard"
                                        isAudio -> "Music/SilentGuard"
                                        else -> "Movies/SilentGuard"
                                    }
                                    Toast.makeText(context, "Saved to $folder", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "Failed to export", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = GreenSuccess.copy(alpha = 0.15f),
                            contentColor = GreenSuccess
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        modifier = Modifier.height(42.dp).testTag("in_app_export_btn")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = "Export", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("EXPORT", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }

                    // Share
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                try {
                                    val shareIntent = storageRepository.buildShareIntent(recording)
                                    context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Vault Media"))
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Share error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = theme.surfaceElevated,
                            contentColor = theme.textPrimary
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        modifier = Modifier.height(42.dp).testTag("in_app_share_btn")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
                    }

                    // Delete
                    FilledTonalButton(
                        onClick = { onDeleteRequested(recording) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = RedEmergency.copy(alpha = 0.15f),
                            contentColor = RedEmergency
                        ),
                        shape = RoundedCornerShape(dims.cornerRadiusSmall),
                        modifier = Modifier.height(42.dp).testTag("in_app_delete_btn")
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

// ==========================================
// PHOTO VIEWER WITH PAN & PINCH ZOOM
// ==========================================
@Composable
private fun BuiltInPhotoViewer(recording: RecordingSegment) {
    val theme = LocalCustomTheme.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val viewportBg = if (theme.isDark) Color(0xFF04060A) else Color(0xFF0F172A)

    LaunchedEffect(recording.id) {
        withContext(Dispatchers.IO) {
            try {
                bitmap = BitmapFactory.decodeFile(recording.filePath)
            } catch (_: Exception) {
                bitmap = null
            }
        }
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        if (scale > 1f) {
            val maxOffset = 1000f * (scale - 1f)
            offset = Offset(
                x = (offset.x + panChange.x).coerceIn(-maxOffset, maxOffset),
                y = (offset.y + panChange.y).coerceIn(-maxOffset, maxOffset)
            )
        } else {
            offset = Offset.Zero
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(viewportBg)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.5f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .transformable(state = transformState),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "Full photo view",
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                contentScale = ContentScale.Fit
            )

            // Zoom indicator badge
            if (scale > 1.05f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(theme.surface.copy(alpha = 0.9f))
                        .border(1.dp, theme.border, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "ZOOM ${String.format(Locale.US, "%.1fx", scale)} (Double tap to reset)",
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
}

// ==========================================
// VIDEO PLAYER WITH SCRUBBER & CONTROLS
// ==========================================
@Composable
private fun BuiltInVideoPlayer(recording: RecordingSegment) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(recording.durationMs.toInt()) }
    var showControls by remember { mutableStateOf(true) }

    val viewportBg = if (theme.isDark) Color(0xFF04060A) else Color(0xFF0F172A)
    val onPrimaryColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White

    DisposableEffect(Unit) {
        onDispose {
            try {
                videoViewRef?.stopPlayback()
            } catch (_: Exception) {}
        }
    }

    // Auto update progress scrubber
    LaunchedEffect(isPlaying) {
        while (isActive) {
            videoViewRef?.let { vv ->
                if (vv.isPlaying) {
                    currentPositionMs = vv.currentPosition
                    if (vv.duration > 0) {
                        durationMs = vv.duration
                    }
                }
            }
            delay(250)
        }
    }

    // Auto-hide controls after inactivity
    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying) {
            delay(3500)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(viewportBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                showControls = !showControls
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoPath(recording.filePath)
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        durationMs = mp.duration
                        start()
                        isPlaying = true
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        currentPositionMs = durationMs
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Overlay Controls
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55000000))
            ) {
                // Center Big Play/Pause Button
                IconButton(
                    onClick = {
                        videoViewRef?.let { vv ->
                            if (vv.isPlaying) {
                                vv.pause()
                                isPlaying = false
                            } else {
                                vv.start()
                                isPlaying = true
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(theme.primary)
                        .testTag("video_center_play_btn")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = onPrimaryColor,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // Bottom Scrubber Bar
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    CyberCard(
                        borderColor = theme.border,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            // Slider
                            Slider(
                                value = currentPositionMs.toFloat(),
                                onValueChange = { pos ->
                                    currentPositionMs = pos.toInt()
                                    videoViewRef?.seekTo(currentPositionMs)
                                },
                                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1000f),
                                colors = SliderDefaults.colors(
                                    thumbColor = theme.primary,
                                    activeTrackColor = theme.primary,
                                    inactiveTrackColor = theme.border
                                ),
                                modifier = Modifier.fillMaxWidth().height(22.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            videoViewRef?.let { vv ->
                                                if (vv.isPlaying) {
                                                    vv.pause()
                                                    isPlaying = false
                                                } else {
                                                    vv.start()
                                                    isPlaying = true
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = null,
                                            tint = theme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            videoViewRef?.seekTo(0)
                                            videoViewRef?.start()
                                            isPlaying = true
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Replay,
                                            contentDescription = "Replay",
                                            tint = theme.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    Text(
                                        text = "${formatPlaybackTime(currentPositionMs.toLong())} / ${formatPlaybackTime(durationMs.toLong())}",
                                        color = theme.textPrimary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Audio Mode Tag
                                Text(
                                    text = if (recording.audioRecorded) "🔊 AUDIO" else "🔇 MUTED",
                                    color = theme.textMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// AUDIO PLAYER WITH EQUALIZER & CONTROLS
// ==========================================
@Composable
private fun BuiltInAudioPlayer(recording: RecordingSegment) {
    val theme = LocalCustomTheme.current
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(recording.durationMs.toInt()) }

    val onPrimaryColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White

    DisposableEffect(recording.id) {
        val mp = MediaPlayer().apply {
            try {
                setDataSource(context, Uri.fromFile(recording.file))
                prepare()
                durationMs = duration
                setOnCompletionListener {
                    isPlaying = false
                    currentPositionMs = duration
                }
            } catch (_: Exception) {}
        }
        mediaPlayer = mp
        mp.start()
        isPlaying = true

        onDispose {
            try {
                mp.stop()
                mp.release()
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(isPlaying) {
        while (isActive) {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    currentPositionMs = mp.currentPosition
                }
            }
            delay(200)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.background)
            .padding(dims.paddingLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Equalizer Card styled with theme
        CyberCard(
            borderColor = theme.primary.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth().height(180.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AudioEqualizerAnimation(
                    isPlaying = isPlaying,
                    barColor = theme.primary,
                    modifier = Modifier.fillMaxWidth().height(80.dp)
                )

                Spacer(Modifier.height(14.dp))

                TechBadge(
                    text = if (isPlaying) "PLAYING AUDIO EVIDENCE" else "AUDIO PLAYBACK PAUSED",
                    accentColor = theme.primary
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Time Display
        Text(
            text = "${formatPlaybackTime(currentPositionMs.toLong())} / ${formatPlaybackTime(durationMs.toLong())}",
            color = theme.textPrimary,
            fontSize = 22.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Black
        )

        Spacer(Modifier.height(10.dp))

        // Progress Slider
        Slider(
            value = currentPositionMs.toFloat(),
            onValueChange = { pos ->
                currentPositionMs = pos.toInt()
                mediaPlayer?.seekTo(currentPositionMs)
            },
            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1000f),
            colors = SliderDefaults.colors(
                thumbColor = theme.primary,
                activeTrackColor = theme.primary,
                inactiveTrackColor = theme.border
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        // Playback Buttons: -5s, Play/Pause, +5s
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val target = (currentPositionMs - 5000).coerceAtLeast(0)
                    mediaPlayer?.seekTo(target)
                    currentPositionMs = target
                },
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(theme.surfaceElevated)
                    .border(1.dp, theme.border, CircleShape)
            ) {
                Icon(Icons.Filled.Replay5, contentDescription = "Back 5s", tint = theme.textPrimary)
            }

            IconButton(
                onClick = {
                    mediaPlayer?.let { mp ->
                        if (mp.isPlaying) {
                            mp.pause()
                            isPlaying = false
                        } else {
                            mp.start()
                            isPlaying = true
                        }
                    }
                },
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(theme.primary)
                    .testTag("audio_main_play_toggle_btn")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = onPrimaryColor,
                    modifier = Modifier.size(36.dp)
                )
            }

            IconButton(
                onClick = {
                    val target = (currentPositionMs + 5000).coerceAtMost(durationMs)
                    mediaPlayer?.seekTo(target)
                    currentPositionMs = target
                },
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(theme.surfaceElevated)
                    .border(1.dp, theme.border, CircleShape)
            ) {
                Icon(Icons.Filled.Forward5, contentDescription = "Forward 5s", tint = theme.textPrimary)
            }
        }
    }
}

private fun formatPlaybackTime(ms: Long): String {
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
