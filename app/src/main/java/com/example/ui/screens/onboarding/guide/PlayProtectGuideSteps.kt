package com.example.ui.screens.onboarding.guide

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R

@Composable
internal fun playProtectGuideSteps(): List<GuideStep> = listOf(
    GuideStep(
        caption = stringResource(R.string.guide_protect_profile),
        description = stringResource(R.string.guide_protect_profile_cd)
    ) { number ->
        MockHeader(stringResource(R.string.guide_mock_play_store), showBack = false) {
            MockIconButton(Icons.Filled.AccountCircle, target = number)
        }
        MockRow(stringResource(R.string.guide_mock_search), icon = Icons.Filled.Search)
    },
    GuideStep(
        caption = stringResource(R.string.guide_protect_menu),
        description = stringResource(R.string.guide_protect_menu_cd)
    ) { number ->
        MockRow(stringResource(R.string.guide_mock_manage_apps))
        MockRow(
            stringResource(R.string.guide_mock_play_protect),
            icon = Icons.Filled.Security,
            target = number
        )
        MockRow(stringResource(R.string.guide_mock_settings), icon = Icons.Filled.Settings)
    },
    GuideStep(
        caption = stringResource(R.string.guide_protect_gear),
        description = stringResource(R.string.guide_protect_gear_cd)
    ) { number ->
        MockHeader(stringResource(R.string.guide_mock_play_protect)) {
            MockIconButton(Icons.Filled.Settings, target = number)
        }
        MockRow(stringResource(R.string.guide_mock_no_harmful), icon = Icons.Filled.Security)
    },
    GuideStep(
        caption = stringResource(R.string.guide_protect_off),
        description = stringResource(R.string.guide_protect_off_cd)
    ) { number ->
        MockHeader(stringResource(R.string.guide_mock_protect_settings))
        MockRow(stringResource(R.string.guide_mock_scan_apps), target = number) { MockSwitch(checked = false) }
    },
    GuideStep(
        caption = stringResource(R.string.guide_protect_on),
        description = stringResource(R.string.guide_protect_on_cd)
    ) { number ->
        MockHeader(stringResource(R.string.guide_mock_protect_settings))
        MockRow(stringResource(R.string.guide_mock_scan_apps), target = number) { MockSwitch(checked = true) }
    }
)
