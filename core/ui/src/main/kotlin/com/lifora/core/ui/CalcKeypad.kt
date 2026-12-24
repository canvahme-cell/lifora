package com.lifora.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lifora.core.common.Calc
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

/**
 * Gives an amount field Lifora's own calculator keypad in place of the phone's keyboard. [field] draws the field with
 * the given interaction source and modifier; it stays a real text field, so pasting and a real keyboard still work.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun WithCalcKeypad(label: String, value: String, onValueChange: (String) -> Unit, decimals: Int, symbol: String, field: @Composable (MutableInteractionSource, Modifier) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val touches = remember { MutableInteractionSource() }
    LaunchedEffect(touches) { touches.interactions.collect { if (it is PressInteraction.Release) open = true } }
    val openLabel = stringResource(R.string.calc_open)
    // The phone's keyboard is never asked for.
    InterceptPlatformTextInput({ _, _ -> awaitCancellation() }) {
        // A screen reader's double tap makes no touch, so it opens the keypad by itself.
        field(touches, Modifier.semantics { onClick(openLabel) { open = true; true } })
    }
    if (open) CalcSheet(label, value, decimals, symbol, onDone = onValueChange, onDismiss = { open = false })
}

private val KEYS = listOf(
    listOf("C", "()", "%", "÷"),
    listOf("7", "8", "9", "×"),
    listOf("4", "5", "6", "-"),
    listOf("1", "2", "3", "+"),
    listOf("00", "0", ".", "⌫"),
)

/** The keypad: the sum, its result as you type, and one button that puts the result in the field. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalcSheet(label: String, start: String, decimals: Int, symbol: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val f = LocalAppFormatter.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var sum by rememberSaveable { mutableStateOf(com.lifora.core.common.MoneyInput.sanitizeExpression(start, decimals).trimEnd('.')) }
    // The amount already there is replaced by the first digit, and carried on by an operator, like on a calculator.
    var fresh by rememberSaveable { mutableStateOf(sum.isNotEmpty()) }
    val result = Calc.result(sum, decimals)
    val ok = result is Calc.Result.Value || result is Calc.Result.Empty
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun keep() {
        // Unchanged stays untouched, so just looking never rewrites a field.
        if (!fresh) when (result) {
            is Calc.Result.Value -> onDone(result.text)
            Calc.Result.Empty -> onDone("")
            else -> Unit
        }
    }

    ModalBottomSheet(
        // Closing it any other way keeps a finished sum too, as a keyboard would.
        onDismissRequest = { keep(); onDismiss() },
        sheetState = state,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val scroll = rememberScrollState()
            LaunchedEffect(sum, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (symbol.isNotEmpty()) Text("$symbol ", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                    Text(
                        if (sum.isEmpty()) f.digits("0") else pretty(sum, f), maxLines = 1, softWrap = false, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (sum.isEmpty()) 0.35f else 1f),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (fresh) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent).testTag("calc_sum"),
                    )
                }
            }
            // Always there, so the keys never move while typing.
            Text(
                when (result) {
                    is Calc.Result.Value -> if (com.lifora.core.common.MoneyInput.isExpression(sum)) "= " + pretty(result.text, f) else ""
                    Calc.Result.Empty -> ""
                    Calc.Result.Unfinished -> stringResource(R.string.calc_unfinished)
                    Calc.Result.DividedByZero -> stringResource(R.string.calc_zero)
                    Calc.Result.Negative -> stringResource(R.string.calc_negative)
                    Calc.Result.TooBig -> stringResource(R.string.calc_big)
                },
                style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.testTag("calc_result"),
                color = when (result) {
                    Calc.Result.DividedByZero, Calc.Result.Negative, Calc.Result.TooBig -> MaterialTheme.colorScheme.error
                    Calc.Result.Unfinished -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.primary
                },
            )
            KEYS.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { k ->
                        Key(k, f.digits(if (k == "-") "−" else k), Modifier.weight(1f)) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            sum = Calc.press(if (fresh && (k[0].isDigit() || k == ".")) "" else sum, k, decimals)
                            fresh = false
                        }
                    }
                }
            }
            GradientButton(
                stringResource(R.string.calc_done), icon = Icons.Outlined.Check, enabled = ok, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    keep()
                    scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
                },
            )
        }
    }
}

@Composable
private fun Key(key: String, shown: String, modifier: Modifier, onClick: () -> Unit) {
    val operator = key in setOf("+", "-", "×", "÷")
    val tool = key in setOf("C", "()", "%", "⌫")
    val scheme = MaterialTheme.colorScheme
    val spoken = when (key) {
        "+" -> stringResource(R.string.calc_plus)
        "-" -> stringResource(R.string.calc_minus)
        "×" -> stringResource(R.string.calc_times)
        "÷" -> stringResource(R.string.calc_divide)
        "C" -> stringResource(R.string.calc_clear)
        "⌫" -> stringResource(R.string.calc_back)
        "()" -> stringResource(R.string.calc_bracket)
        "%" -> stringResource(R.string.calc_percent)
        else -> shown
    }
    Box(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(if (operator) scheme.primary.copy(alpha = 0.16f) else if (tool) scheme.onSurface.copy(alpha = 0.07f) else LiforaThemeExtras.colors.glassFill)
            .clickable(onClick = onClick).semantics { role = Role.Button; contentDescription = spoken }.testTag("calc_$key").heightIn(min = 54.dp),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (operator || tool) scheme.primary else scheme.onSurface
        if (key == "⌫") Icon(Icons.AutoMirrored.Outlined.Backspace, null, tint = tint)
        else Text(shown, style = MaterialTheme.typography.headlineSmall, color = tint, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** "1200+3×45.5" as "1,200 + 3 × 45.5", in the user's own digits and grouping. */
internal fun pretty(sum: String, f: AppFormatter): String = Regex("""[\d.]+|\D""").findAll(sum).joinToString("") { m ->
    val t = m.value
    when {
        t[0].isDigit() -> (t.substringBefore('.').toLongOrNull()?.let { f.number(it) } ?: t.substringBefore('.')) + (if ('.' in t) f.digits("." + t.substringAfter('.')) else "")
        t in setOf("+", "-", "×", "÷") -> " " + (if (t == "-") "−" else t) + " "
        else -> t
    }
}.trim()
