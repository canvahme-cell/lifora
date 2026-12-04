package com.lifora.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.theme.LiforaThemeExtras

/**
 * Row of dots showing how many PIN digits were entered. Filled dots pop in;
 * the whole row shakes when [errorKey] changes to a new non-null value.
 */
@Composable
fun PinDots(length: Int, filled: Int, modifier: Modifier = Modifier, isError: Boolean = false, errorKey: Any? = null) {
    val c = LiforaThemeExtras.colors
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorKey) {
        if (errorKey != null) {
            for (x in listOf(18f, -16f, 12f, -8f, 4f, 0f)) shake.animateTo(x, tween(45))
        }
    }
    Row(
        modifier = modifier.graphicsLayer { translationX = shake.value * density },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        repeat(length) { index ->
            val on = index < filled
            val scale by animateFloatAsState(
                if (on) 1f else 0.7f,
                spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium),
                label = "dot",
            )
            val color by animateColorAsState(
                if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                label = "dotColor",
            )
            Box(
                Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .then(
                        if (on) {
                            Modifier.background(
                                if (isError) Brush.linearGradient(listOf(color, color)) else Brush.linearGradient(c.accentGradient),
                                CircleShape,
                            )
                        } else {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        },
                    ),
            )
        }
    }
}

/**
 * Glass numeric keypad. [digitLabel] lets the caller render digits in Bangla.
 * The bottom-left key shows a fingerprint button when [onBiometric] is set.
 */
@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    digitLabel: (Char) -> String = { it.toString() },
    onBiometric: (() -> Unit)? = null,
    biometricDescription: String = "",
    backspaceDescription: String = "",
    enabled: Boolean = true,
) {
    val rows = listOf("123", "456", "789")
    Column(
        modifier = modifier.alpha(if (enabled) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                row.forEach { d -> DigitKey(d, digitLabel(d), enabled, onDigit) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(KEY_SIZE), contentAlignment = Alignment.Center) {
                if (onBiometric != null) {
                    GradientIconKey(enabled, biometricDescription, onBiometric)
                }
            }
            DigitKey('0', digitLabel('0'), enabled, onDigit)
            Box(
                Modifier
                    .size(KEY_SIZE)
                    .springClick(enabled = enabled, onClick = onBackspace)
                    .semantics { contentDescription = backspaceDescription },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Outlined.Backspace, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val KEY_SIZE = 74.dp

@Composable
private fun DigitKey(digit: Char, label: String, enabled: Boolean, onDigit: (Char) -> Unit) {
    Box(
        Modifier
            .size(KEY_SIZE)
            .springClick(enabled = enabled) { onDigit(digit) }
            .glass(CircleShape, elevation = 8.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun GradientIconKey(enabled: Boolean, description: String, onClick: () -> Unit) {
    val c = LiforaThemeExtras.colors
    Box(
        Modifier
            .size(KEY_SIZE)
            .springClick(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .background(Brush.linearGradient(c.accentGradient), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Fingerprint, null, tint = c.onGradient, modifier = Modifier.size(30.dp))
        }
    }
}
