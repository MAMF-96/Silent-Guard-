package com.example.data.datastore

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.camera.AudioBitrate
import com.example.camera.AudioFormat
import com.example.camera.PhotoQualityOption
import com.example.camera.VideoQualityOption
import com.example.security.AppSecurityManager
import com.example.security.SecurityState
import com.example.trigger.HardwareSequenceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.IOException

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
    /** Disguise icon style: "AUTO" (follow device brand) or an IconPack name. */
    val iconPack: String = "AUTO",
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val accentTheme: AppAccentTheme = AppAccentTheme.CYAN,

    // Hardware button background listener settings
    val hardwareTriggerServiceEnabled: Boolean = false, // K8: opt-in only
    val hardwareSequenceType: HardwareSequenceType = HardwareSequenceType.DOWN_UP_DOWN,
    val hardwareSequenceClicks: Int = 3,
    val hardwareSequenceTimeoutMs: Long = 1000L,
    val discreetVibrationEnabled: Boolean = true,
    val startAtBootEnabled: Boolean = true,
    val stealthNotificationMode: Boolean = false,

    // Camera Quality Setting
    val videoQuality: VideoQualityOption = VideoQualityOption.HD_720P,
    val videoFps: Int = 30,
    val photoQuality: PhotoQualityOption = PhotoQualityOption.MAX,
    val jpegQuality: Int = 90,
    val audioFormat: AudioFormat = AudioFormat.AAC,
    val audioBitrate: AudioBitrate = AudioBitrate.B128,

    // App Security & Lock Settings. Derived from AppSecurityManager (the only store for them).
    // The *PinCodeHash fields are presence markers: non-empty when that PIN exists, never hash material.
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
) {
    val hasRealPin: Boolean get() = pinCodeHash.isNotEmpty()
}

