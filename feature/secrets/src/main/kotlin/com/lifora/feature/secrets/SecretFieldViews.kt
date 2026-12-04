package com.lifora.feature.secrets

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.security.vault.PasswordGenerator
import com.lifora.core.security.vault.Strength

/** Password-style field with show/hide; never offered to keyboards' learning (password keyboard type). */
@Composable
internal fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    isError: Boolean = false,
    supporting: String? = null,
    trailingExtra: @Composable (() -> Unit)? = null,
    startVisible: Boolean = false,
) {
    var visible by rememberSaveable { mutableStateOf(startVisible) }
    val c = LiforaThemeExtras.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine && !visible,
        minLines = 1,
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = if (visible) FontFamily.Monospace else MaterialTheme.typography.bodyLarge.fontFamily),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            Row {
                trailingExtra?.invoke()
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        stringResource(if (visible) R.string.sec_hide else R.string.sec_show),
                    )
                }
            }
        },
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = c.glassFillStrong, unfocusedContainerColor = c.glassFill, unfocusedBorderColor = c.glassBorder),
    )
}

@Composable
internal fun StrengthPill(password: String) {
    if (password.isEmpty()) return
    val s = PasswordGenerator.strength(password)
    val ext = LiforaThemeExtras.colors
    val (label, good) = when (s) {
        Strength.VERY_WEAK -> R.string.sec_strength_0 to false
        Strength.WEAK -> R.string.sec_strength_1 to false
        Strength.FAIR -> R.string.sec_strength_2 to true
        Strength.STRONG -> R.string.sec_strength_3 to true
        Strength.VERY_STRONG -> R.string.sec_strength_4 to true
    }
    Pill(stringResource(label), container = if (good) ext.incomeContainer else ext.expenseContainer, content = if (good) ext.income else ext.expense)
}
