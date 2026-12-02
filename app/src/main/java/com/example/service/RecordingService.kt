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
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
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
import com.example.recording.awaitFuture
import com.example.storage.StorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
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

    // Survives serviceScope cancellation so vault sealing of the last segment can finish.
    private val sealScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sealJobs = mutableListOf<Job>()
    private var foregroundStarted = false
    private var sessionActive = false
    private var recoveryAttempts = 0
    private var pendingError: RecordingState.Error? = null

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

        if (action == ACTION_START_RECORDING && !sessionActive) {
            audioEnabled = intent?.getBooleanExtra(EXTRA_AUDIO_ENABLED, true) ?: true
            facing = intent?.getStringExtra(EXTRA_FACING) ?: "BACK"
        }

        // A stop request with nothing running is delivered via startService(); nothing to promote.
        if (action == ACTION_STOP_RECORDING && !sessionActive && !foregroundStarted) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Always satisfy the startForegroundService() contract first, before any early stopSelf().
        if (!ensureForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_START_RECORDING -> {
                if (sessionActive) {
                    Log.i(TAG, "START ignored: a recording session is already active or starting")
                } else {
                    startRecordingSession()
                }
            }
            ACTION_STOP_RECORDING -> {
                val reason = intent?.getStringExtra(EXTRA_REASON) ?: "User stopped"
                if (sessionActive) {
                    stopRecordingSession(reason)
                } else {
                    try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
                    stopSelf()
                }
            }
            ACTION_TAKE_PHOTO_DURING_RECORDING -> {
                if (sessionActive) snapStillPhoto()
            }
        }

        return START_STICKY
    }

    /**
     * Posts the foreground notification with a type the service is currently allowed to use.
     * Returns false when it could not be promoted (error state already published).
     */
    private fun ensureForeground(): Boolean {
        if (foregroundStarted) return true
        var type = 0
        if (PermissionManager.hasCameraPermission(this)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        if (audioEnabled && PermissionManager.hasAudioPermission(this)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (type == 0) {
            Log.w(TAG, "Camera permission missing; cannot enter foreground with a camera type")
            RecordingSessionController.updateState(
                RecordingState.Error(
                    RecordingErrorType.PERMISSION_DENIED,
                    "Camera permission is required to record."
                )
            )
            return false
        }
        return try {
            startForeground(NOTIFICATION_ID, buildNotification("Starting safety recording...", 0L), type)
            foregroundStarted = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground service", e)
            RecordingSessionController.updateState(
                RecordingState.Error(
                    RecordingErrorType.SERVICE_RESTRICTED,
                    "Android restricted foreground recording: ${e.localizedMessage ?: "Blocked"}"
                )
            )
            false
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {}
        wakeLock = null
    }

    private fun startRecordingSession() {
        sessionActive = true
        recoveryAttempts = 0
        pendingError = null
        isStoppingSession = false
        isTerminating = false

        // Acquire WakeLock to keep recording running uninterrupted when screen is off
        releaseWakeLock()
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

        // Initialize Camera and Storage
        serviceScope.launch {
            // Check storage first
            if (!storageRepository.hasStorageForRecording()) {
                endSessionWithError(
                    RecordingState.Error(
                        RecordingErrorType.STORAGE_FULL,
                        "Storage quota reached or device space critically low."
                    )
                )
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
                endSessionWithError(
                    RecordingState.Error(
                        RecordingErrorType.INITIALIZATION_FAILED,
                        "Camera initialization failed: ${e.localizedMessage ?: "Unknown error"}"
                    )
                )
            }
        }
    }

    /** Ends the session and leaves [error] as the final published state. */
    private fun endSessionWithError(error: RecordingState.Error) {
        pendingError = error
        RecordingSessionController.updateState(error)
        if (isStoppingSession) {
            completeServiceTermination()
        } else {
            stopRecordingSession(error.message)
        }
    }

    private suspend fun initCameraAndStartSegment() {
        cameraProvider = ProcessCameraProvider.getInstance(this).awaitFuture(this)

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
                endSessionWithError(
                    RecordingState.Error(
                        RecordingErrorType.CAMERA_UNAVAILABLE,
                        "No compatible camera sensor found on this hardware."
                    )
                )
                return
            }
        }

        if (!bindRecordingUseCases(provider, cameraSelector)) {
            endSessionWithError(
                RecordingState.Error(
                    RecordingErrorType.CAMERA_UNAVAILABLE,
                    "Camera could not be configured at any supported video quality."
                )
            )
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
                        Log.i(TAG, "Segment $currentSegmentIndex recording started")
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
                            Log.i(TAG, "Segment $currentSegmentIndex saved successfully (${segmentFile.length()} bytes)")
                            sealInBackground(segmentFile)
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
                            if (System.currentTimeMillis() - segmentStartTimeMs > RECOVERY_RESET_AFTER_MS) {
                                recoveryAttempts = 0 // the last segment ran healthily
                            }
                            recoveryAttempts++
                            if (recoveryAttempts > MAX_RECOVERY_ATTEMPTS) {
                                Log.e(TAG, "Giving up after $MAX_RECOVERY_ATTEMPTS recovery attempts (error ${event.error})")
                                endSessionWithError(
                                    RecordingState.Error(
                                        RecordingErrorType.CAMERA_UNAVAILABLE,
                                        "Recording stopped: the camera kept failing (code ${event.error})."
                                    )
                                )
                            } else {
                                Log.w(TAG, "Interrupted finalize (error ${event.error}). Recovery attempt $recoveryAttempts/$MAX_RECOVERY_ATTEMPTS...")
                                serviceScope.launch {
                                    delay(1200L * (1L shl (recoveryAttempts - 1)))
                                    if (!isStoppingSession) {
                                        try {
                                            rebindVideoCapture()
                                            currentSegmentIndex++
                                            startNewSegmentRecording()
                                        } catch (e: Exception) {
                                            Log.w(TAG, "Could not recover camera stream. Finalizing session.", e)
                                            completeServiceTermination()
                                        }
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
            endSessionWithError(
                RecordingState.Error(
                    RecordingErrorType.INITIALIZATION_FAILED,
                    "Recording segment failed: ${e.localizedMessage ?: "Unknown error"}"
                )
            )
        }
    }

    private fun rebindVideoCapture() {
        val provider = cameraProvider ?: return
        val cameraSelector = if (facing.equals("FRONT", ignoreCase = true)) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        if (!bindRecordingUseCases(provider, cameraSelector)) {
            throw IllegalStateException("Camera could not be re-bound at any supported quality")
        }
    }

    /**
     * Binds VideoCapture (+ ImageCapture when the device can handle it) with graceful degradation.
     * High qualities (1080p/4K) combined with a full-resolution still stream exceed the guaranteed
     * stream combinations on many devices, which made bindToLifecycle fail or the recorder stall.
     * Order tried: preferred quality with stills -> preferred without stills -> each lower quality.
     * Only this service's own use cases are unbound, so the camera screen preview is left intact.
     */
    private fun bindRecordingUseCases(provider: ProcessCameraProvider, cameraSelector: CameraSelector): Boolean {
        val cameraInfo = try { provider.getCameraInfo(cameraSelector) } catch (e: Exception) {
            Log.e(TAG, "Camera info unavailable", e)
            return false
        }
        val candidates = qualityCandidates(cameraInfo)
        for (quality in candidates) {
            for (withStills in listOf(true, false)) {
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST))
                    )
                    .build()
                val vc = VideoCapture.withOutput(recorder)
                val ic = if (withStills) {
                    ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(1920, 1080),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                                    )
                                )
                                .build()
                        )
                        .build()
                } else null
                try {
                    unbindOwnUseCases(provider)
                    if (ic != null) {
                        provider.bindToLifecycle(this, cameraSelector, vc, ic)
                    } else {
                        provider.bindToLifecycle(this, cameraSelector, vc)
                    }
                    videoCapture = vc
                    imageCapture = ic
                    Log.i(TAG, "Bound recording at quality=$quality stills=$withStills")
                    return true
                } catch (e: Exception) {
                    Log.w(TAG, "Bind failed at quality=$quality stills=$withStills, degrading", e)
                }
            }
        }
        return false
    }

    private fun unbindOwnUseCases(provider: ProcessCameraProvider) {
        try {
            val own = listOfNotNull(videoCapture, imageCapture)
            if (own.isNotEmpty()) provider.unbind(*own.toTypedArray())
        } catch (e: Exception) {
            Log.w(TAG, "Unbinding previous recording use cases failed", e)
        }
        videoCapture = null
        imageCapture = null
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
                        Log.i(TAG, "Successfully snapped still photo during active video recording")
                        sealScope.launch {
                            val finalFile = sealQuietly(photoFile)
                            withContext(Dispatchers.Main) {
                                com.example.camera.EmergencyPhotoCaptureController.onPhotoSaved(finalFile)
                                storageRepository.refreshPhotoCount()
                                onSaved(finalFile)
                            }
                        }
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
                        endSessionWithError(
                            RecordingState.Error(
                                RecordingErrorType.STORAGE_FULL,
                                "Recording halted: Storage limit reached."
                            )
                        )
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
        durationTickerJob?.cancel()

        releaseWakeLock()

        // CameraX unbinding must happen on the main thread (we are on it).
        try {
            cameraProvider?.let { unbindOwnUseCases(it) }
        } catch (_: Exception) {}

        val totalDuration = (System.currentTimeMillis() - sessionStartTimeMs).coerceAtLeast(0L)
        val finalState: RecordingState = pendingError ?: RecordingState.Completed(
            sessionId = sessionId,
            segmentsCount = currentSegmentIndex,
            totalDurationMs = totalDuration
        )

        // Let in-flight vault sealing finish before the service goes away.
        sealScope.launch {
            val jobs = synchronized(sealJobs) { sealJobs.toList() }
            jobs.joinAll()
            withContext(Dispatchers.Main) {
                RecordingSessionController.updateState(finalState)
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {}
                stopSelf()
            }
        }
    }

    private fun sealInBackground(file: File) {
        val job = sealScope.launch { sealQuietly(file) }
        synchronized(sealJobs) {
            sealJobs.removeAll { it.isCompleted }
            sealJobs.add(job)
        }
    }

    /** Seals [file] for the vault; returns the sealed file, or the original on failure. */
    private fun sealQuietly(file: File): File {
        return try {
            storageRepository.sealMediaFile(file)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to seal media file for the vault", e)
            file
        }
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

        releaseWakeLock()

        try {
            activeRecording?.close()
            activeRecording = null
        } catch (_: Exception) {}
        try {
            cameraProvider?.let { unbindOwnUseCases(it) }
        } catch (_: Exception) {}

        if (activeInstance == this) {
            activeInstance = null
        }
        RecordingSessionController.setServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Preferred quality first, then every lower supported quality; never silently goes higher. */
    private fun qualityCandidates(cameraInfo: androidx.camera.core.CameraInfo): List<Quality> {
        val ladder = listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
        val preferred = when (configuredVideoQuality) {
            com.example.camera.VideoQualityOption.UHD_4K -> Quality.UHD
            com.example.camera.VideoQualityOption.FHD_1080P -> Quality.FHD
            com.example.camera.VideoQualityOption.HD_720P -> Quality.HD
            com.example.camera.VideoQualityOption.SD_480P -> Quality.SD
            com.example.camera.VideoQualityOption.LOWEST -> Quality.LOWEST
        }
        if (preferred == Quality.LOWEST) return listOf(Quality.LOWEST)
        val supported = try {
            Recorder.getVideoCapabilities(cameraInfo)
                .getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
        } catch (e: Exception) {
            Log.w(TAG, "Could not query supported video qualities", e)
            emptyList()
        }
        val fromPreferred = ladder.drop(ladder.indexOf(preferred))
        val filtered = if (supported.isEmpty()) fromPreferred else fromPreferred.filter { it in supported }
        return (filtered + Quality.LOWEST).distinct()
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

        private const val MAX_RECOVERY_ATTEMPTS = 3
        private const val RECOVERY_RESET_AFTER_MS = 30_000L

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
