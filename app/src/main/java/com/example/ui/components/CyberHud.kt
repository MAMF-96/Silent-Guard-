package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalAppDimensions
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.displayFont
import com.example.ui.theme.monoFont
import com.example.ui.theme.semantic
import com.example.ui.theme.themed
import com.example.ui.theme.trackedSpacing
import kotlin.math.max

// ------------------------------------------------------------------------------------------------
// Glass design language (shared with CamHub): translucent slate panels with hairline borders on an
// ambient gradient backdrop, tinted icon tiles, display-face headings and mono numerals.
// ------------------------------------------------------------------------------------------------

/**
 * Glass card. Without [borderColor] it has a white/10 hairline; with one (or [isAlert]) the border and a
 * faint top wash take that colour so status cards still read at a glance.
 */
@Composable
fun CyberCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    isAlert: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlass.current
    val dims = LocalAppDimensions.current
    val accent = when {
        isAlert -> MaterialTheme.semantic.danger
        borderColor != null -> borderColor.themed()
        else -> null
    }
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(glass.fill)
            .then(
                if (accent != null) {
                    Modifier.background(
                        Brush.verticalGradient(listOf(accent.copy(alpha = 0.08f), Color.Transparent))
                    )
                } else {
                    Modifier
                }
            )
            .border(1.dp, accent?.copy(alpha = 0.55f) ?: glass.border, shape)
            .padding(dims.paddingMedium),
        content = content
    )
}

/** Compact status pill: tinted fill, optional dot, mono caps text. */
@Composable
fun TechBadge(
    text: String,
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    backgroundColor: Color? = null,
    hasDot: Boolean = true
) {
    val theme = LocalCustomTheme.current
    val effectiveAccent = (accentColor ?: theme.primary).themed()
    val effectiveBg = backgroundColor ?: effectiveAccent.copy(alpha = if (theme.isDark) 0.14f else 0.10f)
    val shape = RoundedCornerShape(8.dp)

    Row(
        modifier = modifier
            .clip(shape)
            .background(effectiveBg)
            .border(1.dp, effectiveAccent.copy(alpha = 0.22f), shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(effectiveAccent)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = effectiveAccent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            fontFamily = monoFont,
            letterSpacing = trackedSpacing(0.6.sp)
        )
    }
}

/** Rounded tile with a tinted fill and a coloured icon (decorative). */
@Composable
fun IconTile(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    radius: Dp = 12.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(iconSize))
    }
}

/** Card heading in the display face, with an optional accent icon. */
@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, iconTint: Color? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = iconTint ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium, fontFamily = displayFont, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Screen title block: display headline with an optional muted subtitle. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

/** Hairline divider used inside glass cards. */
@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LocalGlass.current.divider))
}

/** Slate gradient backdrop with two faint coloured glows that the glass cards sit on. */
@Composable
fun Modifier.ambientBackground(): Modifier {
    val glass = LocalGlass.current
    return this
        .background(glass.background)
        .drawBehind {
            val extent = max(size.width, size.height)
            // A zero radius gradient throws on Android: skip the glows until the node is measured.
            if (extent <= 0f) return@drawBehind
            drawRect(
                Brush.radialGradient(
                    listOf(glass.glowPrimary, Color.Transparent),
                    center = Offset(size.width, size.height),
                    radius = extent * 0.6f
                )
            )
            drawRect(
                Brush.radialGradient(
                    listOf(glass.glowSecondary, Color.Transparent),
                    center = Offset(size.width * 0.35f, 0f),
                    radius = extent * 0.5f
                )
            )
        }
}
