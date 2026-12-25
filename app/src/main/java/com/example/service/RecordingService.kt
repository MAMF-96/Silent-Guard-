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
import android.util.Range
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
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
import com.example.camera.CameraFacing
import com.example.camera.DeviceRotationTracker
import com.example.camera.EmergencyPhotoCaptureController
import com.example.camera.PhotoQualityOption
import com.example.camera.VideoQualityOption
import com.example.camera.buildStillCapture
import com.example.camera.videoQualityLadder
import com.example.data.datastore.PreferencesRepository
import com.example.permissions.PermissionManager
import com.example.recording.RecordingErrorType
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import com.example.recording.satisfyForegroundContract
import com.example.recording.settingsOrDefault
import com.example.storage.StorageRepository
import com.example.storage.WipeGuard
import com.example.trigger.CaptureAlerts
import com.example.trigger.TriggerTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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

    private val exceptionHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Unhandled failure in recording coroutine", error)
        if (sessionActive) {
            endSessionWithError(
                RecordingState.Error(
                    RecordingErrorType.UNKNOWN,
                    "Recording failed: ${error.localizedMessage ?: "Unknown error"}"
                )
            )
        }
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + exceptionHandler)
    private var durationTickerJob: Job? = null
    private var initJob: Job? = null

    // Survives serviceScope cancellation so vault sealing of the last segment can finish.
    private val sealScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sealJobs = mutableListOf<Job>()
    private var foregroundStarted = false
    private var foregroundType = 0
    // True from an accepted START until termination begins.
    private var sessionActive = false
    // Bumped for every session, so late callbacks of an older one cannot affect the current one.
    private var sessionGeneration = 0
    private var latestStartId = 0
    // A START received while the current session was still stopping: audio flag and facing.
    private var pendingRestart: Pair<Boolean, CameraFacing>? = null
    private var recoveryAttempts = 0
    private var pendingError: RecordingState.Error? = null

    private lateinit var storageRepository: StorageRepository
    private lateinit var preferencesRepository: PreferencesRepository

    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageCapture: ImageCapture? = null
    private var activeRecording: Recording? = null
    private val rotationTracker: DeviceRotationTracker by lazy {
        DeviceRotationTracker(this) { applyTargetRotation() }
    }

    private var sessionId: String = ""
    private var currentSegmentIndex: Int = 1
    private var sessionStartTimeMs: Long = 0L
    private var segmentStartTimeMs: Long = 0L
    private var audioEnabled: Boolean = true
    private var facing: CameraFacing = CameraFacing.BACK
    private var configuredSegmentDurationSec: Int = 0
    private var isRotatingSegment: Boolean = false
    private var isStoppingSession: Boolean = false
    private var configuredVideoQuality: VideoQualityOption = VideoQualityOption.HD_720P
    private var configuredVideoFps: Int = 30
    private var configuredPhotoQuality: PhotoQualityOption = PhotoQualityOption.MAX
    private var configuredJpegQuality: Int = 90
    private var vaultUsedBytes: Long = 0L
    private var lastStorageCheckMs: Long = 0L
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
        latestStartId = startId
        // A null intent means the system recreated the service: never start recording from it.
        if (intent == null) {
            if (!sessionActive) stopSelf(startId)
            return START_NOT_STICKY
        }

        when (intent.action ?: ACTION_START_RECORDING) {
            ACTION_START_RECORDING -> {
                val audio = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, true)
                val requestedFacing = CameraFacing.fromPreference(intent.getStringExtra(EXTRA_FACING))
                if (!sessionActive) {
                    beginSession(audio, requestedFacing)
                } else {
                    // Every startForegroundService() call must be answered.
                    reassertForeground()
                    if (WipeGuard.isWiping(this)) {
                        stopRecordingSession("Vault wipe in progress")
                    } else if (isStoppingSession) {
                        pendingRestart = audio to requestedFacing
                    } else {
                        Log.i(TAG, "START ignored: a recording session is already active or starting")
                    }
                }
            }
            // Stop requests arrive through startService(), so there is nothing to promote.
            ACTION_STOP_RECORDING -> {
                pendingRestart = null
                if (sessionActive) {
                    stopRecordingSession(intent.getStringExtra(EXTRA_REASON) ?: "User stopped")
                } else if (!foregroundStarted) {
                    stopSelf(startId)
                }
            }
            ACTION_TAKE_PHOTO_DURING_RECORDING -> {
                if (sessionActive) {
                    snapStillPhoto()
                } else if (!foregroundStarted) {
                    stopSelf(startId)
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun beginSession(requestedAudio: Boolean, requestedFacing: CameraFacing) {
        sessionGeneration++
        if (WipeGuard.isWiping(this)) {
            Log.w(TAG, "Recording refused: vault wipe in progress")
            answerForegroundRequest()
            RecordingSessionController.resetToIdle()
            stopForegroundAndSelf()
            return
        }

        facing = requestedFacing
        audioEnabled = requestedAudio && PermissionManager.hasAudioPermission(this)

        if (!PermissionManager.hasCameraPermission(this)) {
            failStart(RecordingErrorType.PERMISSION_DENIED, "Camera permission is required to record.")
            return
        }
        if (!promoteToForeground()) {
            failStart(RecordingErrorType.SERVICE_RESTRICTED, "Android blocked foreground recording.")
            return
        }
        startRecordingSession()
    }

    /** Enters the foreground, dropping the microphone type (and audio) if Android refuses it. */
    private fun promoteToForeground(): Boolean {
        val camera = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        val withMic = camera or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        val types = if (audioEnabled) listOf(withMic, camera) else listOf(camera)
        for (type in types) {
            try {
                startForeground(NOTIFICATION_ID, buildNotification("Starting safety recording...", 0L), type)
                foregroundStarted = true
                foregroundType = type
                if (type == camera) audioEnabled = false
                return true
            } catch (e: RuntimeException) {
                Log.e(TAG, "Failed to start foreground service with type $type", e)
            }
        }
        return false
    }

    private fun reassertForeground() {
        try {
            startForeground(NOTIFICATION_ID, buildNotification("Recording active", 0L), foregroundType)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not refresh the foreground state", e)
        }
    }

    /** Answers a startForegroundService() call for a session that will not run. */
    private fun answerForegroundRequest() {
        val heldType = if (PermissionManager.hasAudioPermission(this)) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        val notification = buildNotification("Stopping", 0L)
        if (satisfyForegroundContract(NOTIFICATION_ID, notification, heldType)) foregroundStarted = true
    }

    private fun failStart(type: RecordingErrorType, message: String) {
        answerForegroundRequest()
        publishFailure(RecordingState.Error(type, message))
        RecordingSessionController.setServiceRunning(false)
        stopForegroundAndSelf()
    }

    private fun publishFailure(error: RecordingState.Error) {
        RecordingSessionController.updateState(error)
        CaptureAlerts.notifyCaptureFailed(this, TriggerTarget.VIDEO, error.message)
    }

    private fun stopForegroundAndSelf() {
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        foregroundStarted = false
        // Keeps the service alive when a newer command is still waiting to be delivered.
        stopSelfResult(latestStartId)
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
        pendingRestart = null
        isStoppingSession = false
        isRotatingSegment = false
        isVideoTrackStarted = false
        firstFrameRecorded = false
        activeRecording = null
        sessionId = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        currentSegmentIndex = 1
        sessionStartTimeMs = System.currentTimeMillis()
        segmentStartTimeMs = sessionStartTimeMs
        vaultUsedBytes = 0L
        lastStorageCheckMs = 0L
        RecordingSessionController.setServiceRunning(true)
        RecordingSessionController.updateState(RecordingState.Starting)
        rotationTracker.start()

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
        initJob = serviceScope.launch {
            try {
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

                val settings = preferencesRepository.settingsOrDefault()
                configuredSegmentDurationSec = if (settings.segmentDurationSec <= 0) 0 else settings.segmentDurationSec
                configuredVideoQuality = settings.videoQuality
                configuredVideoFps = settings.videoFps
                configuredPhotoQuality = settings.photoQuality
                configuredJpegQuality = settings.jpegQuality

                initCameraAndStartSegment()
            } catch (e: CancellationException) {
                throw e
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
        if (!sessionActive) return
        pendingError = error
        publishFailure(error)
        if (isStoppingSession) {
            completeServiceTermination()
        } else {
            stopRecordingSession(error.message)
        }
    }

    private fun failSession(type: RecordingErrorType, message: String) {
        endSessionWithError(RecordingState.Error(type, message))
    }

    private suspend fun initCameraAndStartSegment() {
        val provider = ProcessCameraProvider.awaitInstance(this)
        rotationTracker.awaitFirstReading()
        // A stop may have arrived while waiting; do not reopen the camera after it.
        if (!sessionActive || isStoppingSession) return
        cameraProvider = provider
        var cameraSelector = facing.toSelector()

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
        if (!sessionActive || isStoppingSession) return
        if (WipeGuard.isWiping(this)) {
            stopRecordingSession("Vault wipe in progress")
            return
        }
        val generation = sessionGeneration

        val vc = videoCapture ?: run {
            Log.e(TAG, "VideoCapture is null when starting segment $currentSegmentIndex")
            failSession(RecordingErrorType.CAMERA_UNAVAILABLE, "Camera not available.")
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
                failSession(RecordingErrorType.INITIALIZATION_FAILED, "Recorder initialization failed.")
                return
            }

            // The rotation metadata of a segment is fixed when it starts.
            applyTargetRotation()

            val hasMicPermission = PermissionManager.hasAudioPermission(this)
            if (audioEnabled && hasMicPermission) {
                pendingRecording.withAudioEnabled()
            }

            activeRecording = pendingRecording.start(ContextCompat.getMainExecutor(this)) { event ->
                val isCurrent = generation == sessionGeneration && sessionActive
                when (event) {
                    is VideoRecordEvent.Start -> {
                        if (isCurrent) {
                            isVideoTrackStarted = true
                            firstFrameRecorded = false
                            segmentStartTimeMs = System.currentTimeMillis()
                            isRotatingSegment = false
                            Log.i(TAG, "Segment $currentSegmentIndex recording started")
                            CaptureAlerts.clearCaptureFailed(this, TriggerTarget.VIDEO)
                            startTicker()
                        }
                    }
                    is VideoRecordEvent.Status -> {
                        if (isCurrent) firstFrameRecorded = true
                    }
                    is VideoRecordEvent.Finalize -> {
                        // The file is kept even when its session has already ended.
                        keepSegment(segmentFile)
                        if (event.hasError()) {
                            Log.e(TAG, "Video recording finalized with error: ${event.error}")
                        }
                        if (isCurrent) onSegmentFinalized(event, generation)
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

    private fun keepSegment(segmentFile: File) {
        if (segmentFile.exists() && segmentFile.length() > 0L) {
            Log.i(TAG, "Segment saved (${segmentFile.length()} bytes)")
            sealInBackground(segmentFile)
        } else {
            Log.w(TAG, "Segment produced no data. Cleaning up empty file.")
            try { segmentFile.delete() } catch (_: Exception) {}
        }
    }

    private fun onSegmentFinalized(event: VideoRecordEvent.Finalize, generation: Int) {
        isVideoTrackStarted = false
        firstFrameRecorded = false
        activeRecording = null

        if (isStoppingSession) {
            // Video file output is completely flushed and saved cleanly
            completeServiceTermination()
        } else if (event.error == VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE) {
            failSession(RecordingErrorType.STORAGE_FULL, "Recording stopped: the device is out of storage.")
        } else if (isRotatingSegment) {
            serviceScope.launch {
                delay(400) // Allow CameraX recorder to cleanly transition to IDLE state
                if (!isCurrentSession(generation)) return@launch
                if (!storageRepository.hasStorageForRecording()) {
                    failSession(RecordingErrorType.STORAGE_FULL, "Recording stopped: storage quota reached.")
                    return@launch
                }
                if (!isCurrentSession(generation)) return@launch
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
                failSession(
                    RecordingErrorType.CAMERA_UNAVAILABLE,
                    "Recording stopped: the camera kept failing (code ${event.error})."
                )
            } else {
                Log.w(TAG, "Interrupted finalize (error ${event.error}). Recovery attempt $recoveryAttempts/$MAX_RECOVERY_ATTEMPTS...")
                serviceScope.launch {
                    delay(1200L * (1L shl (recoveryAttempts - 1)))
                    if (!isCurrentSession(generation)) return@launch
                    try {
                        rebindVideoCapture()
                        currentSegmentIndex++
                        startNewSegmentRecording()
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not recover camera stream. Finalizing session.", e)
                        failSession(
                            RecordingErrorType.CAMERA_UNAVAILABLE,
                            "Recording stopped: the camera could not be recovered."
                        )
                    }
                }
            }
        } else {
            // Natural recorder rotation or auto-split
            serviceScope.launch {
                delay(300)
                if (!isCurrentSession(generation)) return@launch
                currentSegmentIndex++
                startNewSegmentRecording()
            }
        }
    }

    private fun isCurrentSession(generation: Int): Boolean =
        generation == sessionGeneration && sessionActive && !isStoppingSession

    private fun rebindVideoCapture() {
        val provider = cameraProvider ?: return
        val cameraSelector = facing.toSelector()
        if (!bindRecordingUseCases(provider, cameraSelector)) {
            throw IllegalStateException("Camera could not be re-bound at any supported quality")
        }
    }

    /** Follows the way the phone is held; leaves the CameraX default while it is unknown. */
    private fun applyTargetRotation() {
        val rotation = rotationTracker.rotation ?: return
        videoCapture?.targetRotation = rotation
        imageCapture?.targetRotation = rotation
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
        val frameRates = listOf(configuredVideoFps.takeIf { it > 0 }, null).distinct()
        for (quality in qualityCandidates(cameraInfo)) {
            for (withStills in listOf(true, false)) {
                for (fps in frameRates) {
                    try {
                        val recorder = Recorder.Builder()
                            .setQualitySelector(
                                QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST))
                            )
                            .build()
                        val builder = VideoCapture.Builder(recorder)
                        if (fps != null) builder.setTargetFrameRate(Range(fps, fps))
                        val vc = builder.build()
                        val ic = if (withStills) {
                            buildStillCapture(configuredPhotoQuality, configuredJpegQuality, limitTo1080p = true)
                        } else null
                        unbindOwnUseCases(provider)
                        if (ic != null) {
                            provider.bindToLifecycle(this, cameraSelector, vc, ic)
                        } else {
                            provider.bindToLifecycle(this, cameraSelector, vc)
                        }
                        videoCapture = vc
                        imageCapture = ic
                        Log.i(TAG, "Bound recording at quality=$quality stills=$withStills fps=$fps")
                        return true
                    } catch (e: Exception) {
                        Log.w(TAG, "Bind failed at quality=$quality stills=$withStills fps=$fps, degrading", e)
                    }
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
     * Takes a still from the recording's own camera session without interrupting the video.
     * Returns false when this session cannot take one; later failures go to [onError].
     */
    fun snapStillPhoto(onError: (Exception) -> Unit = {}): Boolean {
        if (!sessionActive || isStoppingSession || WipeGuard.isWiping(this)) return false
        val capture = imageCapture ?: run {
            Log.w(TAG, "No still capture available in this video session")
            return false
        }

        try {
            val photoFile = storageRepository.createEmergencyPhotoFile()
            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

            applyTargetRotation()
            capture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(this),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        Log.i(TAG, "Successfully snapped still photo during active video recording")
                        sealScope.launch {
                            val finalFile = sealQuietly(photoFile)
                            withContext(Dispatchers.Main) {
                                if (finalFile.exists()) {
                                    storageRepository.refreshPhotoCount()
                                    EmergencyPhotoCaptureController.onPhotoSaved(finalFile)
                                }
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
        return true
    }

    private fun startTicker() {
        durationTickerJob?.cancel()
        durationTickerJob = serviceScope.launch {
            while (isActive && !isStoppingSession) {
                // A failed tick must not end segment rotation or the quota guard.
                try {
                    tick()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Recording status update failed", e)
                }
                delay(1000)
            }
        }
    }

    private suspend fun tick() {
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

        // Reading the vault size lists every file, so it is only refreshed periodically.
        if (now - lastStorageCheckMs >= STORAGE_CHECK_INTERVAL_MS) {
            lastStorageCheckMs = now
            val status = storageRepository.getStorageStatus()
            vaultUsedBytes = status.vaultUsedBytes
            if (status.quotaExceeded) {
                failSession(RecordingErrorType.STORAGE_FULL, "Recording halted: Storage limit reached.")
                return
            }
        }
        if (isStoppingSession) return

        val activeState = RecordingState.Active(
            sessionId = sessionId,
            segmentIndex = currentSegmentIndex,
            totalDurationMs = totalElapsed,
            segmentDurationMs = segmentElapsed,
            storageUsedMb = vaultUsedBytes.toDouble() / (1024 * 1024),
            audioEnabled = audioEnabled
        )
        RecordingSessionController.updateState(activeState)

        // Update notification text with live duration
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification("Recording active • ${activeState.formattedDuration} (Seg $currentSegmentIndex)", totalElapsed)
        )
    }

    private fun stopRecordingSession(reason: String) {
        if (!sessionActive || isStoppingSession) return
        isStoppingSession = true
        isRotatingSegment = false
        initJob?.cancel()
        durationTickerJob?.cancel()
        // An already published error stays visible.
        if (pendingError == null) {
            RecordingSessionController.updateState(RecordingState.Stopping(reason))
        }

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
                return
            }

            // Safety timeout in case Finalize event never arrives
            val generation = sessionGeneration
            serviceScope.launch {
                delay(3500)
                if (generation == sessionGeneration) completeServiceTermination()
            }
        } else {
            completeServiceTermination()
        }
    }

    private fun completeServiceTermination() {
        if (!sessionActive) return
        sessionActive = false
        isStoppingSession = true
        initJob?.cancel()
        durationTickerJob?.cancel()

        releaseWakeLock()
        rotationTracker.stop()

        // CameraX unbinding must happen on the main thread (we are on it).
        try {
            cameraProvider?.let { unbindOwnUseCases(it) }
        } catch (_: Exception) {}

        val totalDuration = (System.currentTimeMillis() - sessionStartTimeMs).coerceAtLeast(0L)
        val completed = if (pendingError == null) {
            RecordingState.Completed(
                sessionId = sessionId,
                segmentsCount = currentSegmentIndex,
                totalDurationMs = totalDuration
            )
        } else null

        // The camera is free from here on, even though sealing may still be running.
        RecordingSessionController.setServiceRunning(false)

        val restart = pendingRestart
        pendingRestart = null
        if (restart != null) {
            beginSession(restart.first, restart.second)
            return
        }
        if (completed != null) RecordingSessionController.updateState(RecordingState.Saving)

        // Let in-flight vault sealing finish before the service goes away.
        val generation = sessionGeneration
        sealScope.launch {
            val jobs = synchronized(sealJobs) { sealJobs.toList() }
            jobs.joinAll()
            withContext(Dispatchers.Main) {
                // A newer session owns the state and the service.
                if (generation != sessionGeneration) return@withContext
                if (completed != null) RecordingSessionController.updateState(completed)
                stopForegroundAndSelf()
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
        if (WipeGuard.isWiping(this)) {
            file.delete()
            return file
        }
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
        if (sessionActive && !isStoppingSession) {
            publishFailure(
                RecordingState.Error(RecordingErrorType.UNKNOWN, "Recording was stopped by the system.")
            )
        }
        sessionActive = false
        sessionGeneration++
        durationTickerJob?.cancel()
        serviceScope.cancel()

        releaseWakeLock()
        rotationTracker.stop()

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

    private fun qualityCandidates(cameraInfo: androidx.camera.core.CameraInfo): List<Quality> {
        val qualities = mapOf(
            VideoQualityOption.UHD_4K to Quality.UHD,
            VideoQualityOption.FHD_1080P to Quality.FHD,
            VideoQualityOption.HD_720P to Quality.HD,
            VideoQualityOption.SD_480P to Quality.SD,
            VideoQualityOption.LOWEST to Quality.LOWEST
        )
        val supported = try {
            Recorder.getVideoCapabilities(cameraInfo)
                .getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
        } catch (e: Exception) {
            Log.w(TAG, "Could not query supported video qualities", e)
            emptyList()
        }
        val supportedOptions = qualities.filterValues { it in supported }.keys
        return videoQualityLadder(configuredVideoQuality, supportedOptions).map { qualities.getValue(it) }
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
        private const val STORAGE_CHECK_INTERVAL_MS = 10_000L

        @Volatile
        var activeInstance: RecordingService? = null
            private set

        /** True while a video session holds the camera (starting, recording or stopping). */
        val isCapturing: Boolean
            get() = activeInstance?.sessionActive == true

        /** Returns false when the running session cannot take a still (or none is running). */
        fun snapPhotoDuringRecording(context: android.content.Context): Boolean {
            val appContext = context.applicationContext
            return activeInstance?.snapStillPhoto { error ->
                EmergencyPhotoCaptureController.reportFailure(
                    appContext,
                    "Photo capture failed: ${error.localizedMessage ?: "Unknown error"}"
                )
            } ?: false
        }
    }
}
