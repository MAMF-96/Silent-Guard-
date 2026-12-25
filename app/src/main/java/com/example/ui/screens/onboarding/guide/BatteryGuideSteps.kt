package com.example.ui.screens.onboarding.guide

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R

@Composable
internal fun batteryGuideSteps(): List<GuideStep> {
    val app = stringResource(R.string.app_name)
    return listOf(
        GuideStep(
            caption = stringResource(R.string.guide_battery_prompt),
            description = stringResource(R.string.guide_battery_prompt_cd)
        ) { number ->
            MockDialog(
                title = stringResource(R.string.guide_mock_background_title),
                body = stringResource(R.string.guide_mock_background_body, app),
                icon = Icons.Filled.BatteryFull
            ) {
                MockButtonPair(
                    start = stringResource(R.string.guide_mock_deny),
                    end = stringResource(R.string.guide_mock_allow),
                    target = number
                )
            }
        },
        GuideStep(
            caption = stringResource(R.string.guide_battery_app_info),
            description = stringResource(R.string.guide_battery_app_info_cd)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_app_info))
            MockRow(app)
            MockRow(stringResource(R.string.guide_mock_notifications), icon = Icons.Filled.Notifications)
            MockRow(stringResource(R.string.guide_mock_permissions), icon = Icons.Filled.Security)
            MockRow(
                stringResource(R.string.guide_mock_battery),
                icon = Icons.Filled.BatteryFull,
                target = number
            )
        },
        GuideStep(
            caption = stringResource(R.string.guide_battery_unrestricted),
            description = stringResource(R.string.guide_battery_unrestricted_cd)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_battery))
            MockRow(stringResource(R.string.guide_mock_unrestricted), target = number) { MockRadio(true) }
            MockRow(stringResource(R.string.guide_mock_optimised)) { MockRadio(false) }
            MockRow(stringResource(R.string.guide_mock_restricted)) { MockRadio(false) }
        },
        GuideStep(
            caption = stringResource(R.string.guide_battery_care),
            description = stringResource(R.string.guide_battery_care_cd)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_battery))
            MockRow(stringResource(R.string.guide_mock_power_saving)) { MockSwitch(checked = false) }
            MockRow(stringResource(R.string.guide_mock_background_limits), target = number)
        },
        GuideStep(
            caption = stringResource(R.string.guide_battery_never_sleeping),
            description = stringResource(R.string.guide_battery_never_sleeping_cd)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_background_limits))
            MockRow(stringResource(R.string.guide_mock_sleeping))
            MockRow(stringResource(R.string.guide_mock_deep_sleeping))
            MockRow(stringResource(R.string.guide_mock_never_sleeping), target = number)
        },
        GuideStep(
            caption = stringResource(R.string.guide_battery_add),
            description = stringResource(R.string.guide_battery_add_cd)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_never_sleeping)) {
                MockIconButton(Icons.Filled.Add, target = number)
            }
            MockRow(app, icon = Icons.Filled.Security)
            MockButton(stringResource(R.string.guide_mock_add))
        }
    )
}

@Composable
private fun MockRadio(selected: Boolean) {
    Icon(
        imageVector = if (selected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
        contentDescription = null,
        tint = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    )
}
