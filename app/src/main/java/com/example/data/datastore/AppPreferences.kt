package com.example.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.camera.AudioBitrate
import com.example.camera.AudioFormat
import com.example.camera.PhotoQualityOption
import com.example.camera.VideoQualityOption
import com.example.trigger.EmergencyTriggerAction
import com.example.trigger.HardwareSequenceType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "silent_guard_prefs")

enum class CleanupPolicy {
    AUTO_DELETE_OLDEST,
    STOP_RECORDING
}

enum class AppThemeMode(val displayName: String) {
    SYSTEM("Follow System"),
    DARK("Always Dark"),
    LIGHT("Always Light")
}

enum class AppAccentTheme(val displayName: String, val hexColor: Long) {
    CYAN("Electric Cyan", 0xFF00E5FF),
    EMERALD("Tactical Emerald", 0xFF10B981),
    AMBER("Alert Amber", 0xFFF59E0B),
    VIOLET("Cyber Violet", 0xFFA855F7),
    CRIMSON("Stealth Crimson", 0xFFFF1744),
    SLATE("Minimalist Slate", 0xFF94A3B8)
}

data class UserSettings(
    val segmentDurationSec: Int = 0, // 0 = Unlimited continuous recording
    val recordAudio: Boolean = true,
    val storageLimitMb: Long = 2048L, // 2 GB
    val cleanupPolicy: CleanupPolicy = CleanupPolicy.AUTO_DELETE_OLDEST,
    val preferredLens: String = "BACK", // "BACK" or "FRONT"
    val activeLauncherAlias: String = "DEFAULT",
    val doublePressIntervalMs: Long = 500L,
    val customMaskName: String = "",
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val accentTheme: AppAccentTheme = AppAccentTheme.CYAN,

    // Hardware button background listener settings
    val hardwareTriggerServiceEnabled: Boolean = true,
    val hardwareSequenceType: HardwareSequenceType = HardwareSequenceType.DOWN_UP_DOWN,
    val hardwareSequenceClicks: Int = 3,
    val hardwareSequenceTimeoutMs: Long = 1000L,
    val emergencyTriggerAction: EmergencyTriggerAction = EmergencyTriggerAction.RECORD_IMMEDIATELY,
    val discreetVibrationEnabled: Boolean = true,
    val startAtBootEnabled: Boolean = true,
    val stealthNotificationMode: Boolean = false,
    val emergencyContactsJson: String = "[]",
    val emergencySosMessage: String = "EMERGENCY: Silent Guard safety alert triggered. Please check on my safety immediately!",

    // Camera Quality Setting
    val videoQuality: VideoQualityOption = VideoQualityOption.HD_720P,
    val videoFps: Int = 30,
    val photoQuality: PhotoQualityOption = PhotoQualityOption.MAX,
    val jpegQuality: Int = 90,
    val audioFormat: AudioFormat = AudioFormat.AAC,
    val audioBitrate: AudioBitrate = AudioBitrate.B128,

    // App Security & Lock Settings
    val appLockEnabled: Boolean = false,
    val pinCodeHash: String = "",
    val biometricUnlockEnabled: Boolean = false,
    val lockVaultOnly: Boolean = false,

    // Custom Icon Path from File Manager
    val customIconPath: String = "",

    // Emergency Photo Capture (Sequence B)
    val emergencyPhotosEnabled: Boolean = false,
    val photoSequenceType: HardwareSequenceType = HardwareSequenceType.UP_DOWN_UP,
    val photoSequenceClicks: Int = 3,
    val photoSequenceTimeoutMs: Long = 1000L,

    // Emergency Audio Capture (Sequence C)
    val emergencyAudioEnabled: Boolean = true,
    val audioSequenceType: HardwareSequenceType = HardwareSequenceType.UP_UP_DOWN,

    // Shake Gesture Trigger
    val shakeTriggerEnabled: Boolean = false,
    val shakeSensitivityGForce: Float = 2.7f,

    // Stealth Fake Crash Disguise
    val fakeCrashOnWrongPin: Boolean = true,

    // High Utility Implications: Disguise Calculator, Decoy PIN, Dead-Man Timer, Panic Wipe PIN
    val calculatorDisguiseEnabled: Boolean = false,
    val decoyPinCodeHash: String = "",
    val panicPinCodeHash: String = "",
    val deadManTimerMinutes: Int = 0
)

