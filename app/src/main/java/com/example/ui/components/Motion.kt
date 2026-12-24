package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/** True when the user has turned system animations off. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

internal class Pulse(val scale: State<Float>, val alpha: State<Float>)

/** Halo pulse for the capture buttons; a static halo under reduced motion. */
@Composable
internal fun rememberPulse(
    active: Boolean,
    activeScale: Float,
    activeAlpha: Float,
    activeMillis: Int
): Pulse {
    if (rememberReducedMotion()) {
        return Pulse(rememberUpdatedState(1f), rememberUpdatedState(if (active) activeAlpha else 0.35f))
    }
    val transition = rememberInfiniteTransition(label = "pulse_transition")
    val duration = if (active) activeMillis else 1800
    val scale = transition.animateFloat(
        initialValue = 1f,
        targetValue = if (active) activeScale else 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(duration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val alpha = transition.animateFloat(
        initialValue = 0.2f,
        targetValue = if (active) activeAlpha else 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(duration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_alpha"
    )
    return Pulse(scale, alpha)
}
