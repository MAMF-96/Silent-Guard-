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
import androidx.camera.lifecycle.awaitInstance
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
import com.example.camera.buildStillCapture
import com.example.data.datastore.PreferencesRepository
import com.example.emergency.EmergencyAlertManager
import com.example.permissions.PermissionManager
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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class EmergencyPhotoService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val exceptionHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Unhandled failure in photo coroutine", error)
        fail("Photo capture failed: ${error.localizedMessage ?: "Unknown error"}")
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + exceptionHandler)
    // Outlives serviceScope so a captured photo is always sealed.
    private val sealScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var initJob: Job? = null
    private var pendingShots = 0
    private var latestStartId = 0

    private lateinit var storageRepository: StorageRepository
    private lateinit var preferencesRepository: PreferencesRepository

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private val rotationTracker: DeviceRotationTracker by lazy {
        DeviceRotationTracker(this) { rotation -> imageCapture?.targetRotation = rotation }
    }
    private var wakeLock: PowerManager.WakeLock? = null
    private var isStopping = false
    private var foregroundStarted = false
    @Volatile private var stealthNotifications = true

    private val notificationManager by lazy {
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED

        preferencesRepository = PreferencesRepository(applicationContext)
        storageRepository = StorageRepository(applicationContext, preferencesRepository)

        createNotificationChannel()
        EmergencyPhotoCaptureController.setServiceRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        if (intent == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        when (intent.action ?: ACTION_START_PHOTO_CAPTURE) {
            ACTION_START_PHOTO_CAPTURE -> handleStart()
            // Stop requests arrive through startService(), so there is nothing to promote.
            ACTION_STOP_PHOTO_CAPTURE -> {
                isStopping = false // always answer a stop, even right after a finished session
                stopPhotoSession("User requested stop")
            }
        }

        return START_NOT_STICKY
    }

    private fun handleStart() {
        isStopping = false
        EmergencyPhotoCaptureController.setServiceRunning(true)

        if (WipeGuard.isWiping(this)) {
            answerForegroundRequest()
            stopPhotoSession("Vault wipe in progress")
            return
        }
        if (RecordingService.isCapturing) {
            // The recording owns the camera; a second session would interrupt the video.
            answerForegroundRequest()
            if (!RecordingService.snapPhotoDuringRecording(this)) {
                report("A photo cannot be taken during this recording.")
            }
            stopPhotoSession("Delegated to active recording")
            return
        }
        if (!PermissionManager.hasCameraPermission(this)) {
            fail("Camera permission is required to take a photo.")
            return
        }
        if (!promoteToForeground()) {
            fail("Android blocked the background photo capture.")
            return
        }

        acquireWakeLock()
        rotationTracker.start()
        if (imageCapture != null && cameraProvider != null) {
            takeSinglePhoto()
        } else if (initJob?.isActive != true) {
            initCameraAndStartCapture()
        }
    }

    private fun promoteToForeground(): Boolean {
        return try {
            startForeground(
                NOTIFICATION_ID,
                buildServiceNotification("Emergency photo capture"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
            foregroundStarted = true
            true
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not start foreground service with CAMERA type", e)
            foregroundStarted
        }
    }

    /** Answers a startForegroundService() call when this service will not capture itself. */
    private fun answerForegroundRequest() {
        if (PermissionManager.hasCameraPermission(this) && promoteToForeground()) return
        val notification = buildServiceNotification("Stopping")
        if (satisfyForegroundContract(NOTIFICATION_ID, notification)) foregroundStarted = true
    }

    private fun report(message: String) {
        EmergencyPhotoCaptureController.reportFailure(this, message)
    }

    private fun fail(message: String) {
        if (!foregroundStarted) answerForegroundRequest()
        report(message)
        stopPhotoSession(message)
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        releaseWakeLock()
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SilentGuard:EmergencyPhotoLock").apply {
                acquire(3 * 60 * 1000L) // 3 minutes safety timeout
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed acquiring wakelock", e)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {}
        wakeLock = null
    }

    private fun initCameraAndStartCapture() {
        initJob = serviceScope.launch {
            try {
                val settings = preferencesRepository.settingsOrDefault()
                stealthNotifications = settings.stealthNotificationMode
                if (settings.discreetVibrationEnabled) {
                    EmergencyAlertManager.triggerDiscreetStartHaptic(applicationContext)
                }

                val provider = ProcessCameraProvider.awaitInstance(this@EmergencyPhotoService)
                rotationTracker.awaitFirstReading()
                if (isStopping) return@launch
                cameraProvider = provider

                val targetFacing = CameraFacing.fromPreference(settings.preferredLens).toSelector()
                val selector = if (provider.hasCamera(targetFacing)) {
                    targetFacing
                } else if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }

                val capture = buildStillCapture(settings.photoQuality, settings.jpegQuality)
                provider.bindToLifecycle(this@EmergencyPhotoService, selector, capture)
                imageCapture = capture
                Log.i(TAG, "Camera bound for emergency photo capture successfully")

                // Perform immediate single-shot photo
                takeSinglePhoto()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed binding camera for photo capture", e)
                fail("Camera acquisition error: ${e.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    private fun takeSinglePhoto() {
        val capture = imageCapture ?: run {
            fail("Camera capture unit not ready.")
            return
        }
        if (isStopping) return

        try {
            val photoFile = storageRepository.createEmergencyPhotoFile()
            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

            rotationTracker.rotation?.let { capture.targetRotation = it }
            pendingShots++
            capture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(this),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        Log.i(TAG, "Single-shot emergency photo saved")
                        sealScope.launch {
                            val finalFile = sealQuietly(photoFile)
                            withContext(Dispatchers.Main) { onPhotoStored(finalFile) }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.w(TAG, "Single-shot photo capture failed", exception)
                        // Unbinding after a requested stop also ends up here.
                        if (!isStopping) {
                            fail("Capture failed: ${exception.localizedMessage ?: "Unknown error"}")
                        }
                    }
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Exception during single-shot takePicture", e)
            fail("Capture failed: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    private fun sealQuietly(file: File): File {
        if (WipeGuard.isWiping(this)) {
            file.delete()
            return file
        }
        return try {
            storageRepository.sealMediaFile(file)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to seal emergency photo for the vault", e)
            file
        }
    }

    private fun onPhotoStored(file: File) {
        pendingShots = (pendingShots - 1).coerceAtLeast(0)
        if (file.exists()) {
            storageRepository.refreshPhotoCount()
            EmergencyPhotoCaptureController.onPhotoSaved(file)
            CaptureAlerts.clearCaptureFailed(this, TriggerTarget.PHOTO)
            updateNotification("Emergency photo saved (${EmergencyPhotoCaptureController.photoCount.value})")
        }
        serviceScope.launch {
            delay(200L)
            if (pendingShots == 0) stopPhotoSession("Single-shot photo completed")
        }
    }

    private fun stopPhotoSession(reason: String) {
        if (isStopping) return
        isStopping = true
        Log.i(TAG, "Stopping EmergencyPhotoService: $reason")

        initJob?.cancel()
        initJob = null
        pendingShots = 0

        // Unbind only our own use case (never unbindAll) and only on the main thread.
        try {
            imageCapture?.let { cameraProvider?.unbind(it) }
        } catch (_: Exception) {}
        imageCapture = null

        rotationTracker.stop()
        releaseWakeLock()
        EmergencyPhotoCaptureController.onPhotoCaptureStopped()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}
        foregroundStarted = false
        // Keeps the service alive when a newer command is still waiting to be delivered.
        stopSelfResult(latestStartId)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "System Service",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "System background process"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
                setSound(null, null)
                enableVibration(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildServiceNotification(contentText: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, EmergencyPhotoService::class.java).apply {
                action = ACTION_STOP_PHOTO_CAPTURE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (stealthNotifications) "System Service" else "Silent Guard")
            .setContentText(if (stealthNotifications) "Running in background" else contentText)
            .setSmallIcon(R.drawable.ic_transparent)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        if (!isStopping) {
            notificationManager.notify(NOTIFICATION_ID, buildServiceNotification(text))
        }
    }

    override fun onDestroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        serviceScope.cancel()
        rotationTracker.stop()
        releaseWakeLock()
        EmergencyPhotoCaptureController.setServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "EmergencyPhotoService"
        private const val CHANNEL_ID = "emergency_photos_channel"
        private const val NOTIFICATION_ID = 2002

        const val ACTION_START_PHOTO_CAPTURE = "com.example.action.START_PHOTO_CAPTURE"
        const val ACTION_STOP_PHOTO_CAPTURE = "com.example.action.STOP_PHOTO_CAPTURE"
    }
}
