package com.example.ui.screens.settings

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.AppSecurityManager
import com.example.stealth.CustomShortcutManager
import com.example.stealth.IconPack
import com.example.stealth.LauncherAlias
import com.example.ui.theme.semantic
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Disguise & stealth: calculator facade, launcher name/icon profiles. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DisguiseSettingsSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsState()
    val pinConfigured by AppSecurityManager.pinConfiguredState.collectAsState()
    val currentAlias = LauncherAlias.fromKey(settings.activeLauncherAlias)
    val detectedPack = remember { viewModel.detectedIconPack }
    val effectivePack = IconPack.resolve(settings.iconPack, detectedPack)
    // The pack whose launcher icon is really enabled (an older disguise keeps its style until re-applied).
    var appliedPack by remember { mutableStateOf<IconPack?>(null) }
    LaunchedEffect(settings.activeLauncherAlias, settings.iconPack) {
        appliedPack = withContext(Dispatchers.IO) { viewModel.appliedIconPack(currentAlias) }
    }

    var customName by remember(settings.customMaskName) { mutableStateOf(settings.customMaskName) }
    var selectedBaseAlias by remember(settings.activeLauncherAlias) { mutableStateOf(currentAlias) }
    var customImage by remember { mutableStateOf<Bitmap?>(null) }
    var showAppsPicker by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>?>(null) }

    LaunchedEffect(settings.customIconPath) {
        customImage = if (settings.customIconPath.isNotBlank()) {
            withContext(Dispatchers.IO) { CustomShortcutManager.loadCustomIconFromDisk(settings.customIconPath) }
        } else null
    }
    LaunchedEffect(showAppsPicker) {
        if (showAppsPicker && installedApps == null) {
            installedApps = withContext(Dispatchers.IO) { loadInstalledApps(context) }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            CustomShortcutManager.decodeUriToBitmap(context, uri, 512)?.let { decoded ->
                customImage = decoded
                viewModel.setCustomIconBitmap(context, decoded)
            }
        }
    }

    if (showAppsPicker) {
        InstalledAppsPickerModal(
            apps = installedApps,
            onDismiss = { showAppsPicker = false },
            onAppSelected = { app ->
                customName = app.name
                val bmp = drawableToBitmap(app.icon)
                customImage = bmp
                val resolved = viewModel.resolveAliasForName(app.name)
                selectedBaseAlias = resolved
                viewModel.setCustomIconBitmap(context, bmp)
                viewModel.applyCustomProfile(app.name, resolved)
                showAppsPicker = false
            }
        )
    }

    val hasPin = settings.pinCodeHash.isNotBlank() || pinConfigured || AppSecurityManager.hasPinConfigured(context)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsGroupHeader(Icons.Filled.Apps, stringResource(R.string.settings_calculator_header))
        SettingsCard(modifier = Modifier.testTag("calculator_disguise_card")) {
            SettingSwitchRow(
                title = stringResource(R.string.settings_calculator_title),
                description = stringResource(R.string.settings_calculator_desc),
                checked = settings.calculatorDisguiseEnabled && hasPin,
                enabled = hasPin,
                onCheckedChange = { viewModel.toggleCalculatorDisguise(it) },
                testTag = "calculator_disguise_launch_switch"
            )
            if (!hasPin) {
                NoticeBox(text = stringResource(R.string.settings_calculator_need_pin), accent = MaterialTheme.semantic.warning)
            }
        }

        SettingsGroupHeader(Icons.Filled.Widgets, stringResource(R.string.settings_active_disguise_header))
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val image = customImage
                if (image != null && !image.isRecycled) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    SafeAliasIcon(currentAlias, Modifier.size(52.dp), appliedPack ?: effectivePack)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        settings.customMaskName.ifBlank { aliasLabel(currentAlias) },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    HelpText(
                        stringResource(
                            if (settings.customIconPath.isNotBlank()) R.string.settings_disguise_custom_active
                            else R.string.settings_disguise_active
                        )
                    )
                }
            }
        }

        SettingsGroupHeader(Icons.Filled.Palette, stringResource(R.string.settings_icon_style_header))
        IconStyleCard(
            preference = settings.iconPack,
            detected = detectedPack,
            onSelect = { viewModel.setIconPack(it) }
        )

        SettingsGroupHeader(Icons.Filled.Tune, stringResource(R.string.settings_custom_profile_header))
        SettingsCard {
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                label = { Text(stringResource(R.string.settings_custom_name_label)) },
                placeholder = { Text(stringResource(R.string.settings_custom_name_placeholder)) },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("custom_profile_name_input")
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    R.string.settings_preset_calculator,
                    R.string.settings_preset_notes,
                    R.string.settings_preset_health,
                    R.string.settings_preset_voice_memo,
                    R.string.settings_preset_files,
                    R.string.settings_preset_weather,
                    R.string.settings_preset_clock
                ).forEach { res ->
                    val preset = stringResource(res)
                    ChoiceChip(
                        label = preset,
                        selected = customName == preset,
                        onClick = {
                            customName = preset
                            val resolved = viewModel.resolveAliasForName(preset)
                            selectedBaseAlias = resolved
                            viewModel.applyCustomProfile(preset, resolved)
                        }
                    )
                }
            }

            SettingLabel(stringResource(R.string.settings_base_icon_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LauncherAlias.entries.filter { it != LauncherAlias.DEFAULT }.forEach { alias ->
                    val label = aliasLabel(alias)
                    val selected = selectedBaseAlias == alias
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .selectable(selected = selected, role = Role.RadioButton) {
                                selectedBaseAlias = alias
                                if (customName.isBlank()) customName = label
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("select_base_alias_${alias.aliasName.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SafeAliasIcon(alias, Modifier.size(28.dp), effectivePack)
                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }

            SettingLabel(stringResource(R.string.settings_custom_icon_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsActionButton(
                    text = stringResource(R.string.settings_icon_from_apps),
                    icon = Icons.Filled.Apps,
                    onClick = { showAppsPicker = true },
                    testTag = "pick_from_installed_apps_button"
                )
                SettingsActionButton(
                    text = stringResource(R.string.settings_icon_from_files),
                    icon = Icons.Filled.FolderOpen,
                    onClick = { imagePicker.launch("image/*") },
                    testTag = "pick_from_file_manager_button"
                )
                if (customImage != null || settings.customIconPath.isNotBlank()) {
                    SettingsActionButton(
                        text = stringResource(R.string.settings_icon_reset),
                        icon = Icons.Filled.Refresh,
                        onClick = {
                            customImage = null
                            viewModel.clearCustomIcon()
                        },
                        testTag = "reset_custom_icon_button"
                    )
                }
            }

            val fallbackName = aliasLabel(selectedBaseAlias)
            Button(
                onClick = { viewModel.applyCustomProfile(customName.trim().ifBlank { fallbackName }, selectedBaseAlias) },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("apply_custom_profile_btn")
            ) {
                Text(stringResource(R.string.settings_apply_profile))
            }
        }

        SettingsGroupHeader(Icons.Filled.Widgets, stringResource(R.string.settings_profiles_header))
        HelpText(stringResource(R.string.settings_profiles_desc))
        Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LauncherAlias.entries.forEach { alias ->
                AliasProfileRow(
                    alias = alias,
                    pack = effectivePack,
                    isActive = alias == currentAlias,
                    onSelect = { viewModel.switchLauncherAlias(alias) }
                )
            }
        }
    }
}

@Composable
private fun AliasProfileRow(alias: LauncherAlias, pack: IconPack, isActive: Boolean, onSelect: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) scheme.primary.copy(alpha = 0.08f) else scheme.surfaceVariant)
            .border(1.dp, if (isActive) scheme.primary else scheme.outline, RoundedCornerShape(12.dp))
            .selectable(selected = isActive, role = Role.RadioButton, onClick = onSelect)
            .padding(12.dp)
            .testTag("launcher_alias_${alias.aliasName.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SafeAliasIcon(alias, Modifier.size(44.dp), pack)
        Column(modifier = Modifier.weight(1f)) {
            Text(aliasLabel(alias), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (isActive) HelpText(stringResource(R.string.settings_profile_current))
        }
        RadioButton(selected = isActive, onClick = null)
    }
}
