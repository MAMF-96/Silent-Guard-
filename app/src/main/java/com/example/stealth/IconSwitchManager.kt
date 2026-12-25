package com.example.stealth

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.example.data.datastore.PreferencesRepository
import kotlinx.coroutines.flow.first

class IconSwitchManager(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository
) {
    private val packageManager: PackageManager = context.packageManager
    private val packageName: String = context.packageName

    /** Pack matching this device's brand (what "Automatic" resolves to). */
    val detectedIconPack: IconPack by lazy { runCatching { detectDeviceIconPack() }.getOrDefault(IconPack.GENERIC) }

    /** Icon pack currently selected in settings (Automatic resolved to [detectedIconPack]). */
    suspend fun effectiveIconPack(): IconPack {
        val preference = runCatching { preferencesRepository.userSettingsFlow.first().iconPack }.getOrNull()
        return IconPack.resolve(preference, detectedIconPack)
    }

    /**
     * Enables the requested launcher profile in the selected icon pack and disables every
     * other alias, so exactly one launcher icon stays in the app drawer.
     */
    suspend fun switchAlias(targetAlias: LauncherAlias): Result<Unit> =
        switchAlias(targetAlias, effectiveIconPack())

    /** Like [switchAlias] with an explicit [pack]. DEFAULT and SHIELD_* ignore the pack. */
    suspend fun switchAlias(targetAlias: LauncherAlias, pack: IconPack): Result<Unit> {
        val targetClass = aliasComponentClassName(targetAlias, pack)
        return try {
            // 1. Ensure target activity MainActivity is always enabled
            val mainActivityComponent = ComponentName(packageName, MAIN_ACTIVITY)
            packageManager.setComponentEnabledSetting(
                mainActivityComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            // 2. Enable target alias first, so the app never has zero launcher entries
            packageManager.setComponentEnabledSetting(
                ComponentName(packageName, targetClass),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            // 3. Disable all other aliases (every pack) so there are NEVER duplicate icons
            disableAllExcept(targetClass)

            // Persist new selection
            preferencesRepository.setActiveLauncherAlias(targetAlias.aliasName)
            markLauncherRefreshPending(context)
            Log.i(TAG, "Activated launcher alias ${targetAlias.aliasName} ($targetClass)")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to switch launcher alias to ${targetAlias.aliasName} ($targetClass)", e)
            restoreDefaultAlias()
            Result.failure(e)
        }
    }

    /**
     * Saves the icon style ([IconPack.AUTO_KEY] or a pack name). If a disguise type is active,
     * its launcher icon is switched to the new pack right away; branded profiles are untouched.
     */
    suspend fun setIconPack(preference: String): Result<Unit> {
        val normalized = IconPack.fromKeyOrNull(preference)?.name ?: IconPack.AUTO_KEY
        if (!preferencesRepository.setIconPack(normalized)) {
            return Result.failure(IllegalStateException("Could not save icon style"))
        }
        val active = runCatching {
            LauncherAlias.fromKey(preferencesRepository.userSettingsFlow.first().activeLauncherAlias)
        }.getOrDefault(LauncherAlias.DEFAULT)
        if (!active.supportsIconPacks) return Result.success(Unit)
        return switchAlias(active, IconPack.resolve(normalized, detectedIconPack))
    }

    /**
     * Pack whose variant of [alias] is enabled right now in PackageManager, or null when none is
     * (or [alias] is not a disguise type). Can differ from the setting until the user re-applies.
     */
    fun appliedIconPack(alias: LauncherAlias): IconPack? {
        if (!alias.supportsIconPacks) return null
        return IconPack.entries.firstOrNull { pack ->
            runCatching {
                packageManager.getComponentEnabledSetting(
                    ComponentName(packageName, aliasComponentClassName(alias, pack))
                ) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }.getOrDefault(false)
        }
    }

    fun resolveAliasForName(name: String): LauncherAlias {
        val lower = name.lowercase().trim()
        return when {
            lower.contains("calc") -> LauncherAlias.CALCULATOR
            lower.contains("note") || lower.contains("memo") || lower.contains("text") || lower.contains("write") -> LauncherAlias.NOTES
            lower.contains("weather") || lower.contains("cloud") || lower.contains("rain") || lower.contains("forecast") -> LauncherAlias.WEATHER
            lower.contains("fit") || lower.contains("health") || lower.contains("run") || lower.contains("step") || lower.contains("gym") -> LauncherAlias.FITNESS
            lower.contains("file") || lower.contains("doc") || lower.contains("folder") || lower.contains("download") || lower.contains("storage") -> LauncherAlias.FILES
            lower.contains("task") || lower.contains("todo") || lower.contains("list") || lower.contains("check") || lower.contains("plan") -> LauncherAlias.TASKS
            lower.contains("audio") || lower.contains("voice") || lower.contains("record") || lower.contains("mic") -> LauncherAlias.AUDIO
            lower.contains("clock") || lower.contains("timer") || lower.contains("alarm") || lower.contains("stopwatch") -> LauncherAlias.CLOCK
            lower.contains("agenda") || lower.contains("event") -> LauncherAlias.CALENDAR_FLIP
            lower.contains("cal") || lower.contains("date") || lower.contains("sched") -> LauncherAlias.CALENDAR
            lower.contains("emblem") -> LauncherAlias.SHIELD_EMBLEM
            lower.contains("apex") -> LauncherAlias.SHIELD_APEX
            lower.contains("setting") || lower.contains("tool") || lower.contains("util") || lower.contains("config") || lower.contains("system") -> LauncherAlias.SETTINGS
            else -> LauncherAlias.CALCULATOR
        }
    }

    suspend fun applyCustomProfile(name: String, preferredAlias: LauncherAlias? = null): Result<Unit> {
        val targetAlias = preferredAlias ?: resolveAliasForName(name)
        preferencesRepository.setCustomMaskName(name)
        return switchAlias(targetAlias)
    }

    companion object {
        private const val TAG = "IconSwitchManager"
        private const val MAIN_ACTIVITY = "com.example.MainActivity"
        private const val REFRESH_PREFS = "launcher_refresh"
        private const val KEY_PENDING = "pending"
        private const val REFRESH_COMPONENT = "com.example.LauncherRefresh"

        /** Records that the launcher has not been told about the latest icon change yet. */
        fun markLauncherRefreshPending(context: Context) {
            context.getSharedPreferences(REFRESH_PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_PENDING, true).apply()
        }

        /**
         * Android holds back launcher updates for components changed with DONT_KILL_APP while
         * the app runs, so a new disguise icon may not appear. Call when the user has left the
         * app: if a change is pending, flips a hidden, launcher-less alias WITHOUT
         * DONT_KILL_APP, which makes the system announce every pending change now (and end
         * the app's process). Skipped while a capture is running, since that would stop it.
         */
        fun commitPendingLauncherRefresh(context: Context, captureRunning: Boolean): Boolean {
            val prefs = context.getSharedPreferences(REFRESH_PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_PENDING, false) || captureRunning) return false
            prefs.edit().putBoolean(KEY_PENDING, false).commit()
            return try {
                val pm = context.packageManager
                val component = ComponentName(context.packageName, REFRESH_COMPONENT)
                val next = if (pm.getComponentEnabledSetting(component) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                ) {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                }
                Log.i(TAG, "Publishing pending launcher icon change")
                pm.setComponentEnabledSetting(component, next, 0)
                true
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not publish launcher icon change", e)
                false
            }
        }
    }

    private fun disableAllExcept(keepClass: String) {
        for (className in allAliasComponentClassNames()) {
            if (className == keepClass) continue
            runCatching {
                packageManager.setComponentEnabledSetting(
                    ComponentName(packageName, className),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    private fun restoreDefaultAlias() {
        try {
            runCatching {
                packageManager.setComponentEnabledSetting(
                    ComponentName(packageName, MAIN_ACTIVITY),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            runCatching {
                packageManager.setComponentEnabledSetting(
                    ComponentName(packageName, LauncherAlias.DEFAULT.aliasClassName),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            disableAllExcept(LauncherAlias.DEFAULT.aliasClassName)
        } catch (e: Exception) {
            Log.e(TAG, "Catastrophic error restoring default alias", e)
        }
    }

}
