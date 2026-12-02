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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import com.example.R
import com.example.camera.EmergencyPhotoCaptureController
import com.example.data.datastore.PreferencesRepository
import com.example.emergency.EmergencyAlertManager
import com.example.permissions.PermissionManager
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

class EmergencyPhotoService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var photoTickerJob: Job? = null

    private lateinit var storageRepository: StorageRepository
    private lateinit var preferencesRepository: PreferencesRepository

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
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
        val action = intent?.action ?: ACTION_START_PHOTO_CAPTURE

        // startForeground() must come first and unconditionally, before any early stopSelf().
        if (!ensureForeground()) {
            EmergencyPhotoCaptureController.onPhotoCaptureStopped()
            stopSelf()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_START_PHOTO_CAPTURE -> {
                if (com.example.recording.RecordingSessionController.isRecording || com.example.service.RecordingService.activeInstance != null) {
                    Log.i(TAG, "Video recording active; delegating photo snap to RecordingService to prevent camera session collision.")
                    com.example.service.RecordingService.snapPhotoDuringRecording(this)
                    stopPhotoSession("Delegated to active recording")
                    return START_NOT_STICKY
                }
                isStopping = false
                acquireWakeLock()
                if (imageCapture != null && cameraProvider != null) {
                    takeSinglePhoto()
                } else {
                    initCameraAndStartCapture()
                }
            }
            ACTION_STOP_PHOTO_CAPTURE -> {
                stopPhotoSession("User requested stop")
            }
        }

        return START_NOT_STICKY
    }

    private fun ensureForeground(): Boolean {
        if (foregroundStarted) return true
        if (!PermissionManager.hasCameraPermission(this)) {
            Log.w(TAG, "Camera permission missing; cannot run emergency photo service")
            return false
        }
        return try {
            startForeground(
                NOTIFICATION_ID,
                buildServiceNotification("Emergency photo capture"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
            foregroundStarted = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not start foreground service with CAMERA type", e)
            false
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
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
        serviceScope.launch {
            val settings = preferencesRepository.userSettingsFlow.first()
            stealthNotifications = settings.stealthNotificationMode
            if (settings.discreetVibrationEnabled) {
                EmergencyAlertManager.triggerDiscreetStartHaptic(applicationContext)
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(this@EmergencyPhotoService)
            cameraProviderFuture.addListener({
                try {
                    val provider = cameraProviderFuture.get()
                    cameraProvider = provider
                    imageCapture?.let { provider.unbind(it) } // only our own previous use case

                    val targetFacing = if (settings.preferredLens.equals("FRONT", ignoreCase = true)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    val selector = if (provider.hasCamera(targetFacing)) {
                        targetFacing
                    } else if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }

                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()

                    imageCapture = capture

                    provider.bindToLifecycle(this@EmergencyPhotoService, selector, capture)
                    Log.i(TAG, "Camera bound for emergency photo capture successfully")

                    // Perform immediate single-shot photo
                    takeSinglePhoto()
                } catch (e: Exception) {
                    Log.e(TAG, "Failed binding camera for photo capture", e)
                    stopPhotoSession("Camera acquisition error: ${e.localizedMessage}")
                }
            }, ContextCompat.getMainExecutor(this@EmergencyPhotoService))
        }
    }

    private fun takeSinglePhoto() {
        val capture = imageCapture ?: run {
            stopPhotoSession("Camera capture unit not ready")
            return
        }
        if (isStopping) return

        try {
            val photoFile = storageRepository.createEmergencyPhotoFile()
            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

            capture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(this),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        Log.i(TAG, "Single-shot emergency photo saved")
                        serviceScope.launch {
                            val finalFile = withContext(Dispatchers.IO) {
                                try {
                                    storageRepository.sealMediaFile(photoFile)
                                } catch (e: Exception) {
                                    Log.w(TAG, "Failed to seal emergency photo for the vault", e)
                                    photoFile
                                }
                            }
                            storageRepository.refreshPhotoCount()
                            EmergencyPhotoCaptureController.onPhotoSaved(finalFile)
                            updateNotification("Emergency photo saved (${EmergencyPhotoCaptureController.photoCount.value})")
                            delay(200L)
                            stopPhotoSession("Single-shot photo completed successfully")
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.w(TAG, "Single-shot photo capture failed", exception)
                        stopPhotoSession("Capture failed: ${exception.localizedMessage}")
                    }
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Exception during single-shot takePicture", e)
            stopPhotoSession("Exception: ${e.localizedMessage}")
        }
    }

    private fun stopPhotoSession(reason: String) {
        if (isStopping) return
        isStopping = true
        Log.i(TAG, "Stopping EmergencyPhotoService: $reason")

        photoTickerJob?.cancel()
        photoTickerJob = null

        // Unbind only our own use case (never unbindAll) and only on the main thread.
        try {
            imageCapture?.let { cameraProvider?.unbind(it) }
        } catch (_: Exception) {}
        imageCapture = null

        releaseWakeLock()
        EmergencyPhotoCaptureController.onPhotoCaptureStopped()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}
        stopSelf()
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
