package com.example.ui.screens.onboarding.guide

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R

@Composable
internal fun captureGuideSteps(): List<GuideStep> {
    val app = stringResource(R.string.app_name)
    return buildList {
        add(
            GuideStep(
                caption = stringResource(R.string.guide_capture_camera),
                description = stringResource(R.string.guide_capture_camera_cd)
            ) { number ->
                MockDialog(stringResource(R.string.guide_mock_q_camera, app), icon = Icons.Filled.CameraAlt) {
                    RuntimeChoices(number)
                }
            }
        )
        add(
            GuideStep(
                caption = stringResource(R.string.guide_capture_mic),
                description = stringResource(R.string.guide_capture_mic_cd)
            ) { number ->
                MockDialog(stringResource(R.string.guide_mock_q_mic, app), icon = Icons.Filled.Mic) {
                    RuntimeChoices(number)
                }
            }
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(
                GuideStep(
                    caption = stringResource(R.string.guide_capture_notifications),
                    description = stringResource(R.string.guide_capture_notifications_cd)
                ) { number ->
                    MockDialog(
                        stringResource(R.string.guide_mock_q_notifications, app),
                        icon = Icons.Filled.Notifications
                    ) {
                        MockButton(stringResource(R.string.guide_mock_allow), target = number)
                        MockButton(stringResource(R.string.guide_mock_dont_allow))
                    }
                }
            )
        }
        add(
            GuideStep(
                caption = stringResource(R.string.guide_capture_denied),
                description = stringResource(R.string.guide_capture_denied_cd)
            ) { number ->
                MockHeader(stringResource(R.string.guide_mock_app_info))
                MockRow(app)
                MockRow(stringResource(R.string.guide_mock_notifications), icon = Icons.Filled.Notifications)
                MockRow(
                    stringResource(R.string.guide_mock_permissions),
                    icon = Icons.Filled.Security,
                    target = number
                )
                MockRow(stringResource(R.string.guide_mock_battery), icon = Icons.Filled.BatteryFull)
            }
        )
    }
}

@Composable
private fun RuntimeChoices(target: Int) {
    MockButton(stringResource(R.string.guide_mock_while_using), target = target)
    MockButton(stringResource(R.string.guide_mock_only_once))
    MockButton(stringResource(R.string.guide_mock_dont_allow))
}
