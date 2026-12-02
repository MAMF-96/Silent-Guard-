package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.telephony.TelephonyManager
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.datastore.PreferencesRepository
import com.example.trigger.HardwareKeyStep
import com.example.trigger.HardwareTriggerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class HardwareTriggerService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private lateinit var preferencesRepository: PreferencesRepository

    private var phoneStateReceiver: BroadcastReceiver? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private var volumeChangeReceiver: BroadcastReceiver? = null
    private var wasCallActive: Boolean = false

    private var mediaSession: MediaSession? = null
    private var volumeObserver: ContentObserver? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val streamsToMonitor = intArrayOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_SYSTEM,
        AudioManager.STREAM_VOICE_CALL
    )
    private val lastStreamVolumes = mutableMapOf<Int, Int>()

    private var shakeDetector: com.example.trigger.ShakeDetector? = null
    private var silentAudioTrack: AudioTrack? = null

    private val notificationManager by lazy {
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(applicationContext)

        if (!preferencesRepository.isHardwareTriggerEnabledFast()) {
            stopSelf()
            return
        }

        acquireWakeLock()
        createNotificationChannel()
        HardwareTriggerController.setServiceRunning(true)
        startForegroundServiceNotification()

        serviceScope.launch {
            val settings = preferencesRepository.userSettingsFlow.first()
            if (!settings.hardwareTriggerServiceEnabled) {
                stopSelfCleanly()
                return@launch
            }
            HardwareTriggerController.configureDetector(settings)
            if (settings.shakeTriggerEnabled) {
                shakeDetector?.shakeThresholdGForce = settings.shakeSensitivityGForce
                shakeDetector?.start(applicationContext)
            } else {
                shakeDetector?.stop()
            }

            preferencesRepository.userSettingsFlow.collect { updatedSettings ->
                if (!updatedSettings.hardwareTriggerServiceEnabled) {
                    stopSelfCleanly()
                } else {
                    HardwareTriggerController.configureDetector(updatedSettings)
                    if (updatedSettings.shakeTriggerEnabled) {
                        shakeDetector?.shakeThresholdGForce = updatedSettings.shakeSensitivityGForce
                        shakeDetector?.start(applicationContext)
                    } else {
                        shakeDetector?.stop()
                    }
                }
            }
        }

        setupTelephonyMonitoring()
        setupScreenStateMonitoring()
        setupSilentAudioTrack()
        setupMediaSession()
        setupVolumeChangeReceiver()
        setupVolumeObserver()
        setupShakeDetector()
    }

    private fun acquireWakeLock() {
        try {
            val powerManager = getSystemService(POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "silentguard:hardware_trigger_wakelock"
            )?.apply {
                setReferenceCounted(false)
                acquire(24 * 60 * 60 * 1000L) // 24 hours max
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not acquire partial WakeLock", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_SERVICE) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        if (!preferencesRepository.isHardwareTriggerEnabledFast()) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        startForegroundServiceNotification()
        return START_STICKY
    }

    private fun stopSelfCleanly() {
        HardwareTriggerController.setServiceRunning(false)
        HardwareTriggerController.resetProgress()
        teardownListeners()
        serviceScope.launch {
            try {
                preferencesRepository.setHardwareTriggerServiceEnabled(false)
            } catch (_: Exception) {}
            stopForeground(STOP_FOREGROUND_REMOVE)
            notificationManager.cancel(NOTIFICATION_ID)
            stopSelf()
        }
    }

    private fun startForegroundServiceNotification() {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground notification for trigger service", e)
        }
    }

    private fun setupTelephonyMonitoring() {
        phoneStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
                    val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    if (stateStr == TelephonyManager.EXTRA_STATE_OFFHOOK || stateStr == TelephonyManager.EXTRA_STATE_RINGING) {
                        wasCallActive = true
                    } else if (stateStr == TelephonyManager.EXTRA_STATE_IDLE) {
                        if (wasCallActive) {
                            wasCallActive = false
                            Log.w(TAG, "Telephony call hung up! Arming teardown cooldown")
                            HardwareTriggerController.notifyCallTeardown()
                        }
                    }
                }
            }
        }
        val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        try {
            registerReceiver(phoneStateReceiver, filter)
        } catch (e: Exception) {
            Log.w(TAG, "Could not register Telephony State Change receiver", e)
        }
    }

    private fun setupScreenStateMonitoring() {
        screenStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON -> {
                        // Re-affirm audio focus and media session active state on lock/unlock transitions
                        requestAudioFocus()
                        mediaSession?.isActive = true
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        try {
            registerReceiver(screenStateReceiver, filter)
        } catch (e: Exception) {
            Log.w(TAG, "Could not register ScreenState receiver", e)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            201,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("System Service")
            .setContentText("Running in background")
            .setSmallIcon(R.drawable.ic_transparent)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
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
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
                setSound(null, null)
                enableVibration(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun requestAudioFocus() {
        try {
            val audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            serviceScope.launch {
                                delay(1200)
                                requestAudioFocus()
                            }
                        }
                    }
                    .build()
                audioFocusRequest = focusRequest
                audioManager.requestAudioFocus(focusRequest)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed requesting audio focus", e)
        }
    }

    private fun setupMediaSession() {
        try {
            requestAudioFocus()

            mediaSession = MediaSession(applicationContext, "HardwareTriggerSession").apply {
                setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
                setPlaybackState(
                    PlaybackState.Builder()
                        .setState(PlaybackState.STATE_PLAYING, 0, 1.0f)
                        .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_STOP)
                        .build()
                )
                setCallback(object : MediaSession.Callback() {
                    override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                        val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        }
                        if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_UP) {
                            val step = when (keyEvent.keyCode) {
                                KeyEvent.KEYCODE_VOLUME_UP -> HardwareKeyStep.UP
                                KeyEvent.KEYCODE_VOLUME_DOWN -> HardwareKeyStep.DOWN
                                KeyEvent.KEYCODE_HEADSETHOOK,
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_MEDIA_NEXT,
                                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                    HardwareTriggerController.executeVideoTriggerAction(applicationContext, preferencesRepository)
                                    null
                                }
                                else -> null
                            }
                            if (step != null) {
                                HardwareTriggerController.onHardwareKeyPressed(
                                    context = applicationContext,
                                    step = step,
                                    preferencesRepository = preferencesRepository
                                )
                                return true
                            }
                        }
                        return super.onMediaButtonEvent(mediaButtonIntent)
                    }
                })
                val volumeProvider = object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
                    override fun onAdjustVolume(direction: Int) {
                        val step = when {
                            direction > 0 -> HardwareKeyStep.UP
                            direction < 0 -> HardwareKeyStep.DOWN
                            else -> null
                        }
                        if (step != null) {
                            Log.d(TAG, "MediaSession: Detected volume step $step in background")
                            HardwareTriggerController.onHardwareKeyPressed(
                                context = applicationContext,
                                step = step,
                                preferencesRepository = preferencesRepository
                            )
                        }
                    }
                }
                setPlaybackToRemote(volumeProvider)
                isActive = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not initialize MediaSession volume provider", e)
        }
    }

    private fun setupVolumeObserver() {
        try {
            val audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                centerStreamVolumes(audioManager)
            }
            volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    val am = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
                    for (stream in streamsToMonitor) {
                        val current = am.getStreamVolume(stream)
                        val prev = lastStreamVolumes[stream] ?: current
                        if (current != prev) {
                            val step = if (current > prev) HardwareKeyStep.UP else HardwareKeyStep.DOWN
                            lastStreamVolumes[stream] = current
                            Log.d(TAG, "ContentObserver: Stream $stream changed ($prev -> $current), registered step: $step")
                            HardwareTriggerController.onHardwareKeyPressed(
                                context = applicationContext,
                                step = step,
                                preferencesRepository = preferencesRepository
                            )
                            // If stream reached bounds (0 or max), gently reset to midpoint so future clicks trigger
                            val maxVol = am.getStreamMaxVolume(stream)
                            val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) am.getStreamMinVolume(stream) else 0
                            if (current <= minVol || current >= maxVol) {
                                val resetVol = (minVol + maxVol) / 2
                                try {
                                    am.setStreamVolume(stream, resetVol, 0)
                                    lastStreamVolumes[stream] = resetVol
                                } catch (_: Exception) {}
                            }
                            break
                        }
                    }
                }
            }
            contentResolver.registerContentObserver(
                android.provider.Settings.System.CONTENT_URI,
                true,
                volumeObserver!!
            )
            listOf("volume_music", "volume_ring", "volume_system", "volume_voice", "volume_notification").forEach { key ->
                try {
                    val uri = android.provider.Settings.System.getUriFor(key)
                    if (uri != null) {
                        contentResolver.registerContentObserver(uri, false, volumeObserver!!)
                    }
                } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not register volume ContentObserver", e)
        }
    }

    private fun centerStreamVolumes(am: AudioManager) {
        for (stream in streamsToMonitor) {
            try {
                val current = am.getStreamVolume(stream)
                lastStreamVolumes[stream] = current
                val maxVol = am.getStreamMaxVolume(stream)
                val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) am.getStreamMinVolume(stream) else 0
                if (current <= minVol || current >= maxVol) {
                    val mid = (minVol + maxVol) / 2
                    am.setStreamVolume(stream, mid, 0)
                    lastStreamVolumes[stream] = mid
                }
            } catch (_: Exception) {}
        }
    }

    private fun setupSilentAudioTrack() {
        try {
            val sampleRate = 44100
            val frameCount = sampleRate // 1 second buffer
            val bufferSize = frameCount * 2 // 16-bit mono = 2 bytes per frame
            val silentData = ByteArray(bufferSize)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            val written = track.write(silentData, 0, silentData.size)
            if (written > 0) {
                track.setLoopPoints(0, frameCount, -1) // Infinite loop in hardware/DSP
                track.play()
                silentAudioTrack = track
                Log.d(TAG, "Silent audio static loop active for continuous background hardware volume key routing")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Silent audio keep-alive could not be initialized", e)
        }
    }

    private fun setupVolumeChangeReceiver() {
        try {
            volumeChangeReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                        val newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                        val prevVol = intent.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1)
                        if (newVol != -1 && prevVol != -1 && newVol != prevVol) {
                            val step = if (newVol > prevVol) HardwareKeyStep.UP else HardwareKeyStep.DOWN
                            Log.d(TAG, "VOLUME_CHANGED_ACTION: $step ($prevVol -> $newVol)")
                            HardwareTriggerController.onHardwareKeyPressed(
                                context = applicationContext,
                                step = step,
                                preferencesRepository = preferencesRepository
                            )
                        }
                    }
                }
            }
            val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION").apply {
                addAction("android.media.RINGER_MODE_CHANGED")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(volumeChangeReceiver, filter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(volumeChangeReceiver, filter)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not register VOLUME_CHANGED_ACTION receiver", e)
        }
    }

    private fun setupShakeDetector() {
        shakeDetector = com.example.trigger.ShakeDetector {
            Log.w(TAG, "Shake gesture triggered video recording action")
            HardwareTriggerController.executeVideoTriggerAction(applicationContext, preferencesRepository)
        }
    }

    private fun teardownListeners() {
        try {
            volumeObserver?.let {
                contentResolver.unregisterContentObserver(it)
                volumeObserver = null
            }
        } catch (_: Exception) {}
        try {
            mediaSession?.let {
                it.isActive = false
                it.release()
                mediaSession = null
            }
        } catch (_: Exception) {}
        try {
            silentAudioTrack?.pause()
            silentAudioTrack?.flush()
            silentAudioTrack?.release()
            silentAudioTrack = null
        } catch (_: Exception) {}
        try {
            volumeChangeReceiver?.let {
                unregisterReceiver(it)
                volumeChangeReceiver = null
            }
        } catch (_: Exception) {}
        try {
            screenStateReceiver?.let {
                unregisterReceiver(it)
                screenStateReceiver = null
            }
        } catch (_: Exception) {}
        try {
            shakeDetector?.stop()
            shakeDetector = null
        } catch (_: Exception) {}
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
            wakeLock = null
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        HardwareTriggerController.setServiceRunning(false)
        HardwareTriggerController.resetProgress()
        teardownListeners()
        phoneStateReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        notificationManager.cancel(NOTIFICATION_ID)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "HardwareTriggerService"
        const val CHANNEL_ID = "silent_guard_hardware_trigger_v1"
        const val NOTIFICATION_ID = 9229

        const val ACTION_START_SERVICE = "com.example.action.START_HARDWARE_TRIGGER"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_HARDWARE_TRIGGER"

        fun start(context: Context) {
            try {
                val intent = Intent(context, HardwareTriggerService::class.java).apply {
                    action = ACTION_START_SERVICE
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start HardwareTriggerService", e)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, HardwareTriggerService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            context.startService(intent)
        }
    }
}
