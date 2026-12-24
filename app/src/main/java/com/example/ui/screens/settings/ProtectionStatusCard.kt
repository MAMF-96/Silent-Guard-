package com.example.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.permissions.PermissionManager
import com.example.trigger.BackgroundTriggerSetup
import com.example.trigger.ProtectionState
import com.example.trigger.ProtectionStatus
import com.example.ui.theme.semantic

/** Fix action attached to a problem row. */
private enum class FixAction { ACCESSIBILITY_CONSENT, ACCESSIBILITY_SETTINGS, PERMISSIONS, NOTIFICATIONS, BATTERY, RESTART_SERVICE }

private data class StatusIssue(val text: String, val fix: FixAction?, val blocking: Boolean)

/** Problems that make the trigger silently do nothing (localised from [ProtectionState] flags). */
internal fun ProtectionState.hasBlockingProblem(): Boolean = triggerEnabled && problems.isNotEmpty()

/**
 * Shows [ProtectionStatus.state] problems and warnings with a fix button for each.
 * [onRequestAccessibilityConsent] must show the prominent disclosure, never open settings directly.
 */
@Composable
internal fun ProtectionStatusCard(
    state: ProtectionState,
    onRequestAccessibilityConsent: () -> Unit,
    onRequestBatteryExplanation: () -> Unit,
    onRestartService: () -> Unit
) {
    val context = LocalContext.current
    var permissionsDenied by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionsDenied = result.values.any { !it }
        ProtectionStatus.refresh(context)
    }

    val issues = buildList<StatusIssue> {
        if (!state.triggerEnabled) return@buildList
        if (!state.accessibilityEnabled) {
            add(StatusIssue(stringResource(R.string.settings_status_a11y_off), FixAction.ACCESSIBILITY_CONSENT, true))
        } else if (!state.accessibilityBound) {
            add(StatusIssue(stringResource(R.string.settings_status_a11y_not_running), FixAction.ACCESSIBILITY_SETTINGS, true))
        }
        if (state.shakeEnabled && !state.shakeServiceRunning) {
            add(StatusIssue(stringResource(R.string.settings_status_shake_not_running), FixAction.RESTART_SERVICE, true))
        }
        if (!state.cameraPermission) add(StatusIssue(stringResource(R.string.settings_status_camera_missing), FixAction.PERMISSIONS, true))
        if (!state.micPermission) add(StatusIssue(stringResource(R.string.settings_status_mic_missing), FixAction.PERMISSIONS, true))
        if (!state.notificationsEnabled) {
            add(StatusIssue(stringResource(R.string.settings_status_notifications_off), FixAction.NOTIFICATIONS, true))
        }
        if (!state.batteryOptimizationIgnored) {
            add(StatusIssue(stringResource(R.string.settings_status_battery), FixAction.BATTERY, false))
        }
        state.lastFailure?.let { add(StatusIssue(stringResource(R.string.settings_status_last_failure, it), null, false)) }
    }
    val blocking = issues.any { it.blocking }

    SettingsCard(
        borderColor = when {
            !state.triggerEnabled -> null
            blocking -> MaterialTheme.semantic.warning
            else -> MaterialTheme.semantic.success
        },
        modifier = Modifier.testTag("background_trigger_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
        ) {
            Icon(
                if (!blocking && state.triggerEnabled) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = when {
                    !state.triggerEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    blocking -> MaterialTheme.semantic.warning
                    else -> MaterialTheme.semantic.success
                },
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        when {
                            !state.triggerEnabled -> R.string.settings_status_off_title
                            blocking -> R.string.settings_status_problem_title
                            else -> R.string.settings_status_ok_title
                        }
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                HelpText(
                    stringResource(
                        when {
                            !state.triggerEnabled -> R.string.settings_status_off_desc
                            blocking -> R.string.settings_status_problem_desc
                            else -> R.string.settings_status_ok_desc
                        }
                    )
                )
            }
        }

        issues.forEach { issue ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = if (issue.blocking) MaterialTheme.semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (issue.blocking) {
                            stringResource(R.string.settings_status_problem_prefix, issue.text)
                        } else {
                            stringResource(R.string.settings_status_warning_prefix, issue.text)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
                val fix = issue.fix ?: return@Column
                val label = when (fix) {
                    FixAction.ACCESSIBILITY_CONSENT -> stringResource(R.string.settings_fix_a11y)
                    FixAction.ACCESSIBILITY_SETTINGS -> stringResource(R.string.settings_fix_a11y_settings)
                    FixAction.PERMISSIONS -> if (permissionsDenied) {
                        stringResource(R.string.settings_fix_open_app_settings)
                    } else {
                        stringResource(R.string.settings_fix_permissions)
                    }
                    FixAction.NOTIFICATIONS -> stringResource(R.string.settings_fix_notifications)
                    FixAction.BATTERY -> stringResource(R.string.settings_fix_battery)
                    FixAction.RESTART_SERVICE -> stringResource(R.string.settings_fix_restart)
                }
                SettingsActionButton(
                    text = label,
                    testTag = "fix_${fix.name.lowercase()}",
                    onClick = {
                        when (fix) {
                            FixAction.ACCESSIBILITY_CONSENT -> onRequestAccessibilityConsent()
                            FixAction.ACCESSIBILITY_SETTINGS -> BackgroundTriggerSetup.openAccessibilitySettings(context)
                            FixAction.PERMISSIONS -> if (permissionsDenied) {
                                safeOpenAppSettings(context)
                            } else {
                                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                            }
                            FixAction.NOTIFICATIONS -> openNotificationSettings(context) { perm ->
                                permissionLauncher.launch(arrayOf(perm))
                            }
                            FixAction.BATTERY -> onRequestBatteryExplanation()
                            FixAction.RESTART_SERVICE -> onRestartService()
                        }
                    }
                )
            }
        }
    }
}

private fun safeOpenAppSettings(context: Context) {
    try {
        PermissionManager.openAppSettings(context)
    } catch (e: RuntimeException) {
        Log.w("ProtectionStatusCard", "Could not open app settings", e)
    }
}

/** API 33+: ask for POST_NOTIFICATIONS first; otherwise (or as fallback) open the app's notification settings. */
private fun openNotificationSettings(context: Context, requestPermission: (String) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !PermissionManager.hasNotificationPermission(context)
    ) {
        requestPermission(Manifest.permission.POST_NOTIFICATIONS)
        return
    }
    try {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: RuntimeException) {
        safeOpenAppSettings(context)
    }
}
