package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.semantic

/**
 * PIN error/status line. Always keep it composed so the live region sees content changes.
 * Errors carry an icon as well as color. Pass a stable [announcement] when [message] ticks
 * (lockout countdown) so it is not re-announced every second.
 */
@Composable
internal fun PinStatusMessage(
    message: String?,
    modifier: Modifier = Modifier,
    isError: Boolean = true,
    announcement: String? = message
) {
    val color = if (isError) MaterialTheme.semantic.danger else LocalCustomTheme.current.textSecondary
    Row(
        modifier = modifier.semantics {
            liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
            contentDescription = announcement.orEmpty()
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (message != null) {
            if (isError) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = message,
                color = color,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .weight(1f, fill = false)
                    // Identical text would be read twice; keep it only when it differs (countdown).
                    .then(if (message == announcement) Modifier.clearAndSetSemantics {} else Modifier)
            )
        }
    }
}