class PreferencesRepository(val context: Context) {

    private object Keys {
        val SEGMENT_DURATION = intPreferencesKey("segment_duration_sec")
        val RECORD_AUDIO = booleanPreferencesKey("record_audio")
        val STORAGE_LIMIT_MB = longPreferencesKey("storage_limit_mb")
        val CLEANUP_POLICY = stringPreferencesKey("cleanup_policy")
        val PREFERRED_LENS = stringPreferencesKey("preferred_lens")
        val ACTIVE_ALIAS = stringPreferencesKey("active_launcher_alias")
        val DOUBLE_PRESS_INTERVAL = longPreferencesKey("double_press_interval_ms")
        val CUSTOM_MASK_NAME = stringPreferencesKey("custom_mask_name")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_THEME = stringPreferencesKey("accent_theme")

        // Hardware trigger keys (Sequence A - Emergency Video)
        val HARDWARE_TRIGGER_SERVICE_ENABLED = booleanPreferencesKey("hardware_trigger_service_enabled")
        val HARDWARE_SEQUENCE_TYPE = stringPreferencesKey("hardware_sequence_type")
        val HARDWARE_SEQUENCE_CLICKS = intPreferencesKey("hardware_sequence_clicks")
        val HARDWARE_SEQUENCE_TIMEOUT = longPreferencesKey("hardware_sequence_timeout")
        val EMERGENCY_TRIGGER_ACTION = stringPreferencesKey("emergency_trigger_action")
        val DISCREET_VIBRATION_ENABLED = booleanPreferencesKey("discreet_vibration_enabled")
        val START_AT_BOOT_ENABLED = booleanPreferencesKey("start_at_boot_enabled")
        val STEALTH_NOTIF_MODE = booleanPreferencesKey("stealth_notif_mode")
        val EMERGENCY_CONTACTS = stringPreferencesKey("emergency_contacts_json")
        val EMERGENCY_SOS_MESSAGE = stringPreferencesKey("emergency_sos_message")

        // Emergency Photo Capture keys (Sequence B)
        val EMERGENCY_PHOTOS_ENABLED = booleanPreferencesKey("emergency_photos_enabled")
        val PHOTO_SEQUENCE_TYPE = stringPreferencesKey("photo_sequence_type")
        val PHOTO_SEQUENCE_CLICKS = intPreferencesKey("photo_sequence_clicks")
        val PHOTO_SEQUENCE_TIMEOUT = longPreferencesKey("photo_sequence_timeout")

        // Emergency Audio Capture keys (Sequence C)
        val EMERGENCY_AUDIO_ENABLED = booleanPreferencesKey("emergency_audio_enabled")
        val AUDIO_SEQUENCE_TYPE = stringPreferencesKey("audio_sequence_type")

        // Video Quality
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val VIDEO_FPS = intPreferencesKey("video_fps")
        val PHOTO_QUALITY = stringPreferencesKey("photo_quality")
        val JPEG_QUALITY = intPreferencesKey("jpeg_quality")
        val AUDIO_FORMAT = stringPreferencesKey("audio_format")
        val AUDIO_BITRATE = stringPreferencesKey("audio_bitrate")

        // App Lock Keys
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val PIN_CODE_HASH = stringPreferencesKey("pin_code_hash")
        val BIOMETRIC_UNLOCK_ENABLED = booleanPreferencesKey("biometric_unlock_enabled")
        val LOCK_VAULT_ONLY = booleanPreferencesKey("lock_vault_only")

        // Custom Icon Path from File Manager
        val CUSTOM_ICON_PATH = stringPreferencesKey("custom_icon_path")

        // Shake & Fake Crash Keys
        val SHAKE_TRIGGER_ENABLED = booleanPreferencesKey("shake_trigger_enabled")
        val SHAKE_SENSITIVITY = floatPreferencesKey("shake_sensitivity_gforce")
        val FAKE_CRASH_ON_WRONG_PIN = booleanPreferencesKey("fake_crash_on_wrong_pin")

