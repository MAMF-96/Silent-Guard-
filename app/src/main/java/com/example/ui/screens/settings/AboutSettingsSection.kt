package com.example.ui.screens.settings

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.Surface
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.screens.onboarding.guide.PermissionGuideScreen
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import com.example.ui.components.PinGateRequest
import com.example.ui.components.RealPinConfirmDialog
import androidx.compose.material.icons.filled.SystemUpdate
import com.example.R
import com.example.permissions.PermissionManager

/** About, permissions shortcut and "Run setup again". */
@Composable
internal fun AboutSettingsSection(onRunSetupAgain: () -> Unit) {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }

    val isDecoy by com.example.security.AppSecurityManager.isDecoyMode.collectAsState()
    val screenshotsAllowed by com.example.security.ScreenshotPolicy.allowed.collectAsState()
    var versionTaps by remember { mutableIntStateOf(0) }
    val screenshotOptionShown by com.example.security.ScreenshotPolicy.optionVisible.collectAsState()
    var pinGate by remember { mutableStateOf<PinGateRequest?>(null) }
    val gateTitle = stringResource(R.string.settings_screenshots_pin_title)
    val gateDesc = stringResource(R.string.settings_screenshots_pin_desc)
    fun onVersionTapped() {
        if (isDecoy) return
        versionTaps++
        if (versionTaps < 7) return
        versionTaps = 0
        // 7 taps toggle the section: hiding needs no PIN, showing does (if a PIN is set).
        if (screenshotOptionShown) {
            com.example.security.ScreenshotPolicy.setOptionVisible(context, false)
        } else if (com.example.security.AppSecurityManager.hasPinConfigured(context)) {
            pinGate = PinGateRequest(gateTitle, gateDesc) {
                com.example.security.ScreenshotPolicy.setOptionVisible(context, true)
            }
        } else {
            com.example.security.ScreenshotPolicy.setOptionVisible(context, true)
        }
    }
    pinGate?.let { request -> RealPinConfirmDialog(request = request, onDismiss = { pinGate = null }) }

    var showGuide by rememberSaveable { mutableStateOf(false) }
    if (showGuide) {
        Dialog(
            onDismissRequest = { showGuide = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                PermissionGuideScreen(onClose = { showGuide = false })
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsGroupHeader(Icons.Filled.RestartAlt, stringResource(R.string.settings_setup_header))
        SettingsCard {
            HelpText(stringResource(R.string.settings_setup_desc))
            SettingsActionButton(
                text = stringResource(R.string.settings_setup_again),
                icon = Icons.Filled.RestartAlt,
                onClick = onRunSetupAgain,
                modifier = Modifier.fillMaxWidth(),
                testTag = "run_setup_again_button"
            )
        }

        SettingsGroupHeader(Icons.Filled.Security, stringResource(R.string.settings_permissions_header))
        SettingsCard {
            HelpText(stringResource(R.string.settings_permissions_desc))
            SettingsActionButton(
                text = stringResource(R.string.settings_guide_open),
                icon = Icons.AutoMirrored.Filled.MenuBook,
                onClick = { showGuide = true },
                modifier = Modifier.fillMaxWidth(),
                testTag = "open_permission_guide_button"
            )
            HelpText(stringResource(R.string.settings_guide_desc))
            SettingsActionButton(
                text = stringResource(R.string.settings_permissions_open),
                onClick = {
                    try {
                        PermissionManager.openAppSettings(context)
                    } catch (e: RuntimeException) {
                        Log.w("AboutSettings", "Could not open app settings", e)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "open_system_settings_button"
            )
        }

        if (!isDecoy) {
            SettingsGroupHeader(Icons.Filled.SystemUpdate, stringResource(R.string.update_header))
            SettingsCard(modifier = Modifier.testTag("updates_card")) {
                com.example.update.UpdatesPanel { title, description, checked, onChange ->
                    SettingSwitchRow(
                        title = title,
                        description = description,
                        checked = checked,
                        onCheckedChange = onChange,
                        testTag = "update_auto_switch"
                    )
                }
            }
        }

        SettingsGroupHeader(Icons.Filled.Info, stringResource(R.string.settings_about_header))
        SettingsCard(modifier = Modifier.testTag("about_info_section")) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            HelpText(stringResource(R.string.settings_about_tagline))
            if (versionName.isNotBlank()) {
                Text(
                    stringResource(R.string.settings_about_version, versionName),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onVersionTapped() }
                        )
                        .testTag("about_version")
                )
            }
            Text(
                stringResource(R.string.settings_about_developer),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("developed_by_mamf")
            )
            HelpText(stringResource(R.string.settings_about_privacy))
        }

        if (screenshotOptionShown && !isDecoy) {
            SettingsGroupHeader(Icons.Filled.Screenshot, stringResource(R.string.settings_screenshots_header))
            SettingsCard(modifier = Modifier.testTag("screenshots_card")) {
                SettingSwitchRow(
                    title = stringResource(R.string.settings_screenshots_title),
                    description = stringResource(R.string.settings_screenshots_desc),
                    checked = screenshotsAllowed,
                    onCheckedChange = { com.example.security.ScreenshotPolicy.setAllowed(context, it) },
                    testTag = "allow_screenshots_switch"
                )
            }
        }
    }
}
