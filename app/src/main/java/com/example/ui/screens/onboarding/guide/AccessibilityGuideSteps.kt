package com.example.ui.screens.onboarding.guide

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R

/** Android 13 restricted-settings flow for a sideloaded APK on One UI. */
@Composable
internal fun accessibilityGuideSteps(): List<GuideStep> {
    val app = stringResource(R.string.app_name)
    val service = stringResource(R.string.accessibility_service_label)
    return listOf(
        GuideStep(
            caption = stringResource(R.string.guide_acc_open),
            description = stringResource(R.string.guide_acc_open_cd),
            section = stringResource(R.string.guide_acc_part_a)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_accessibility))
            MockRow(stringResource(R.string.guide_mock_vision))
            MockRow(stringResource(R.string.guide_mock_hearing))
            MockRow(stringResource(R.string.guide_mock_installed_apps), target = number)
        },
        GuideStep(
            caption = stringResource(R.string.guide_acc_list, service),
            description = stringResource(R.string.guide_acc_list_cd)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_installed_apps))
            MockRow(
                service,
                subtitle = stringResource(R.string.guide_mock_off),
                icon = Icons.Filled.Security,
                target = number
            )
        },
        GuideStep(
            caption = stringResource(R.string.guide_acc_blocked),
            description = stringResource(R.string.guide_acc_blocked_cd)
        ) { number ->
            MockHeader(service)
            MockRow(stringResource(R.string.guide_mock_off)) { MockSwitch(checked = false) }
            MockDialog(
                title = stringResource(R.string.guide_mock_restricted_title),
                body = stringResource(R.string.guide_mock_restricted_body)
            ) {
                MockButton(stringResource(R.string.guide_mock_ok), target = number)
            }
        },
        GuideStep(
            caption = stringResource(R.string.guide_acc_menu),
            description = stringResource(R.string.guide_acc_menu_cd),
            section = stringResource(R.string.guide_acc_part_b)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_app_info)) {
                MockIconButton(Icons.Filled.MoreVert, target = number)
            }
            MockRow(app)
            MockRow(stringResource(R.string.guide_mock_permissions))
            MockRow(stringResource(R.string.guide_mock_storage))
        },
        GuideStep(
            caption = stringResource(R.string.guide_acc_allow_restricted),
            description = stringResource(R.string.guide_acc_allow_restricted_cd)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_app_info)) {
                MockIconButton(Icons.Filled.MoreVert)
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                MockButton(stringResource(R.string.guide_mock_allow_restricted), target = number)
            }
            MockRow(app)
            MockRow(stringResource(R.string.guide_mock_permissions))
        },
        GuideStep(
            caption = stringResource(R.string.guide_acc_confirm),
            description = stringResource(R.string.guide_acc_confirm_cd)
        ) { number ->
            MockDialog(
                title = stringResource(R.string.guide_mock_verify),
                body = stringResource(R.string.guide_mock_verify_body)
            ) {
                MockIconButton(Icons.Filled.Fingerprint, target = number)
                MockButton(stringResource(R.string.guide_mock_use_pin))
            }
        },
        GuideStep(
            caption = stringResource(R.string.guide_acc_enable, service),
            description = stringResource(R.string.guide_acc_enable_cd),
            section = stringResource(R.string.guide_acc_part_c)
        ) { number ->
            MockHeader(service)
            MockRow(stringResource(R.string.guide_mock_off), target = number) { MockSwitch(checked = false) }
        },
        GuideStep(
            caption = stringResource(R.string.guide_acc_full_control),
            description = stringResource(R.string.guide_acc_full_control_cd)
        ) { number ->
            MockHeader(service)
            MockDialog(
                title = stringResource(R.string.guide_mock_full_control, service),
                icon = Icons.Filled.Security
            ) {
                MockButtonPair(
                    start = stringResource(R.string.guide_mock_deny),
                    end = stringResource(R.string.guide_mock_allow),
                    target = number
                )
            }
        }
    )
}
