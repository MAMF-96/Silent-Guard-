package com.example.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import com.example.R
import com.example.data.datastore.PreferencesRepository
import com.example.permissions.PermissionManager
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.storage.StorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class RecordingService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var durationTickerJob: Job? = null

    private lateinit var storageRepository: StorageRepository
    private lateinit var preferencesRepository: PreferencesRepository

    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageCapture: ImageCapture? = null
    private var activeRecording: Recording? = null

    private var sessionId: String = ""
    private var currentSegmentIndex: Int = 1
    private var sessionStartTimeMs: Long = 0L
    private var segmentStartTimeMs: Long = 0L
    private var audioEnabled: Boolean = true
    private var facing: String = "BACK"
    private var configuredSegmentDurationSec: Int = 0
    private var isRotatingSegment: Boolean = false
    private var isStoppingSession: Boolean = false
    private var configuredVideoQuality: com.example.camera.VideoQualityOption = com.example.camera.VideoQualityOption.HD_720P
    private var wakeLock: PowerManager.WakeLock? = null
    private var isVideoTrackStarted: Boolean = false
    private var firstFrameRecorded: Boolean = false

    private val notificationManager by lazy {
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED

        preferencesRepository = PreferencesRepository(applicationContext)
        storageRepository = StorageRepository(applicationContext, preferencesRepository)

        createNotificationChannel()
        RecordingSessionController.setServiceRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_RECORDING

        when (action) {
            ACTION_START_RECORDING -> {
                audioEnabled = intent?.getBooleanExtra(EXTRA_AUDIO_ENABLED, true) ?: true
                facing = intent?.getStringExtra(EXTRA_FACING) ?: "BACK"
                startRecordingSession()
            }
            ACTION_STOP_RECORDING -> {
                val reason = intent?.getStringExtra(EXTRA_REASON) ?: "User stopped"
                stopRecordingSession(reason)
            }
            ACTION_TAKE_PHOTO_DURING_RECORDING -> {
                snapStillPhoto()
            }
        }

        return START_STICKY
    }

    private fun startRecordingSession() {
        // 1. Immediately post foreground notification to conform to Android rules
        val initialNotification = buildNotification("Starting safety recording...", 0L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val type = if (audioEnabled && PermissionManager.hasAudioPermission(this)) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                startForeground(NOTIFICATION_ID, initialNotification, type)
            } else {
                startForeground(NOTIFICATION_ID, initialNotification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground service", e)
            RecordingSessionController.updateState(
                RecordingState.Error(
                    RecordingErrorType.SERVICE_RESTRICTED,
                    "Android restricted foreground recording: ${e.localizedMessage ?: "Blocked"}"
                )
            )
            stopSelf()
            return
        }

        // 2. Acquire WakeLock to keep recording running uninterrupted when screen is off
        try {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "SilentGuard:RecordingWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L) // 4 hours safety timeout
            }
            Log.i(TAG, "Acquired PARTIAL_WAKE_LOCK for screen-off safety recording")
        } catch (e: Exception) {
            Log.w(TAG, "Failed acquiring WakeLock", e)
        }

        // 3. Initialize Camera and Storage
        serviceScope.launch {
            // Check storage first
            if (!storageRepository.hasStorageForRecording()) {
                RecordingSessionController.updateState(
                    RecordingState.Error(
                        RecordingErrorType.STORAGE_FULL,
                        "Storage quota reached or device space critically low."
                    )
                )
                stopSelf()
                return@launch
            }

            // Read preferences
            val settings = preferencesRepository.userSettingsFlow.first()
            configuredSegmentDurationSec = if (settings.segmentDurationSec <= 0) 0 else settings.segmentDurationSec
            configuredVideoQuality = settings.videoQuality

            sessionId = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            currentSegmentIndex = 1
            sessionStartTimeMs = System.currentTimeMillis()
            isRotatingSegment = false

            try {
                initCameraAndStartSegment()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize CameraX for recording", e)
                RecordingSessionController.updateState(
                    RecordingState.Error(
                        RecordingErrorType.INITIALIZATION_FAILED,
                        "Camera initialization failed: ${e.localizedMessage ?: "Unknown error"}"
                    )
                )
                stopSelf()
            }
        }
    }

    private suspend fun initCameraAndStartSegment() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        cameraProvider = providerFuture.get()

        val provider = cameraProvider ?: return
        var cameraSelector = if (facing.equals("FRONT", ignoreCase = true)) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        if (!provider.hasCamera(cameraSelector)) {
            if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            } else {
                RecordingSessionController.updateState(
                    RecordingState.Error(
                        RecordingErrorType.CAMERA_UNAVAILABLE,
                        "No compatible camera sensor found on this hardware."
                    )
                )
                stopSelf()
                return
            }
        }

        val cameraInfo = provider.getCameraInfo(cameraSelector)
        val qualitySelector = resolveQualitySelector(cameraInfo)

        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .build()

        videoCapture = VideoCapture.withOutput(recorder)

        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()

        try {
            cameraProvider?.unbindAll()
            cameraProvider?.bindToLifecycle(
                this,
                cameraSelector,
                videoCapture,
                imageCapture
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error binding camera to lifecycle", e)
            RecordingSessionController.updateState(
                RecordingState.Error(
                    RecordingErrorType.CAMERA_UNAVAILABLE,
                    "Camera could not be acquired: ${e.localizedMessage ?: "Busy"}"
                )
            )
            stopSelf()
            return
        }

        startNewSegmentRecording()
    }

    @SuppressLint("MissingPermission")
    private fun startNewSegmentRecording() {
        if (isStoppingSession) return

        val vc = videoCapture ?: run {
            Log.e(TAG, "VideoCapture is null when starting segment $currentSegmentIndex")
            stopRecordingSession("Camera not available")
            return
        }

        try {
            val segmentFile = storageRepository.createSegmentFile(sessionId, currentSegmentIndex)
            val fileOutputOptions = FileOutputOptions.Builder(segmentFile).build()

            var pendingRecording: androidx.camera.video.PendingRecording? = null
            try {
                pendingRecording = vc.output.prepareRecording(this, fileOutputOptions)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Recorder busy preparing segment $currentSegmentIndex, rebinding video capture...", e)
                rebindVideoCapture()
                val refreshedVc = videoCapture
                if (refreshedVc != null) {
                    try {
                        pendingRecording = refreshedVc.output.prepareRecording(this, fileOutputOptions)
                    } catch (e2: Exception) {
                        Log.e(TAG, "Failed second attempt to prepare recording", e2)
                    }
                }
            }

            if (pendingRecording == null) {
                stopRecordingSession("Recorder initialization failed")
                return
            }

            val hasMicPermission = PermissionManager.hasAudioPermission(this)
            if (audioEnabled && hasMicPermission) {
                pendingRecording.withAudioEnabled()
            }

            activeRecording = pendingRecording.start(ContextCompat.getMainExecutor(this)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        isVideoTrackStarted = true
                        firstFrameRecorded = false
                        segmentStartTimeMs = System.currentTimeMillis()
                        isRotatingSegment = false
                        Log.i(TAG, "Segment $currentSegmentIndex recording started: ${segmentFile.name}")
                        startTicker()
                    }
                    is VideoRecordEvent.Status -> {
                        firstFrameRecorded = true
                    }
                    is VideoRecordEvent.Finalize -> {
                        isVideoTrackStarted = false
                        firstFrameRecorded = false
                        activeRecording = null

                        val hasData = segmentFile.exists() && segmentFile.length() > 0L
                        if (hasData) {
                            Log.i(TAG, "Segment $currentSegmentIndex saved successfully: ${segmentFile.name} (${segmentFile.length()} bytes)")
                        } else {
                            Log.w(TAG, "Segment $currentSegmentIndex produced no data. Cleaning up empty file.")
                            try { segmentFile.delete() } catch (_: Exception) {}
                        }

                        if (event.hasError()) {
                            Log.e(TAG, "Video recording finalized with error: ${event.error}")
                        }

                        if (isStoppingSession) {
                            // Video file output is completely flushed and saved cleanly
                            completeServiceTermination()
                        } else if (isRotatingSegment) {
                            serviceScope.launch {
                                delay(400) // Allow CameraX recorder to cleanly transition to IDLE state
                                if (!storageRepository.hasStorageForRecording()) {
                                    stopRecordingSession("Storage quota reached")
                                    return@launch
                                }
                                currentSegmentIndex++
                                startNewSegmentRecording()
                            }
                        } else if (event.hasError()) {
                            // Interruption (such as screen off or source inactive)
                            Log.w(TAG, "Interrupted finalize (error ${event.error}). Attempting camera recovery...")
                            serviceScope.launch {
                                delay(1200)
                                if (!isStoppingSession) {
                                    try {
                                        rebindVideoCapture()
                                        currentSegmentIndex++
                                        startNewSegmentRecording()
                                    } catch (e: Exception) {
                                        Log.w(TAG, "Could not recover camera stream while backgrounded/screen off. Gracefully finalizing session.", e)
                                        completeServiceTermination()
                                    }
                                }
                            }
                        } else {
                            // Natural recorder rotation or auto-split
                            serviceScope.launch {
                                delay(300)
                                if (!isStoppingSession) {
                                    currentSegmentIndex++
                                    startNewSegmentRecording()
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception starting segment recording", e)
            isRotatingSegment = false
            RecordingSessionController.updateState(
                RecordingState.Error(
                    RecordingErrorType.INITIALIZATION_FAILED,
                    "Recording segment failed: ${e.localizedMessage ?: "Unknown error"}"
                )
            )
            stopRecordingSession("Camera segment error: ${e.localizedMessage}")
        }
    }

    private fun rebindVideoCapture() {
        val provider = cameraProvider ?: return
        val cameraSelector = if (facing.equals("FRONT", ignoreCase = true)) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        val cameraInfo = provider.getCameraInfo(cameraSelector)
        val qualitySelector = resolveQualitySelector(cameraInfo)

        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .build()
        val vc = VideoCapture.withOutput(recorder)
        videoCapture = vc

        val ic = imageCapture ?: ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build().also { imageCapture = it }

        try {
            provider.unbindAll()
            provider.bindToLifecycle(this, cameraSelector, vc, ic)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to rebind camera video capture", e)
        }
    }

    /**
     * Concurrent capture pipeline: Snaps a full still photo using the already-bound ImageCapture use case
     * directly during an active video recording session without halting or interrupting the video stream.
     */
    fun snapStillPhoto(
        onSaved: (File) -> Unit = {},
        onError: (Exception) -> Unit = {}
    ) {
        val capture = imageCapture ?: run {
            Log.e(TAG, "ImageCapture use case not ready in active video session")
            onError(IllegalStateException("ImageCapture not available in active recording session"))
            return
        }

        try {
            val photoFile = storageRepository.createEmergencyPhotoFile()
            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

            capture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(this),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        Log.i(TAG, "Successfully snapped still photo during active video recording: ${photoFile.absolutePath}")
                        com.example.camera.EmergencyPhotoCaptureController.onPhotoSaved(photoFile)
                        storageRepository.refreshPhotoCount()
                        onSaved(photoFile)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.e(TAG, "Error snapping still photo during video recording", exception)
                        onError(exception)
                    }
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed initiating concurrent photo capture", e)
            onError(e)
        }
    }

    private fun startTicker() {
        durationTickerJob?.cancel()
        durationTickerJob = serviceScope.launch {
            while (isActive && !isStoppingSession) {
                val now = System.currentTimeMillis()
                val totalElapsed = now - sessionStartTimeMs
                val segmentElapsed = now - segmentStartTimeMs

                // Rotate segment only if a finite duration is configured (> 0) and not currently rotating
                val recording = activeRecording
                if (configuredSegmentDurationSec > 0 && !isRotatingSegment && isVideoTrackStarted && recording != null && segmentElapsed >= configuredSegmentDurationSec * 1000L) {
                    isRotatingSegment = true
                    Log.i(TAG, "Segment duration ($configuredSegmentDurationSec s) reached. Finalizing segment $currentSegmentIndex...")
                    try {
                        recording.stop()
                    } catch (e: Exception) {
                        Log.w(TAG, "Error stopping active recording for rotation", e)
                        isRotatingSegment = false
                    }
                }

                // Check storage quota every 5 seconds
                if ((totalElapsed / 1000) % 5L == 0L) {
                    val status = storageRepository.getStorageStatus()
                    if (status.quotaExceeded) {
                        RecordingSessionController.updateState(
                            RecordingState.Error(
                                RecordingErrorType.STORAGE_FULL,
                                "Recording halted: Storage limit reached."
                            )
                        )
                        stopRecordingSession("Storage quota reached")
                        break
                    }
                }

                val status = storageRepository.getStorageStatus()
                val activeState = RecordingState.Active(
                    sessionId = sessionId,
                    segmentIndex = currentSegmentIndex,
                    totalDurationMs = totalElapsed,
                    segmentDurationMs = segmentElapsed,
                    storageUsedMb = status.vaultUsedBytes.toDouble() / (1024 * 1024),
                    audioEnabled = audioEnabled
                )
                RecordingSessionController.updateState(activeState)

                // Update notification text with live duration
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildNotification("Recording active • ${activeState.formattedDuration} (Seg $currentSegmentIndex)", totalElapsed)
                )

                delay(1000)
            }
        }
    }

    private fun stopRecordingSession(reason: String) {
        if (isStoppingSession) return
        isStoppingSession = true
        isRotatingSegment = false
        durationTickerJob?.cancel()
        RecordingSessionController.updateState(RecordingState.Stopping(reason))

        val recording = activeRecording
        activeRecording = null
        if (recording != null) {
            try {
                if (firstFrameRecorded) {
                    recording.stop()
                } else {
                    recording.close()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping active recording", e)
                completeServiceTermination()
            }

            // Safety timeout in case Finalize event never arrives
            serviceScope.launch {
                delay(3500)
                completeServiceTermination()
            }
        } else {
            completeServiceTermination()
        }
    }

    private var isTerminating = false
    private fun completeServiceTermination() {
        if (isTerminating) return
        isTerminating = true

        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Exception) {}
        wakeLock = null

        // Release camera asynchronously without blocking main thread
        serviceScope.launch(Dispatchers.IO) {
            try {
                cameraProvider?.unbindAll()
            } catch (_: Exception) {}
        }

        val totalDuration = System.currentTimeMillis() - sessionStartTimeMs
        RecordingSessionController.updateState(
            RecordingState.Completed(
                sessionId = sessionId,
                segmentsCount = currentSegmentIndex,
                totalDurationMs = totalDuration.coerceAtLeast(0L)
            )
        )

        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}
        stopSelf()
    }

    private fun buildNotification(contentText: String, elapsedMs: Long): Notification {
        // Action: Stop recording
        val stopIntent = Intent(this, RecordingService::class.java).apply {
            action = ACTION_STOP_RECORDING
            putExtra(EXTRA_REASON, "User tapped stop in notification")
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Tap notification opens MainActivity
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            102,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("System Service")
            .setContentText("Running in background")
            .setSmallIcon(R.drawable.ic_transparent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setContentIntent(openAppPendingIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Stop",
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "System Service",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "System background process"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        durationTickerJob?.cancel()
        serviceScope.cancel()

        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Exception) {}
        wakeLock = null

        try {
            activeRecording?.close()
            activeRecording = null
        } catch (_: Exception) {}
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {}

        if (activeInstance == this) {
            activeInstance = null
        }
        RecordingSessionController.setServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun resolveQualitySelector(cameraInfo: androidx.camera.core.CameraInfo): QualitySelector {
        return try {
            val videoCapabilities = Recorder.getVideoCapabilities(cameraInfo)
            val supported = videoCapabilities.getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
            if (supported.isNotEmpty()) {
                val preferred = when (configuredVideoQuality) {
                    com.example.camera.VideoQualityOption.UHD_4K -> Quality.UHD
                    com.example.camera.VideoQualityOption.FHD_1080P -> Quality.FHD
                    com.example.camera.VideoQualityOption.HD_720P -> Quality.HD
                    com.example.camera.VideoQualityOption.SD_480P -> Quality.SD
                    com.example.camera.VideoQualityOption.LOWEST -> Quality.LOWEST
                }
                val chosen = if (supported.contains(preferred)) preferred else supported.first()
                QualitySelector.from(chosen)
            } else {
                QualitySelector.from(Quality.SD, FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Fallback to default QualitySelector", e)
            QualitySelector.from(Quality.SD, FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST))
        }
    }

    companion object {
        private const val TAG = "RecordingService"
        const val CHANNEL_ID = "silent_guard_safety_recording_v2"
        const val NOTIFICATION_ID = 9119

        const val ACTION_START_RECORDING = "com.example.action.START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.example.action.STOP_RECORDING"
        const val ACTION_TAKE_PHOTO_DURING_RECORDING = "com.example.action.TAKE_PHOTO_DURING_RECORDING"

        const val EXTRA_AUDIO_ENABLED = "extra_audio_enabled"
        const val EXTRA_FACING = "extra_facing"
        const val EXTRA_REASON = "extra_reason"

        @Volatile
        var activeInstance: RecordingService? = null
            private set

        fun snapPhotoDuringRecording(context: android.content.Context): Boolean {
            val instance = activeInstance
            if (instance != null && RecordingSessionController.isRecording) {
                instance.snapStillPhoto()
                return true
            }
            return false
        }
    }
}
