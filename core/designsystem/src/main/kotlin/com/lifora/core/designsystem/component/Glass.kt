package com.lifora.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.theme.LiforaThemeExtras

/** Glossy top-left sheen drawn over glass and gradient surfaces. */
fun Modifier.gloss(color: Color): Modifier = drawWithContent {
    drawContent()
    drawRect(Brush.linearGradient(0f to color, 0.45f to Color.Transparent, start = androidx.compose.ui.geometry.Offset.Zero,
        end = androidx.compose.ui.geometry.Offset(size.width * 0.6f, size.height)))
}

/** Base frosted-glass surface: translucent fill, bright hairline border, soft coloured shadow, gloss. */
@Composable
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    elevation: Dp = 14.dp,
): Modifier {
    val c = LiforaThemeExtras.colors
    return this
        .shadow(elevation, shape, clip = false, ambientColor = c.glassShadow, spotColor = c.glassShadow)
        .clip(shape)
        .background(if (strong) c.glassFillStrong else c.glassFill)
        .gloss(c.glassHighlight)
        .border(1.dp, c.glassBorder, shape)
}

/** Tappable modifier with spring scale, ripple and a light haptic tick. */
@Composable
fun Modifier.springClick(
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    return this
        .pressScale(interaction)
        .clickable(interaction, ripple(), enabled = enabled, role = role) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    contentPadding: PaddingValues? = null,
    strong: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val padding = contentPadding ?: PaddingValues(if (com.lifora.core.designsystem.theme.LocalCompactCards.current) 11.dp else 16.dp)
    val outer = if (onClick != null) {
        modifier.springClick(onClick = onClick)
    } else {
        modifier
    }
    Column(outer.glass(shape, strong).padding(padding), content = content)
}

/** The hero surface: a bright gradient with gloss and white content. */
@Composable
fun GradientCard(
    modifier: Modifier = Modifier,
    colors: List<Color> = LiforaThemeExtras.colors.heroGradient,
    shape: Shape = RoundedCornerShape(28.dp),
    contentPadding: PaddingValues = PaddingValues(20.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = LiforaThemeExtras.colors
    val base = if (onClick != null) modifier.springClick(onClick = onClick) else modifier
    Box(
        base
            .shadow(22.dp, shape, ambientColor = colors.first(), spotColor = colors.first())
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .gloss(Color.White.copy(alpha = 0.28f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape),
    ) {
        CompositionLocalProvider(LocalContentColor provides c.onGradient) {
            Box(Modifier.padding(contentPadding), content = content)
        }
    }
}

/** Main call-to-action: gradient pill with springy press. */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val c = LiforaThemeExtras.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .springClick(enabled = enabled, onClick = onClick)
            .shadow(if (enabled) 14.dp else 0.dp, shape, ambientColor = c.accentGradient.first(), spotColor = c.accentGradient.first())
            .clip(shape)
            .background(Brush.linearGradient(c.accentGradient))
            .gloss(Color.White.copy(alpha = 0.25f))
            .defaultMinSize(minHeight = 54.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

/** Secondary action: glass pill. */
@Composable
fun GlassButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .springClick(onClick = onClick)
            .glass(shape, elevation = 6.dp)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
            .defaultMinSize(minHeight = 50.dp)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

/** Square glass icon button used in top bars. */
@Composable
fun GlassIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) = WithTooltip(contentDescription) {
    Box(
        modifier
            .size(44.dp)
            .springClick(onClick = onClick)
            .glass(RoundedCornerShape(15.dp), elevation = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
    }
}

/** Gradient-filled icon badge (section icons, avatars). */
@Composable
fun GradientIcon(
    icon: ImageVector,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    Box(
        modifier
            .size(size)
            .shadow(8.dp, shape, ambientColor = colors.first(), spotColor = colors.first())
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .gloss(Color.White.copy(alpha = 0.3f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

/** Small rounded label, e.g. "1B" or a status. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, container: Color, content: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        modifier = modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

/** Thin progress bar with gradient fill. */
@Composable
fun GradientBar(progress: Float, modifier: Modifier = Modifier) {
    val c = LiforaThemeExtras.colors
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(c.accentGradient)),
        )
    }
}

