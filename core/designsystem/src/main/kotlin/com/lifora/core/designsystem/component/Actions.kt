package com.lifora.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/*
 * Lifora action rules (Material Design 3 / WCAG):
 * - Well-known actions are icon-only (add, edit, delete, share, search, close, back, more, filter, copy, camera, mic, confirm, AI).
 * - Every icon-only action has a name: screen readers read it, and a long press shows it as a tooltip.
 * - Text buttons use 1-2 verbs from the shared word list ("Save", "Cancel", "Delete", "Restore").
 * - An InfoTip (ⓘ) is only for things that are hard to understand or risky (master password, backups, AI keys...).
 */

/** Shows [text] as a small tooltip when [content] is long-pressed (or hovered). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WithTooltip(text: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
        content = content,
    )
}

/** The one icon button of the app: always named, tooltip on long press, 48 dp touch target. */
@Composable
fun ActionIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    iconModifier: Modifier = Modifier,
) {
    WithTooltip(description) {
        IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            Icon(icon, description, iconModifier, tint = if (tint == Color.Unspecified) LocalContentColor.current else tint)
        }
    }
}

/** ⓘ next to a hard-to-understand or risky setting; tapping explains it. Use sparingly. */
@Composable
fun InfoTip(title: String, text: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionIcon(Icons.Outlined.Info, title, { open = true }, modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant, iconModifier = Modifier.size(18.dp))
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}
