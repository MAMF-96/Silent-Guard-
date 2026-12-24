package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.datastore.CleanupPolicy
import com.example.ui.viewmodel.SettingsViewModel

/** Storage quota and what happens when it is full. Read-only outside a real-PIN session. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageSettingsSection(viewModel: SettingsViewModel) {
    val settings by viewModel.userSettings.collectAsState()
    val readOnly by viewModel.protectedSettingsReadOnly.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsGroupHeader(Icons.Filled.Storage, stringResource(R.string.settings_storage_header))
        SettingsCard {
            if (readOnly) ReadOnlyNote()
            SettingLabel(stringResource(R.string.settings_vault_quota))
            HelpText(stringResource(R.string.settings_vault_quota_help))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(
                    500L to stringResource(R.string.settings_quota_mb, 500),
                    1024L to stringResource(R.string.settings_quota_gb, 1),
                    2048L to stringResource(R.string.settings_quota_gb, 2),
                    5120L to stringResource(R.string.settings_quota_gb, 5),
                    -1L to stringResource(R.string.settings_quota_unlimited)
                ).forEach { (mb, label) ->
                    ChoiceChip(
                        label = label,
                        selected = settings.storageLimitMb == mb,
                        onClick = { viewModel.updateStorageLimitMb(mb) },
                        enabled = !readOnly,
                        testTag = "storage_quota_$mb"
                    )
                }
            }

            SettingLabel(stringResource(R.string.settings_cleanup_policy))
            RadioOptionRow(
                title = stringResource(R.string.settings_cleanup_auto_title),
                description = stringResource(R.string.settings_cleanup_auto_desc),
                selected = settings.cleanupPolicy == CleanupPolicy.AUTO_DELETE_OLDEST,
                onClick = { viewModel.updateCleanupPolicy(CleanupPolicy.AUTO_DELETE_OLDEST) },
                enabled = !readOnly,
                testTag = "cleanup_auto_delete"
            )
            RadioOptionRow(
                title = stringResource(R.string.settings_cleanup_stop_title),
                description = stringResource(R.string.settings_cleanup_stop_desc),
                selected = settings.cleanupPolicy == CleanupPolicy.STOP_RECORDING,
                onClick = { viewModel.updateCleanupPolicy(CleanupPolicy.STOP_RECORDING) },
                enabled = !readOnly,
                testTag = "cleanup_stop_recording"
            )
        }
    }
}
