package com.example.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.ambientBackground
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.monoFont
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SettingsViewModel

object OnboardingStep {
    const val PERMISSIONS = 0
    const val PIN = 1
    const val TRIGGER = 2
    const val BATTERY = 3
    const val TEST = 4
    const val COUNT = 5
}

/** First-run setup wizard (D7/F19). Every step can be skipped; the dashboard shows what is left. */
@Composable
fun OnboardingScreen(
    step: Int,
    mainViewModel: MainViewModel,
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val isLast = step == OnboardingStep.COUNT - 1
    fun next() {
        if (isLast) mainViewModel.finishOnboarding() else mainViewModel.showOnboardingStep(step + 1)
    }
    fun back() {
        if (step == 0) mainViewModel.dismissOnboarding() else mainViewModel.showOnboardingStep(step - 1)
    }
    BackHandler { back() }
    val reducedMotion = rememberReducedMotion()

    Box(
        modifier = modifier
            .fillMaxSize()
            .ambientBackground()
            .safeDrawingPadding()
            .imePadding()
            .testTag("onboarding_screen")
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.onboarding_progress, step + 1, OnboardingStep.COUNT),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = monoFont,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = mainViewModel::dismissOnboarding) {
                    Text(stringResource(R.string.onboarding_later))
                }
            }
            LinearProgressIndicator(
                progress = { (step + 1f) / OnboardingStep.COUNT },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                trackColor = LocalGlass.current.well,
                strokeCap = StrokeCap.Round
            )

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn() togetherWith fadeOut()
                    }
                },
                label = "onboarding_step",
                modifier = Modifier.weight(1f)
            ) { current ->
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = stringResource(stepTitle(current)),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.semantics { heading() }
                    )
                    when (current) {
                        OnboardingStep.PERMISSIONS -> PermissionsStep(mainViewModel)
                        OnboardingStep.PIN -> PinStep(settingsViewModel)
                        OnboardingStep.TRIGGER -> TriggerStep(mainViewModel, settingsViewModel, onDecline = ::next)
                        OnboardingStep.BATTERY -> BatteryStep(mainViewModel)
                        else -> TestStep(mainViewModel)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = ::back, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(if (step == 0) R.string.onboarding_close else R.string.onboarding_back))
                }
                Button(
                    onClick = ::next,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_next")
                ) {
                    Text(stringResource(if (isLast) R.string.onboarding_finish else R.string.onboarding_next))
                }
            }
        }
    }
}

private fun stepTitle(step: Int): Int = when (step) {
    OnboardingStep.PERMISSIONS -> R.string.onboarding_permissions_title
    OnboardingStep.PIN -> R.string.onboarding_pin_title
    OnboardingStep.TRIGGER -> R.string.onboarding_trigger_title
    OnboardingStep.BATTERY -> R.string.onboarding_battery_title
    else -> R.string.onboarding_test_title
}