        val CALCULATOR_DISGUISE_ENABLED = booleanPreferencesKey("calculator_disguise_enabled")
        val DECOY_PIN_CODE_HASH = stringPreferencesKey("decoy_pin_code_hash")
        val PANIC_PIN_CODE_HASH = stringPreferencesKey("panic_pin_code_hash")
        val DEAD_MAN_TIMER_MINUTES = intPreferencesKey("dead_man_timer_minutes")
    }

    val userSettingsFlow: Flow<UserSettings> = context.dataStore.data.map { preferences ->
        UserSettings(
            segmentDurationSec = preferences[Keys.SEGMENT_DURATION] ?: 0,
            recordAudio = preferences[Keys.RECORD_AUDIO] ?: true,
            storageLimitMb = preferences[Keys.STORAGE_LIMIT_MB] ?: 2048L,
            cleanupPolicy = try {
                CleanupPolicy.valueOf(preferences[Keys.CLEANUP_POLICY] ?: CleanupPolicy.AUTO_DELETE_OLDEST.name)
            } catch (_: Exception) {
                CleanupPolicy.AUTO_DELETE_OLDEST
            },
            preferredLens = preferences[Keys.PREFERRED_LENS] ?: "BACK",
            activeLauncherAlias = preferences[Keys.ACTIVE_ALIAS] ?: "DEFAULT",
            doublePressIntervalMs = preferences[Keys.DOUBLE_PRESS_INTERVAL] ?: 500L,
            customMaskName = preferences[Keys.CUSTOM_MASK_NAME] ?: "",
            themeMode = try {
                AppThemeMode.valueOf(preferences[Keys.THEME_MODE] ?: AppThemeMode.SYSTEM.name)
            } catch (_: Exception) {
                AppThemeMode.SYSTEM
            },
            accentTheme = try {
                AppAccentTheme.valueOf(preferences[Keys.ACCENT_THEME] ?: AppAccentTheme.CYAN.name)
            } catch (_: Exception) {
                AppAccentTheme.CYAN
            },
            hardwareTriggerServiceEnabled = preferences[Keys.HARDWARE_TRIGGER_SERVICE_ENABLED] ?: true,
            hardwareSequenceType = try {
                HardwareSequenceType.valueOf(preferences[Keys.HARDWARE_SEQUENCE_TYPE] ?: HardwareSequenceType.DOWN_UP_DOWN.name)
            } catch (_: Exception) {
                HardwareSequenceType.DOWN_UP_DOWN
            },
            hardwareSequenceClicks = preferences[Keys.HARDWARE_SEQUENCE_CLICKS] ?: 3,
            hardwareSequenceTimeoutMs = preferences[Keys.HARDWARE_SEQUENCE_TIMEOUT] ?: 1000L,
            emergencyTriggerAction = try {
                EmergencyTriggerAction.valueOf(preferences[Keys.EMERGENCY_TRIGGER_ACTION] ?: EmergencyTriggerAction.RECORD_IMMEDIATELY.name)
            } catch (_: Exception) {
                EmergencyTriggerAction.RECORD_IMMEDIATELY
            },
            discreetVibrationEnabled = preferences[Keys.DISCREET_VIBRATION_ENABLED] ?: true,
            startAtBootEnabled = preferences[Keys.START_AT_BOOT_ENABLED] ?: true,
            stealthNotificationMode = preferences[Keys.STEALTH_NOTIF_MODE] ?: false,
            emergencyContactsJson = preferences[Keys.EMERGENCY_CONTACTS] ?: "[]",
            emergencySosMessage = preferences[Keys.EMERGENCY_SOS_MESSAGE] ?: "EMERGENCY: Silent Guard safety alert triggered. Please check on my safety immediately!",
            videoQuality = try {
                VideoQualityOption.valueOf(preferences[Keys.VIDEO_QUALITY] ?: VideoQualityOption.HD_720P.name)
            } catch (_: Exception) {
                VideoQualityOption.HD_720P
            },
            videoFps = preferences[Keys.VIDEO_FPS] ?: 30,
            photoQuality = try {
                PhotoQualityOption.valueOf(preferences[Keys.PHOTO_QUALITY] ?: PhotoQualityOption.MAX.name)
            } catch (_: Exception) {
                PhotoQualityOption.MAX
            },
            jpegQuality = preferences[Keys.JPEG_QUALITY] ?: 90,
            audioFormat = try {
                AudioFormat.valueOf(preferences[Keys.AUDIO_FORMAT] ?: AudioFormat.AAC.name)
            } catch (_: Exception) {
                AudioFormat.AAC
            },
            audioBitrate = try {
                AudioBitrate.valueOf(preferences[Keys.AUDIO_BITRATE] ?: AudioBitrate.B128.name)
            } catch (_: Exception) {
                AudioBitrate.B128
            },
            appLockEnabled = preferences[Keys.APP_LOCK_ENABLED] ?: false,
            pinCodeHash = (preferences[Keys.PIN_CODE_HASH] ?: "").ifBlank {
                try {
                    context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE).getString("pin_code_hash", "") ?: ""
                } catch (_: Exception) { "" }
            },
            biometricUnlockEnabled = preferences[Keys.BIOMETRIC_UNLOCK_ENABLED] ?: false,
            lockVaultOnly = preferences[Keys.LOCK_VAULT_ONLY] ?: false,
            customIconPath = preferences[Keys.CUSTOM_ICON_PATH] ?: "",
            emergencyPhotosEnabled = preferences[Keys.EMERGENCY_PHOTOS_ENABLED] ?: false,
            photoSequenceType = try {
                HardwareSequenceType.valueOf(preferences[Keys.PHOTO_SEQUENCE_TYPE] ?: HardwareSequenceType.UP_DOWN_UP.name)
            } catch (_: Exception) {
                HardwareSequenceType.UP_DOWN_UP
            },
            photoSequenceClicks = preferences[Keys.PHOTO_SEQUENCE_CLICKS] ?: 3,
            photoSequenceTimeoutMs = preferences[Keys.PHOTO_SEQUENCE_TIMEOUT] ?: 1000L,
            emergencyAudioEnabled = preferences[Keys.EMERGENCY_AUDIO_ENABLED] ?: true,
            audioSequenceType = try {
                HardwareSequenceType.valueOf(preferences[Keys.AUDIO_SEQUENCE_TYPE] ?: HardwareSequenceType.UP_UP_DOWN.name)
            } catch (_: Exception) {
                HardwareSequenceType.UP_UP_DOWN
            },
            shakeTriggerEnabled = preferences[Keys.SHAKE_TRIGGER_ENABLED] ?: false,
            shakeSensitivityGForce = preferences[Keys.SHAKE_SENSITIVITY] ?: 2.7f,
            fakeCrashOnWrongPin = preferences[Keys.FAKE_CRASH_ON_WRONG_PIN] ?: true,
            calculatorDisguiseEnabled = preferences[Keys.CALCULATOR_DISGUISE_ENABLED] ?: false,
            decoyPinCodeHash = preferences[Keys.DECOY_PIN_CODE_HASH] ?: "",
            panicPinCodeHash = preferences[Keys.PANIC_PIN_CODE_HASH] ?: "",
            deadManTimerMinutes = preferences[Keys.DEAD_MAN_TIMER_MINUTES] ?: 0
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentTheme(accent: AppAccentTheme) {
        context.dataStore.edit { it[Keys.ACCENT_THEME] = accent.name }
    }

    suspend fun setCustomMaskName(name: String) {
        context.dataStore.edit { it[Keys.CUSTOM_MASK_NAME] = name }
    }

    suspend fun setSegmentDuration(seconds: Int) {
        context.dataStore.edit { it[Keys.SEGMENT_DURATION] = seconds }
    }

    suspend fun setRecordAudio(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RECORD_AUDIO] = enabled }
    }

    suspend fun setStorageLimitMb(limitMb: Long) {
        context.dataStore.edit { it[Keys.STORAGE_LIMIT_MB] = limitMb }
    }

    suspend fun setCleanupPolicy(policy: CleanupPolicy) {
        context.dataStore.edit { it[Keys.CLEANUP_POLICY] = policy.name }
    }

    suspend fun setPreferredLens(lens: String) {
        context.dataStore.edit { it[Keys.PREFERRED_LENS] = lens }
    }

    suspend fun setActiveLauncherAlias(aliasKey: String) {
        context.dataStore.edit { it[Keys.ACTIVE_ALIAS] = aliasKey }
    }


    suspend fun setDoublePressInterval(intervalMs: Long) {
        context.dataStore.edit { it[Keys.DOUBLE_PRESS_INTERVAL] = intervalMs }
    }

    suspend fun setHardwareTriggerServiceEnabled(enabled: Boolean) {
        try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            sp.edit().putBoolean("hardware_trigger_enabled", enabled).apply()
        } catch (_: Exception) {}
        context.dataStore.edit { it[Keys.HARDWARE_TRIGGER_SERVICE_ENABLED] = enabled }
    }

    fun isHardwareTriggerEnabledFast(): Boolean {
        return try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            sp.getBoolean("hardware_trigger_enabled", true)
        } catch (_: Exception) {
            true
        }
    }

    suspend fun setHardwareSequenceType(type: HardwareSequenceType) {
        context.dataStore.edit { it[Keys.HARDWARE_SEQUENCE_TYPE] = type.name }
    }

    suspend fun setHardwareSequenceClicks(clicks: Int) {
        context.dataStore.edit { it[Keys.HARDWARE_SEQUENCE_CLICKS] = clicks }
    }

    suspend fun setEmergencyTriggerAction(action: EmergencyTriggerAction) {
        context.dataStore.edit { it[Keys.EMERGENCY_TRIGGER_ACTION] = action.name }
    }

    suspend fun setDiscreetVibrationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DISCREET_VIBRATION_ENABLED] = enabled }
    }

    suspend fun setStartAtBootEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.START_AT_BOOT_ENABLED] = enabled }
    }

    suspend fun setStealthNotificationMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.STEALTH_NOTIF_MODE] = enabled }
    }

    suspend fun setEmergencyContactsJson(json: String) {
        context.dataStore.edit { it[Keys.EMERGENCY_CONTACTS] = json }
    }

    suspend fun setEmergencySosMessage(message: String) {
        context.dataStore.edit { it[Keys.EMERGENCY_SOS_MESSAGE] = message }
    }

    suspend fun setVideoQuality(quality: VideoQualityOption) {
        context.dataStore.edit { it[Keys.VIDEO_QUALITY] = quality.name }
    }

    suspend fun setVideoFps(fps: Int) {
        context.dataStore.edit { it[Keys.VIDEO_FPS] = fps }
    }

    suspend fun setPhotoQuality(quality: PhotoQualityOption) {
        context.dataStore.edit { it[Keys.PHOTO_QUALITY] = quality.name }
    }

    suspend fun setJpegQuality(quality: Int) {
        context.dataStore.edit { it[Keys.JPEG_QUALITY] = quality }
    }

    suspend fun setAudioFormat(format: AudioFormat) {
        context.dataStore.edit { it[Keys.AUDIO_FORMAT] = format.name }
    }

    suspend fun setAudioBitrate(bitrate: AudioBitrate) {
        context.dataStore.edit { it[Keys.AUDIO_BITRATE] = bitrate.name }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
        sp.edit().putBoolean("app_lock_enabled", enabled).commit()
        val hash = sp.getString("pin_code_hash", "") ?: ""
        val vaultOnly = sp.getBoolean("lock_vault_only", false)
        val biometric = sp.getBoolean("biometric_unlock_enabled", false)
        com.example.security.AppSecurityManager.setCachedPin(
            context,
            hash,
            appLockEnabled = enabled,
            lockVaultOnly = vaultOnly,
            biometricEnabled = biometric
        )
        if (!enabled) {
            com.example.security.AppSecurityManager.unlock()
        }
        context.dataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setPinCodeHash(hash: String) {
        val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
        val vaultOnly = sp.getBoolean("lock_vault_only", false)
        val lockEnabled = if (hash.isNotBlank()) true else sp.getBoolean("app_lock_enabled", false)
        val biometric = sp.getBoolean("biometric_unlock_enabled", false)
        sp.edit().putString("pin_code_hash", hash).putBoolean("app_lock_enabled", lockEnabled).commit()
        com.example.security.AppSecurityManager.setCachedPin(
            context,
            hash,
            appLockEnabled = lockEnabled,
            lockVaultOnly = vaultOnly,
            biometricEnabled = biometric
        )
        if (hash.isBlank() && !biometric) {
            com.example.security.AppSecurityManager.unlock()
        }
        context.dataStore.edit {
            it[Keys.PIN_CODE_HASH] = hash
            if (hash.isNotBlank()) {
                it[Keys.APP_LOCK_ENABLED] = true
            }
        }
    }

    suspend fun setBiometricUnlockEnabled(enabled: Boolean) {
        val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
        sp.edit().putBoolean("biometric_unlock_enabled", enabled).commit()
        val hash = sp.getString("pin_code_hash", "") ?: ""
        val lockEnabled = sp.getBoolean("app_lock_enabled", false)
        val vaultOnly = sp.getBoolean("lock_vault_only", false)
        com.example.security.AppSecurityManager.setCachedPin(
            context,
            hash,
            appLockEnabled = lockEnabled,
            lockVaultOnly = vaultOnly,
            biometricEnabled = enabled
        )
        context.dataStore.edit { it[Keys.BIOMETRIC_UNLOCK_ENABLED] = enabled }
    }

    suspend fun setLockVaultOnly(enabled: Boolean) {
        val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
        sp.edit().putBoolean("lock_vault_only", enabled).commit()
        val hash = sp.getString("pin_code_hash", "") ?: ""
        val lockEnabled = sp.getBoolean("app_lock_enabled", false)
        val biometric = sp.getBoolean("biometric_unlock_enabled", false)
        com.example.security.AppSecurityManager.setCachedPin(
            context,
            hash,
            appLockEnabled = lockEnabled,
            lockVaultOnly = enabled,
            biometricEnabled = biometric
        )
        if (enabled) {
            com.example.security.AppSecurityManager.unlock()
        }
        context.dataStore.edit { it[Keys.LOCK_VAULT_ONLY] = enabled }
    }

    suspend fun setCustomIconPath(path: String) {
        context.dataStore.edit { it[Keys.CUSTOM_ICON_PATH] = path }
    }

    suspend fun setEmergencyPhotosEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EMERGENCY_PHOTOS_ENABLED] = enabled }
    }

    suspend fun setPhotoSequenceType(type: HardwareSequenceType) {
        context.dataStore.edit { it[Keys.PHOTO_SEQUENCE_TYPE] = type.name }
    }

    suspend fun setPhotoSequenceClicks(clicks: Int) {
        context.dataStore.edit { it[Keys.PHOTO_SEQUENCE_CLICKS] = clicks }
    }

    suspend fun setPhotoSequenceTimeout(timeoutMs: Long) {
        context.dataStore.edit { it[Keys.PHOTO_SEQUENCE_TIMEOUT] = timeoutMs }
    }

    suspend fun setHardwareSequenceTimeout(timeoutMs: Long) {
        context.dataStore.edit {
            it[Keys.HARDWARE_SEQUENCE_TIMEOUT] = timeoutMs
            it[Keys.PHOTO_SEQUENCE_TIMEOUT] = timeoutMs
        }
    }

    suspend fun setEmergencyAudioEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EMERGENCY_AUDIO_ENABLED] = enabled }
    }

    suspend fun setAudioSequenceType(type: HardwareSequenceType) {
        context.dataStore.edit { it[Keys.AUDIO_SEQUENCE_TYPE] = type.name }
    }

    suspend fun setShakeTriggerEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHAKE_TRIGGER_ENABLED] = enabled }
    }

    suspend fun setShakeSensitivity(sensitivity: Float) {
        context.dataStore.edit { it[Keys.SHAKE_SENSITIVITY] = sensitivity }
    }

    suspend fun setFakeCrashOnWrongPin(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FAKE_CRASH_ON_WRONG_PIN] = enabled }
    }

    suspend fun setCalculatorDisguiseEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CALCULATOR_DISGUISE_ENABLED] = enabled }
    }

    suspend fun setDecoyPinCodeHash(hash: String) {
        val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
        sp.edit().putString("decoy_pin_code_hash", hash).commit()
        com.example.security.AppSecurityManager.setCachedDecoyPin(context, hash)
        context.dataStore.edit { it[Keys.DECOY_PIN_CODE_HASH] = hash }
    }

    suspend fun setPanicPinCodeHash(hash: String) {
        val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
        sp.edit().putString("panic_pin_code_hash", hash).commit()
        com.example.security.AppSecurityManager.setCachedPanicPin(context, hash)
        context.dataStore.edit { it[Keys.PANIC_PIN_CODE_HASH] = hash }
    }

    suspend fun setDeadManTimerMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.DEAD_MAN_TIMER_MINUTES] = minutes }
    }
}
