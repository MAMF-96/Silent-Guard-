package com.example.ui.screens.onboarding.guide

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.ui.components.rememberReducedMotion

/** Wraps a mock control; when [number] is set, draws a pulsing ring and a numbered badge. */
@Composable
internal fun TapTarget(
    number: Int?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier) {
        content()
        if (number != null) {
            Box(modifier = Modifier.matchParentSize()) {
                PulsingRing(Modifier.matchParentSize())
                NumberBadge(number, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-10).dp))
            }
        }
    }
}

/** Static ring under reduced motion, otherwise a slow fade in and out. */
@Composable
private fun PulsingRing(modifier: Modifier) {
    val ring = modifier.then(
        if (rememberReducedMotion()) {
            Modifier
        } else {
            val alpha by rememberInfiniteTransition(label = "guide_ring").animateFloat(
                initialValue = 1f,
                targetValue = 0.3f,
                animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "guide_ring_alpha"
            )
            Modifier.graphicsLayer { this.alpha = alpha }
        }
    )
    Box(modifier = ring.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small))
}

@Composable
internal fun NumberBadge(number: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimary
        )
    }
}
