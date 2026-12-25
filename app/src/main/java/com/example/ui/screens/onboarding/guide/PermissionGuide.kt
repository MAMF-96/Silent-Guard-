package com.example.ui.screens.onboarding.guide

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

enum class GuideTopic { CAPTURE, ACCESSIBILITY, BATTERY, BANKING, PLAY_PROTECT }

/**
 * Illustrated steps for one [topic] and its settings shortcut. Does not scroll; place it
 * inside a vertically scrolling container.
 */
@Composable
fun PermissionGuide(topic: GuideTopic, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().testTag("permission_guide_${topic.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        when (topic) {
            GuideTopic.ACCESSIBILITY -> GuideNote(R.string.guide_acc_intro)
            GuideTopic.BATTERY -> GuideNote(R.string.guide_battery_intro)
            GuideTopic.PLAY_PROTECT -> GuideNote(R.string.guide_protect_intro)
            GuideTopic.BANKING -> GuideNote(R.string.guide_bank_intro)
            GuideTopic.CAPTURE -> Unit
        }
        GuideNote(R.string.guide_note_phone)
        GuideStepList(
            when (topic) {
                GuideTopic.CAPTURE -> captureGuideSteps()
                GuideTopic.ACCESSIBILITY -> accessibilityGuideSteps()
                GuideTopic.BATTERY -> batteryGuideSteps()
                GuideTopic.BANKING -> bankingGuideSteps()
                GuideTopic.PLAY_PROTECT -> playProtectGuideSteps()
            }
        )
        GuideActions(topic)
    }
}

@Composable
private fun GuideActions(topic: GuideTopic) {
    val context = LocalContext.current
    when (topic) {
        GuideTopic.CAPTURE -> GuideButton(R.string.guide_open_settings) { openGuideAppInfo(context) }
        GuideTopic.BATTERY -> GuideButton(R.string.guide_open_settings) { openGuideBattery(context) }
        GuideTopic.ACCESSIBILITY -> {
            AccessibilityDisclosure()
            GuideButton(R.string.guide_open_accessibility) { openGuideAccessibility(context) }
            OutlinedButton(
                onClick = { openGuideAppInfo(context) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.guide_open_app_info))
            }
        }
        GuideTopic.BANKING -> GuideButton(R.string.guide_bank_open_switch) {
            com.example.trigger.BackgroundTriggerSetup.openTriggerServiceToggle(context)
        }
        // Informational only: nothing in this app should open Play Protect.
        GuideTopic.PLAY_PROTECT -> Unit
    }
}

/** Play policy: say what the service reads before sending the user to enable it. */
@Composable
private fun AccessibilityDisclosure() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GuideNote(R.string.onboarding_trigger_what)
            GuideNote(R.string.onboarding_trigger_reads)
            GuideNote(R.string.onboarding_trigger_privacy)
        }
    }
}

@Composable
private fun GuideNote(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun GuideButton(@StringRes label: Int, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(label))
    }
}
