package com.example.ui.screens.onboarding.guide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * One instruction: a caption and its drawn screen. [mock] receives the step number to
 * badge its target with. [section] starts a titled part before this step.
 */
internal class GuideStep(
    val caption: String,
    val description: String,
    val section: String? = null,
    val mock: @Composable (Int) -> Unit
)

/** Vertical, non-scrolling list so it can sit inside the onboarding scroll container. */
@Composable
internal fun GuideStepList(steps: List<GuideStep>) {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.fillMaxWidth()) {
        steps.forEachIndexed { index, step ->
            val number = index + 1
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (step.section != null) {
                    Text(
                        text = step.section,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().semantics { heading() }
                    )
                }
                val stepLabel = stringResource(R.string.guide_step_number, number)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    NumberBadge(number, Modifier.semantics { contentDescription = stepLabel })
                    Text(
                        text = step.caption,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
                MockPhone(description = step.description) { step.mock(number) }
            }
        }
    }
}
