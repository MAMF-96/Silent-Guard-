package com.example.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.example.BuildConfig
import com.example.trigger.TriggerServiceStarter
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A newer build published on the repository's GitHub Releases page. */
data class AvailableUpdate(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val sizeBytes: Long,
    val notes: String
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AvailableUpdate) : UpdateState
    data class Downloading(val update: AvailableUpdate, val progress: Float) : UpdateState
    data class Installing(val update: AvailableUpdate) : UpdateState
    data class Failed(val reason: FailReason) : UpdateState
}

enum class FailReason { NETWORK, DOWNLOAD, SIGNATURE, INSTALL }

/**
 * Checks GitHub Releases for a newer APK, downloads it and hands it to Android's installer.
 * Android only accepts an update signed with the same key as the installed app, and the
 * signature is also checked here before the installer is opened.
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val LATEST_URL = "https://api.github.com/repos/MAMF-96/Silent-Guard-/releases/latest"
    private const val PREFS = "app_updater"
    private const val KEY_AUTO = "auto_check"
    private const val KEY_LAST_CHECK = "last_check"
    private const val KEY_DISMISSED = "dismissed_code"
    private const val AUTO_INTERVAL_MS = 6L * 60 * 60 * 1000
    private const val TIMEOUT_MS = 15_000

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _autoCheck = MutableStateFlow(true)
    val autoCheck: StateFlow<Boolean> = _autoCheck.asStateFlow()

    /** Version code of a release tag "v1.0.<run>" (CI sets versionCode = 100 + run). */
    fun versionCodeFromTag(tag: String): Int? {
        val run = tag.trim().removePrefix("v").split('.').lastOrNull()?.toIntOrNull() ?: return null
        return 100 + run
    }

    fun parseRelease(json: String): AvailableUpdate? {
        val root = JSONObject(json)
        val tag = root.optString("tag_name")
        val code = versionCodeFromTag(tag) ?: return null
        val assets = root.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val name = asset.optString("name")
            if (name.endsWith(".apk")) {
                return AvailableUpdate(
                    versionName = tag.removePrefix("v"),
                    versionCode = code,
                    apkUrl = asset.optString("browser_download_url"),
                    sizeBytes = asset.optLong("size"),
                    notes = root.optString("body").lines().take(12).joinToString("\n").trim()
                )
            }
        }
        return null
    }

    fun loadSettings(context: Context) {
        _autoCheck.value = prefs(context).getBoolean(KEY_AUTO, true)
    }

    fun setAutoCheck(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO, enabled).apply()
        _autoCheck.value = enabled
    }

    /** True if the user already said "Later" to this version: no pop-up, but Settings still shows it. */
    fun isDismissed(context: Context, update: AvailableUpdate): Boolean =
        prefs(context).getInt(KEY_DISMISSED, 0) >= update.versionCode

    fun dismiss(context: Context, update: AvailableUpdate) {
        prefs(context).edit().putInt(KEY_DISMISSED, update.versionCode).apply()
    }

    /** Called when the app comes to the foreground: checks at most every 6 hours. */
    fun maybeAutoCheck(context: Context) {
        val app = context.applicationContext
        loadSettings(app)
        if (!_autoCheck.value) return
        val last = prefs(app).getLong(KEY_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < AUTO_INTERVAL_MS && _state.value !is UpdateState.Failed) return
        TriggerServiceStarter.scope.launch { check(app) }
    }

    suspend fun check(context: Context) {
        val current = _state.value
        if (current is UpdateState.Checking) return
        if ((current is UpdateState.Downloading || current is UpdateState.Installing) && installJob?.isActive == true) return
        _state.value = UpdateState.Checking
        _state.value = withContext(Dispatchers.IO) {
            try {
                val connection = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "SilentGuard-Updater")
                }
                val body = try {
                    if (connection.responseCode != 200) throw java.io.IOException("HTTP ${connection.responseCode}")
                    connection.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    connection.disconnect()
                }
                prefs(context).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                val update = parseRelease(body)
                if (update != null && update.versionCode > BuildConfig.VERSION_CODE) {
                    UpdateState.Available(update)
                } else {
                    UpdateState.UpToDate
                }
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed", e)
                UpdateState.Failed(FailReason.NETWORK)
            }
        }
    }

    /** True when Android lets this app open the installer ("Install unknown apps" allowed). */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    @Volatile
    private var installJob: kotlinx.coroutines.Job? = null

    /**
     * Starts the download and install on an app-wide scope, so closing the dialog or leaving
     * the screen does not cancel it halfway.
     */
    fun startUpdate(context: Context, update: AvailableUpdate) {
        if (installJob?.isActive == true) return
        val app = context.applicationContext
        installJob = TriggerServiceStarter.scope.launch { downloadAndInstall(app, update) }
    }

    private suspend fun downloadAndInstall(app: Context, update: AvailableUpdate) {
        _state.value = UpdateState.Downloading(update, 0f)
        try {
            val apk = withContext(Dispatchers.IO) { download(app, update) }
            if (apk == null) {
                _state.value = UpdateState.Failed(FailReason.DOWNLOAD)
                return
            }
            val genuine = withContext(Dispatchers.IO) { sameSigner(app, apk) }
            if (!genuine) {
                apk.delete()
                _state.value = UpdateState.Failed(FailReason.SIGNATURE)
                return
            }
            _state.value = UpdateState.Installing(update)
            val ok = withContext(Dispatchers.IO) { install(app, apk) }
            if (!ok) _state.value = UpdateState.Failed(FailReason.INSTALL)
        } catch (e: Exception) {
            Log.e(TAG, "Update failed", e)
            _state.value = UpdateState.Failed(FailReason.INSTALL)
        }
    }

    internal fun onInstallFailed() {
        _state.value = UpdateState.Failed(FailReason.INSTALL)
    }

    private fun download(context: Context, update: AvailableUpdate): File? {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "update.apk")
        return try {
            var url = URL(update.apkUrl)
            var connection: HttpURLConnection
            var redirects = 0
            while (true) {
                connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "SilentGuard-Updater")
                }
                val code = connection.responseCode
                if (code in 300..399 && redirects < 5) {
                    val next = connection.getHeaderField("Location")
                    connection.disconnect()
                    url = URL(url, next)
                    require(url.protocol == "https") { "Insecure redirect" }
                    redirects++
                    continue
                }
                if (code != 200) throw java.io.IOException("HTTP $code")
                break
            }
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: update.sizeBytes
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (total > 0) _state.value = UpdateState.Downloading(update, (done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            connection.disconnect()
            target
        } catch (e: Exception) {
            Log.w(TAG, "Update download failed", e)
            target.delete()
            null
        }
    }

    private fun sameSigner(context: Context, apk: File): Boolean = try {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(apk.path, flags)
        val installed = pm.getPackageInfo(context.packageName, flags)
        val a = archive?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val b = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        archive?.packageName == context.packageName && a != null && a == b
    } catch (e: Exception) {
        Log.w(TAG, "Could not compare signatures", e)
        false
    }

    private fun install(context: Context, apk: File): Boolean = try {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Later updates can then install without a prompt once this app is the installer.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val callback = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, UpdateInstallReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(callback.intentSender)
        }
        true
    } catch (e: Exception) {
        Log.e(TAG, "Could not start the installer", e)
        false
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
