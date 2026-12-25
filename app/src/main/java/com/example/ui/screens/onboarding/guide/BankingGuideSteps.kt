package com.example.ui.screens.onboarding.guide

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R

/** Turning the volume-key service off before banking apps and back on afterwards. */
@Composable
internal fun bankingGuideSteps(): List<GuideStep> {
    val tile = stringResource(R.string.tile_pause_label)
    val service = stringResource(R.string.accessibility_service_label)
    return listOf(
        GuideStep(
            caption = stringResource(R.string.guide_bank_edit),
            description = stringResource(R.string.guide_bank_edit_cd),
            section = stringResource(R.string.guide_bank_part_a)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_quick_panel), showBack = false) {
                MockIconButton(Icons.Filled.Edit, target = number)
            }
            MockRow(stringResource(R.string.guide_mock_wifi), icon = Icons.Filled.Wifi)
        },
        GuideStep(
            caption = stringResource(R.string.guide_bank_add, tile),
            description = stringResource(R.string.guide_bank_add_cd, tile)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_available_tiles))
            MockRow(tile, icon = Icons.AutoMirrored.Filled.VolumeUp, target = number)
        },
        GuideStep(
            caption = stringResource(R.string.guide_bank_off, tile),
            description = stringResource(R.string.guide_bank_off_cd, tile),
            section = stringResource(R.string.guide_bank_part_b)
        ) { number ->
            MockHeader(stringResource(R.string.guide_mock_quick_panel), showBack = false)
            MockRow(
                tile,
                subtitle = stringResource(R.string.tile_pause_on),
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                target = number
            )
        },
        GuideStep(
            caption = stringResource(R.string.guide_bank_on, tile),
            description = stringResource(R.string.guide_bank_on_cd, tile),
            section = stringResource(R.string.guide_bank_part_c)
        ) { number ->
            MockHeader(service)
            MockRow(service, target = number) { MockSwitch(checked = true) }
        },
        GuideStep(
            caption = stringResource(R.string.guide_bank_in_app),
            description = stringResource(R.string.guide_bank_in_app_cd)
        ) { number ->
            MockHeader(stringResource(R.string.settings_banking_header))
            MockRow(stringResource(R.string.settings_banking_header), icon = Icons.Filled.AccountBalance)
            MockButton(stringResource(R.string.settings_banking_off), target = number)
        }
    )
}
