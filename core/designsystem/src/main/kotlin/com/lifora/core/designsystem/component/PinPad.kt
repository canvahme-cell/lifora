package com.lifora.core.designsystem.component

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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Row of dots showing how many PIN digits were entered. */
@Composable
fun PinDots(length: Int, filled: Int, modifier: Modifier = Modifier, isError: Boolean = false) {
    val color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(length) { index ->
            val modifierDot = Modifier.size(14.dp)
            if (index < filled) {
                Box(modifierDot.background(color, CircleShape))
            } else {
                Box(modifierDot.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
            }
        }
    }
}

/**
 * Numeric keypad. [digitLabel] lets the caller render digits in Bangla.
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                row.forEach { d -> DigitKey(d, digitLabel(d), enabled, onDigit) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(KEY_SIZE), contentAlignment = Alignment.Center) {
                if (onBiometric != null) {
                    IconButton(onClick = onBiometric, enabled = enabled, modifier = Modifier.size(KEY_SIZE)) {
                        Icon(Icons.Outlined.Fingerprint, biometricDescription, Modifier.size(32.dp))
                    }
                }
            }
            DigitKey('0', digitLabel('0'), enabled, onDigit)
            IconButton(onClick = onBackspace, enabled = enabled, modifier = Modifier.size(KEY_SIZE)) {
                Icon(Icons.AutoMirrored.Outlined.Backspace, backspaceDescription)
            }
        }
    }
}

private val KEY_SIZE = 72.dp

@Composable
private fun DigitKey(digit: Char, label: String, enabled: Boolean, onDigit: (Char) -> Unit) {
    FilledTonalIconButton(
        onClick = { onDigit(digit) },
        enabled = enabled,
        modifier = Modifier
            .size(KEY_SIZE)
            .semantics { contentDescription = label },
    ) {
        Text(label, style = MaterialTheme.typography.headlineSmall)
    }
}
