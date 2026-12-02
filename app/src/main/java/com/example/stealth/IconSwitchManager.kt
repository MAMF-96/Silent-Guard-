package com.example.stealth

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.example.data.datastore.PreferencesRepository

class IconSwitchManager(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository
) {
    private val packageManager: PackageManager = context.packageManager
    private val packageName: String = context.packageName

    /**
     * Atomically enables the requested launcher alias while disabling all others via PackageManager.
     * Enforces that exactly one launcher activity-alias remains active in the app drawer.
     */
    suspend fun switchAlias(targetAlias: LauncherAlias): Result<Unit> {
        return try {
            // 1. Ensure target activity MainActivity is always enabled
            val mainActivityComponent = ComponentName(packageName, "com.example.MainActivity")
            packageManager.setComponentEnabledSetting(
                mainActivityComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            // 2. Enable target alias
            val targetComponent = ComponentName(packageName, targetAlias.aliasClassName)
            packageManager.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            // 3. Disable all other aliases so there are NEVER duplicate icons in the app drawer
            for (alias in LauncherAlias.entries) {
                if (alias != targetAlias) {
                    runCatching {
                        val otherComponent = ComponentName(packageName, alias.aliasClassName)
                        packageManager.setComponentEnabledSetting(
                            otherComponent,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }
            }

            // Persist new selection
            preferencesRepository.setActiveLauncherAlias(targetAlias.aliasName)
            Log.i(TAG, "Successfully activated launcher alias: ${targetAlias.aliasName} (${targetAlias.aliasClassName})")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to switch launcher alias to ${targetAlias.aliasName}", e)
            restoreDefaultAlias()
            Result.failure(e)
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

    fun getCurrentlyEnabledAlias(): LauncherAlias {
        return try {
            for (alias in LauncherAlias.entries) {
                try {
                    val component = ComponentName(packageName, alias.aliasClassName)
                    val state = packageManager.getComponentEnabledSetting(component)
                    if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                        return alias
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Safe check: skipped alias ${alias.aliasName}: ${e.message}")
                }
            }
            LauncherAlias.DEFAULT
        } catch (e: Exception) {
            Log.e(TAG, "Safe check: fallback to DEFAULT alias", e)
            LauncherAlias.DEFAULT
        }
    }

    private fun restoreDefaultAlias() {
        try {
            val mainActivityComponent = ComponentName(packageName, "com.example.MainActivity")
            runCatching {
                packageManager.setComponentEnabledSetting(
                    mainActivityComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            val defaultComponent = ComponentName(packageName, LauncherAlias.DEFAULT.aliasClassName)
            runCatching {
                packageManager.setComponentEnabledSetting(
                    defaultComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            for (alias in LauncherAlias.entries) {
                if (alias != LauncherAlias.DEFAULT) {
                    runCatching {
                        val otherComponent = ComponentName(packageName, alias.aliasClassName)
                        packageManager.setComponentEnabledSetting(
                            otherComponent,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Catastrophic error restoring default alias", e)
        }
    }

    companion object {
        private const val TAG = "IconSwitchManager"
    }
}
