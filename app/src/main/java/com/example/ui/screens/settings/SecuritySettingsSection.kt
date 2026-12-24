package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.AppSecurityManager
import com.example.security.VerifiedPin
import com.example.ui.theme.semantic
import com.example.ui.viewmodel.SettingsViewModel

/**
 * App lock, PIN, biometrics and lock scope. Never composed in a decoy session (see SettingsScreen).
 * Success / failure comes back from the ViewModel as a snackbar; nothing is claimed before that.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SecuritySettingsSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val pinConfigured by AppSecurityManager.pinConfiguredState.collectAsState()
    val isBiometricAvailable by AppSecurityManager.isBiometricAvailable.collectAsState()
    val biometricStatus by AppSecurityManager.biometricStatusMessage.collectAsState()

    val hasRealPin = settings.pinCodeHash.isNotBlank() || pinConfigured || AppSecurityManager.hasPinConfigured(context)
    val gate = rememberPinGate(hasRealPin)

    var editingPin by remember { mutableStateOf(false) }
    var verifiedForEdit by remember { mutableStateOf<VerifiedPin>(VerifiedPin.NotRequired) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsGroupHeader(Icons.Filled.Lock, stringResource(R.string.settings_security_header))
        SettingsCard {
            val disableTitle = stringResource(R.string.settings_gate_disable_lock_title)
            val disableDesc = stringResource(R.string.settings_gate_disable_lock_desc)
            SettingSwitchRow(
                title = stringResource(R.string.settings_app_lock_title),
                description = stringResource(R.string.settings_app_lock_desc),
                checked = settings.appLockEnabled,
                onCheckedChange = { turningOn ->
                    if (turningOn) {
                        viewModel.setAppLockEnabled(true)
                    } else {
                        // Turning off removes the PIN: needs the current real PIN.
                        gate.require(disableTitle, disableDesc) { pin -> viewModel.setAppLockEnabled(false, pin) }
                    }
                },
                testTag = "app_lock_switch"
            )

            // PIN status + actions
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = null,
                    tint = if (hasRealPin) MaterialTheme.semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(if (hasRealPin) R.string.settings_pin_active else R.string.settings_pin_none),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    HelpText(
                        if (hasRealPin) {
                            stringResource(R.string.settings_pin_active_desc)
                        } else {
                            stringResource(R.string.settings_pin_none_desc, AppSecurityManager.MIN_PIN_LENGTH, AppSecurityManager.MAX_PIN_LENGTH)
                        }
                    )
                }
            }

            if (!editingPin) {
                val changeTitle = stringResource(R.string.settings_gate_change_pin_title)
                val changeDesc = stringResource(R.string.settings_gate_change_pin_desc)
                val removeTitle = stringResource(R.string.settings_gate_remove_pin_title)
                val removeDesc = stringResource(R.string.settings_gate_remove_pin_desc)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasRealPin) {
                        SettingsActionButton(
                            text = stringResource(R.string.settings_pin_change),
                            testTag = "change_pin_button",
                            onClick = {
                                gate.require(changeTitle, changeDesc) { pin ->
                                    verifiedForEdit = pin
                                    editingPin = true
                                }
                            }
                        )
                        SettingsActionButton(
                            text = stringResource(R.string.settings_pin_remove),
                            testTag = "remove_pin_button",
                            onClick = { gate.require(removeTitle, removeDesc) { pin -> viewModel.removePinCode(pin) } }
                        )
                    } else {
                        SettingsActionButton(
                            text = stringResource(R.string.settings_pin_set),
                            testTag = "set_pin_button",
                            onClick = {
                                verifiedForEdit = VerifiedPin.NotRequired
                                editingPin = true
                            }
                        )
                    }
                }
            } else {
                PinEntryForm(
                    title = stringResource(R.string.settings_pin_enter_new, AppSecurityManager.MIN_PIN_LENGTH, AppSecurityManager.MAX_PIN_LENGTH),
                    requireConfirm = true,
                    saveLabel = stringResource(R.string.settings_pin_save),
                    onCancel = {
                        editingPin = false
                        verifiedForEdit = VerifiedPin.NotRequired
                    },
                    onSave = { newPin ->
                        viewModel.setPinCode(newPin, verifiedForEdit)
                        verifiedForEdit = VerifiedPin.NotRequired
                        editingPin = false
                    },
                    testTagPrefix = "new_pin"
                )
            }
        }

        SettingsGroupHeader(Icons.Filled.Fingerprint, stringResource(R.string.settings_biometric_header))
        SettingsCard {
            val bioTitle = stringResource(R.string.settings_gate_biometric_title)
            val bioDesc = stringResource(R.string.settings_gate_biometric_desc)
            SettingSwitchRow(
                title = stringResource(R.string.settings_biometric_title),
                description = biometricStatus,
                checked = settings.biometricUnlockEnabled,
                leadingIcon = Icons.Filled.Fingerprint,
                onCheckedChange = { enable ->
                    if (enable) {
                        gate.require(bioTitle, bioDesc) { pin ->
                            viewModel.setBiometricUnlockEnabled(true, pin, context.findActivity())
                        }
                    } else {
                        viewModel.setBiometricUnlockEnabled(false)
                    }
                },
                testTag = "biometric_switch"
            )
            NoticeBox(text = stringResource(R.string.settings_biometric_warning), accent = MaterialTheme.semantic.warning)
            if (!isBiometricAvailable) {
                SettingsActionButton(
                    text = stringResource(R.string.settings_biometric_enroll),
                    onClick = { AppSecurityManager.openBiometricEnrollment(context) },
                    testTag = "enroll_biometrics_button"
                )
            }
        }

        SettingsGroupHeader(Icons.Filled.Lock, stringResource(R.string.settings_lock_scope_header))
        SettingsCard {
            val scopeTitle = stringResource(R.string.settings_gate_scope_title)
            val scopeDesc = stringResource(R.string.settings_gate_scope_desc)
            SettingSwitchRow(
                title = stringResource(R.string.settings_vault_only_title),
                description = stringResource(
                    if (settings.lockVaultOnly) R.string.settings_vault_only_on else R.string.settings_vault_only_off
                ),
                checked = settings.lockVaultOnly,
                onCheckedChange = { vaultOnly ->
                    gate.require(scopeTitle, scopeDesc) { pin -> viewModel.setLockVaultOnly(vaultOnly, pin) }
                },
                testTag = "lock_vault_only_switch"
            )
        }
    }
}

/** Unwraps ContextWrapper chains to the hosting Activity (needed for BiometricPrompt). */
internal fun android.content.Context.findActivity(): android.app.Activity? {
    var current: android.content.Context? = this
    while (current is android.content.ContextWrapper) {
        if (current is android.app.Activity) return current
        current = current.baseContext
    }
    return null
}