/** Old security values found in DataStore, read once for migration. */
data class LegacySecurityValues(
    val realHash: String?,
    val decoyHash: String?,
    val panicHash: String?,
    val appLockEnabled: Boolean,
    val lockVaultOnly: Boolean,
    val biometricEnabled: Boolean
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
        val ICON_PACK = stringPreferencesKey("launcher_icon_pack")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_THEME = stringPreferencesKey("accent_theme")

        // Hardware trigger keys (Sequence A - Emergency Video)
        val HARDWARE_TRIGGER_SERVICE_ENABLED = booleanPreferencesKey("hardware_trigger_service_enabled")
        val HARDWARE_SEQUENCE_TYPE = stringPreferencesKey("hardware_sequence_type")
        val HARDWARE_SEQUENCE_CLICKS = intPreferencesKey("hardware_sequence_clicks")
        val HARDWARE_SEQUENCE_TIMEOUT = longPreferencesKey("hardware_sequence_timeout")
        val DISCREET_VIBRATION_ENABLED = booleanPreferencesKey("discreet_vibration_enabled")
        val START_AT_BOOT_ENABLED = booleanPreferencesKey("start_at_boot_enabled")
        val STEALTH_NOTIF_MODE = booleanPreferencesKey("stealth_notif_mode")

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

        // Old app lock keys: only read for migration (security state lives in AppSecurityManager).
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

    private companion object {
        const val TAG = "PreferencesRepository"
        const val MIN_SEQUENCE_TIMEOUT_MS = 300L
        const val MAX_SEQUENCE_TIMEOUT_MS = 5_000L
        const val DEFAULT_SEQUENCE_TIMEOUT_MS = 1000L
    }

    /** DataStore contents; a corrupt or unreadable file yields defaults instead of crashing callers. */
    private val preferencesFlow: Flow<Preferences> = context.dataStore.data.catch { e ->
        if (e is IOException) {
            Log.e(TAG, "Settings unreadable, using defaults")
            emit(emptyPreferences())
        } else {
            throw e
        }
    }

    private val securityFlow: Flow<SecurityState> = flow {
        AppSecurityManager.ensureLoaded(context)
        emitAll(AppSecurityManager.securityState)
    }.flowOn(Dispatchers.IO)

    val userSettingsFlow: Flow<UserSettings> = combine(preferencesFlow, securityFlow) { preferences, security ->
        toUserSettings(preferences, security)
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(preferences: Preferences, key: Preferences.Key<String>, default: E): E {
        val raw = preferences[key] ?: return default
        return enumValues<E>().firstOrNull { it.name == raw } ?: run {
            Log.w(TAG, "Invalid value for ${key.name}; using ${default.name}")
            default
        }
    }

    private fun sequenceTimeout(raw: Long?): Long =
        (raw ?: DEFAULT_SEQUENCE_TIMEOUT_MS).coerceIn(MIN_SEQUENCE_TIMEOUT_MS, MAX_SEQUENCE_TIMEOUT_MS)

    private fun marker(present: Boolean): String = if (present) AppSecurityManager.PIN_PRESENT_MARKER else ""

    private fun toUserSettings(preferences: Preferences, security: SecurityState): UserSettings = UserSettings(
        segmentDurationSec = preferences[Keys.SEGMENT_DURATION] ?: 0,
        recordAudio = preferences[Keys.RECORD_AUDIO] ?: true,
        storageLimitMb = preferences[Keys.STORAGE_LIMIT_MB] ?: 2048L,
        // STOP_RECORDING is the safe fallback: an unreadable policy must never start deleting evidence.
        cleanupPolicy = if (preferences[Keys.CLEANUP_POLICY] == null) {
            CleanupPolicy.AUTO_DELETE_OLDEST
        } else {
            enumOrDefault(preferences, Keys.CLEANUP_POLICY, CleanupPolicy.STOP_RECORDING)
        },
        preferredLens = preferences[Keys.PREFERRED_LENS] ?: "BACK",
        activeLauncherAlias = preferences[Keys.ACTIVE_ALIAS] ?: "DEFAULT",
        doublePressIntervalMs = preferences[Keys.DOUBLE_PRESS_INTERVAL] ?: 500L,
        customMaskName = preferences[Keys.CUSTOM_MASK_NAME] ?: "",
        iconPack = preferences[Keys.ICON_PACK] ?: "AUTO",
        themeMode = enumOrDefault(preferences, Keys.THEME_MODE, AppThemeMode.SYSTEM),
        accentTheme = enumOrDefault(preferences, Keys.ACCENT_THEME, AppAccentTheme.CYAN),
        hardwareTriggerServiceEnabled = preferences[Keys.HARDWARE_TRIGGER_SERVICE_ENABLED] ?: false,
        hardwareSequenceType = enumOrDefault(preferences, Keys.HARDWARE_SEQUENCE_TYPE, HardwareSequenceType.DOWN_UP_DOWN),
        hardwareSequenceClicks = preferences[Keys.HARDWARE_SEQUENCE_CLICKS] ?: 3,
        hardwareSequenceTimeoutMs = sequenceTimeout(preferences[Keys.HARDWARE_SEQUENCE_TIMEOUT]),
        discreetVibrationEnabled = preferences[Keys.DISCREET_VIBRATION_ENABLED] ?: true,
        startAtBootEnabled = preferences[Keys.START_AT_BOOT_ENABLED] ?: true,
        stealthNotificationMode = preferences[Keys.STEALTH_NOTIF_MODE] ?: false,
        videoQuality = enumOrDefault(preferences, Keys.VIDEO_QUALITY, VideoQualityOption.HD_720P),
        videoFps = preferences[Keys.VIDEO_FPS] ?: 30,
        photoQuality = enumOrDefault(preferences, Keys.PHOTO_QUALITY, PhotoQualityOption.MAX),
        jpegQuality = preferences[Keys.JPEG_QUALITY] ?: 90,
        audioFormat = enumOrDefault(preferences, Keys.AUDIO_FORMAT, AudioFormat.AAC),
        audioBitrate = enumOrDefault(preferences, Keys.AUDIO_BITRATE, AudioBitrate.B128),
        appLockEnabled = security.appLockEnabled,
        pinCodeHash = marker(security.hasRealPin),
        biometricUnlockEnabled = security.biometricEnabled,
        lockVaultOnly = security.lockVaultOnly,
        customIconPath = preferences[Keys.CUSTOM_ICON_PATH] ?: "",
        emergencyPhotosEnabled = preferences[Keys.EMERGENCY_PHOTOS_ENABLED] ?: false,
        photoSequenceType = enumOrDefault(preferences, Keys.PHOTO_SEQUENCE_TYPE, HardwareSequenceType.UP_DOWN_UP),
        photoSequenceClicks = preferences[Keys.PHOTO_SEQUENCE_CLICKS] ?: 3,
        photoSequenceTimeoutMs = sequenceTimeout(preferences[Keys.PHOTO_SEQUENCE_TIMEOUT] ?: preferences[Keys.HARDWARE_SEQUENCE_TIMEOUT]),
        emergencyAudioEnabled = preferences[Keys.EMERGENCY_AUDIO_ENABLED] ?: true,
        audioSequenceType = enumOrDefault(preferences, Keys.AUDIO_SEQUENCE_TYPE, HardwareSequenceType.UP_UP_DOWN),
        shakeTriggerEnabled = preferences[Keys.SHAKE_TRIGGER_ENABLED] ?: false,
        shakeSensitivityGForce = preferences[Keys.SHAKE_SENSITIVITY] ?: 2.7f,
        fakeCrashOnWrongPin = preferences[Keys.FAKE_CRASH_ON_WRONG_PIN] ?: true,
        calculatorDisguiseEnabled = preferences[Keys.CALCULATOR_DISGUISE_ENABLED] ?: false,
        decoyPinCodeHash = marker(security.hasDecoyPin),
        panicPinCodeHash = marker(security.hasPanicPin),
        deadManTimerMinutes = preferences[Keys.DEAD_MAN_TIMER_MINUTES] ?: 0
    )

    /** Writes one change. Returns false (and logs) when the settings file cannot be written. */
    private suspend fun write(block: (MutablePreferences) -> Unit): Boolean = try {
        context.dataStore.edit { block(it) }
        true
    } catch (e: IOException) {
        Log.e(TAG, "Settings write failed")
        false
    }

    suspend fun setThemeMode(mode: AppThemeMode): Boolean = write { it[Keys.THEME_MODE] = mode.name }

    suspend fun setAccentTheme(accent: AppAccentTheme): Boolean = write { it[Keys.ACCENT_THEME] = accent.name }

    suspend fun setCustomMaskName(name: String): Boolean = write { it[Keys.CUSTOM_MASK_NAME] = name }

    suspend fun setSegmentDuration(seconds: Int): Boolean = write { it[Keys.SEGMENT_DURATION] = seconds }

    suspend fun setRecordAudio(enabled: Boolean): Boolean = write { it[Keys.RECORD_AUDIO] = enabled }

    suspend fun setStorageLimitMb(limitMb: Long): Boolean = write { it[Keys.STORAGE_LIMIT_MB] = limitMb }

    suspend fun setCleanupPolicy(policy: CleanupPolicy): Boolean = write { it[Keys.CLEANUP_POLICY] = policy.name }

    suspend fun setPreferredLens(lens: String): Boolean = write { it[Keys.PREFERRED_LENS] = lens }

    suspend fun setActiveLauncherAlias(aliasKey: String): Boolean = write { it[Keys.ACTIVE_ALIAS] = aliasKey }

    /** "AUTO" or an IconPack name. */
    suspend fun setIconPack(packKey: String): Boolean = write { it[Keys.ICON_PACK] = packKey }

    suspend fun setDoublePressInterval(intervalMs: Long): Boolean = write { it[Keys.DOUBLE_PRESS_INTERVAL] = intervalMs }

    suspend fun setHardwareTriggerServiceEnabled(enabled: Boolean): Boolean {
        try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            sp.edit().putBoolean("hardware_trigger_enabled", enabled).apply()
        } catch (_: Exception) {
        }
        return write { it[Keys.HARDWARE_TRIGGER_SERVICE_ENABLED] = enabled }
    }

    fun isHardwareTriggerEnabledFast(): Boolean {
        return try {
            val sp = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
            sp.getBoolean("hardware_trigger_enabled", false)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun setHardwareSequenceType(type: HardwareSequenceType): Boolean = write { it[Keys.HARDWARE_SEQUENCE_TYPE] = type.name }

    suspend fun setHardwareSequenceClicks(clicks: Int): Boolean = write { it[Keys.HARDWARE_SEQUENCE_CLICKS] = clicks }

    suspend fun setDiscreetVibrationEnabled(enabled: Boolean): Boolean = write { it[Keys.DISCREET_VIBRATION_ENABLED] = enabled }

    suspend fun setStartAtBootEnabled(enabled: Boolean): Boolean = write { it[Keys.START_AT_BOOT_ENABLED] = enabled }

    suspend fun setStealthNotificationMode(enabled: Boolean): Boolean = write { it[Keys.STEALTH_NOTIF_MODE] = enabled }

    suspend fun setVideoQuality(quality: VideoQualityOption): Boolean = write { it[Keys.VIDEO_QUALITY] = quality.name }

    suspend fun setVideoFps(fps: Int): Boolean = write { it[Keys.VIDEO_FPS] = fps }

    suspend fun setPhotoQuality(quality: PhotoQualityOption): Boolean = write { it[Keys.PHOTO_QUALITY] = quality.name }

    suspend fun setJpegQuality(quality: Int): Boolean = write { it[Keys.JPEG_QUALITY] = quality }

    suspend fun setAudioFormat(format: AudioFormat): Boolean = write { it[Keys.AUDIO_FORMAT] = format.name }

    suspend fun setAudioBitrate(bitrate: AudioBitrate): Boolean = write { it[Keys.AUDIO_BITRATE] = bitrate.name }

    suspend fun setCustomIconPath(path: String): Boolean = write { it[Keys.CUSTOM_ICON_PATH] = path }

    suspend fun setEmergencyPhotosEnabled(enabled: Boolean): Boolean = write { it[Keys.EMERGENCY_PHOTOS_ENABLED] = enabled }

    suspend fun setPhotoSequenceType(type: HardwareSequenceType): Boolean = write { it[Keys.PHOTO_SEQUENCE_TYPE] = type.name }

    suspend fun setPhotoSequenceClicks(clicks: Int): Boolean = write { it[Keys.PHOTO_SEQUENCE_CLICKS] = clicks }

    suspend fun setPhotoSequenceTimeout(timeoutMs: Long): Boolean = setHardwareSequenceTimeout(timeoutMs)

    /** One timeout applies to every sequence; stored under both keys so either reader sees it. */
    suspend fun setHardwareSequenceTimeout(timeoutMs: Long): Boolean {
        val value = timeoutMs.coerceIn(MIN_SEQUENCE_TIMEOUT_MS, MAX_SEQUENCE_TIMEOUT_MS)
        return write {
            it[Keys.HARDWARE_SEQUENCE_TIMEOUT] = value
            it[Keys.PHOTO_SEQUENCE_TIMEOUT] = value
        }
    }

    suspend fun setEmergencyAudioEnabled(enabled: Boolean): Boolean = write { it[Keys.EMERGENCY_AUDIO_ENABLED] = enabled }

    suspend fun setAudioSequenceType(type: HardwareSequenceType): Boolean = write { it[Keys.AUDIO_SEQUENCE_TYPE] = type.name }

    suspend fun setShakeTriggerEnabled(enabled: Boolean): Boolean = write { it[Keys.SHAKE_TRIGGER_ENABLED] = enabled }

    suspend fun setShakeSensitivity(sensitivity: Float): Boolean = write { it[Keys.SHAKE_SENSITIVITY] = sensitivity }

    suspend fun setFakeCrashOnWrongPin(enabled: Boolean): Boolean = write { it[Keys.FAKE_CRASH_ON_WRONG_PIN] = enabled }

    suspend fun setCalculatorDisguiseEnabled(enabled: Boolean): Boolean = write { it[Keys.CALCULATOR_DISGUISE_ENABLED] = enabled }

    suspend fun setDeadManTimerMinutes(minutes: Int): Boolean = write { it[Keys.DEAD_MAN_TIMER_MINUTES] = minutes }

    // --- Old security keys: read once by AppSecurityManager for migration, then removed ---

    suspend fun readLegacySecurityValues(): LegacySecurityValues? {
        val prefs = preferencesFlow.first()
        val real = prefs[Keys.PIN_CODE_HASH]
        val decoy = prefs[Keys.DECOY_PIN_CODE_HASH]
        val panic = prefs[Keys.PANIC_PIN_CODE_HASH]
        val anyPresent = listOf(Keys.APP_LOCK_ENABLED, Keys.BIOMETRIC_UNLOCK_ENABLED, Keys.LOCK_VAULT_ONLY)
            .any { prefs.contains(it) } || real != null || decoy != null || panic != null
        if (!anyPresent) return null
        return LegacySecurityValues(
            realHash = real,
            decoyHash = decoy,
            panicHash = panic,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            lockVaultOnly = prefs[Keys.LOCK_VAULT_ONLY] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_UNLOCK_ENABLED] ?: false
        )
    }

    suspend fun clearLegacySecurityKeys(): Boolean = write {
        it.remove(Keys.PIN_CODE_HASH)
        it.remove(Keys.DECOY_PIN_CODE_HASH)
        it.remove(Keys.PANIC_PIN_CODE_HASH)
        it.remove(Keys.APP_LOCK_ENABLED)
        it.remove(Keys.BIOMETRIC_UNLOCK_ENABLED)
        it.remove(Keys.LOCK_VAULT_ONLY)
    }
}
