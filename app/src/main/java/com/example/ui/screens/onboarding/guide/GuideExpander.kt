package com.example.ui.screens.onboarding.guide

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

/** "Show me how" toggle that reveals the illustrated steps for [topic] inline. */
@Composable
fun GuideExpander(topic: GuideTopic, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(topic) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("guide_toggle_${topic.name.lowercase()}")
        ) {
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null
            )
            Text(stringResource(if (expanded) R.string.guide_hide_steps else R.string.guide_show_steps))
        }
        if (expanded) PermissionGuide(topic)
    }
}
