package com.lifora.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.glass
import com.lifora.core.designsystem.component.springClick
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Rounded, translucent text field used across forms. */
@Composable
fun LiforaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    leading: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    supporting: String? = null,
    isError: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
) {
    val c = LiforaThemeExtras.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = minLines,
        isError = isError,
        textStyle = textStyle,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        leadingIcon = leading?.let { { Icon(it, null) } },
        trailingIcon = trailing,
        supportingText = supporting?.let { { Text(it) } },
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.glassFillStrong,
            unfocusedContainerColor = c.glassFill,
            unfocusedBorderColor = c.glassBorder,
        ),
    )
}

/** Large amount entry: currency symbol + big digits. Accepts Bangla digits. */
@Composable
fun AmountField(
    text: String,
    onTextChange: (String) -> Unit,
    currencySymbol: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    label: String? = null,
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        label?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        OutlinedTextField(
            value = text,
            onValueChange = { onTextChange(com.lifora.core.common.MoneyInput.sanitizeExpression(it)) },
            prefix = { Text("$currencySymbol ", style = MaterialTheme.typography.displaySmall, color = color) },
            placeholder = { Text("0", style = MaterialTheme.typography.displaySmall, color = color.copy(alpha = 0.35f)) },
            textStyle = MaterialTheme.typography.displaySmall.copy(color = color, textAlign = TextAlign.Start),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        // A calculation ("500+250×2") shows its result as you type; the amount saved is the result.
        if (com.lifora.core.common.MoneyInput.isExpression(text)) {
            val v = com.lifora.core.common.MoneyInput.toMinor(text)
            Text(
                if (v == null) "= …" else "= " + LocalAppFormatter.current.money(v).replaceFirst(com.lifora.core.model.Currencies.byCode(com.lifora.core.model.Currencies.BASE_CODE).symbol, currencySymbol),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

data class ChipOption<T>(val value: T, val label: String, val icon: ImageVector? = null, val color: Long? = null)

/** Horizontally scrolling glass chips; the selected one fills with its colour. */
@Composable
fun <T> ChipSelector(
    options: List<ChipOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    onAdd: (() -> Unit)? = null,
    addLabel: String = "",
) {
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
        items(options, key = { it.value.hashCode() }) { o ->
            val isOn = o.value == selected
            val base = o.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
            val bg by animateColorAsState(if (isOn) base else Color.Transparent, label = "chipBg")
            val fg = if (isOn) Color.White else MaterialTheme.colorScheme.onSurface
            Row(
                Modifier
                    .springClick { onSelect(o.value) }
                    .glass(RoundedCornerShape(16.dp), elevation = if (isOn) 8.dp else 3.dp)
                    .background(bg)
                    .heightIn(min = 42.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                o.icon?.let {
                    Icon(it, null, tint = if (isOn) Color.White else base, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(o.label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
            }
        }
        if (onAdd != null) {
            item(key = "add") {
                Row(
                    Modifier
                        .springClick(onClick = onAdd)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                        .heightIn(min = 42.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    if (addLabel.isNotEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        Text(addLabel, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

/** Pill-shaped segmented tabs with an animated highlight. */
@Composable
fun SegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = LiforaThemeExtras.colors
    Row(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(20.dp), elevation = 6.dp)
            .padding(4.dp),
    ) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (on) Brush.linearGradient(c.accentGradient) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { onSelect(i) }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    l,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A glass row that shows a value and opens a picker. */
@Composable
fun PickerRow(
    label: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: List<Color>? = null,
) {
    // Hide the keyboard and the text cursor before a sheet or dialog opens.
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    GlassCard(
        modifier.fillMaxWidth(),
        onClick = {
            focus.clearFocus()
            onClick()
        },
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (colors != null) {
                GradientIcon(icon, colors, size = 38.dp, iconSize = 20.dp, shape = RoundedCornerShape(12.dp))
            } else {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Date row with a Material date picker. Keeps the original time of day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRow(label: String, millis: Long?, onChange: (Long?) -> Unit, modifier: Modifier = Modifier, clearable: Boolean = false) {
    val formatter = LocalAppFormatter.current
    var open by rememberSaveable { mutableStateOf(false) }
    PickerRow(
        label = label,
        value = millis?.let { formatter.date(it) } ?: stringResource(R.string.form_no_date),
        icon = Icons.Outlined.CalendarMonth,
        onClick = { open = true },
        modifier = modifier,
    )
    if (open) {
        val zone = ZoneId.systemDefault()
        val initial = millis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: LocalDate.now(zone)
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc ->
                        val date = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        val time = millis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() } ?: LocalTime.of(12, 0)
                        onChange(date.atTime(time).atZone(zone).toInstant().toEpochMilli())
                    }
                    open = false
                }) { Text(stringResource(R.string.action_done)) }
            },
            dismissButton = {
                Row {
                    if (clearable) {
                        TextButton(onClick = {
                            onChange(null)
                            open = false
                        }) { Text(stringResource(R.string.form_clear_date)) }
                    }
                    TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            },
        ) { DatePicker(state) }
    }
}

data class PickItem<T>(
    val value: T,
    val title: String,
    val subtitle: String? = null,
    val icon: ImageVector? = null,
    val colors: List<Color>? = null,
    val indent: Boolean = false,
)

/** Bottom sheet list with search, used to pick a category, person, account, etc. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> PickerSheet(
    title: String,
    items: List<PickItem<T>>,
    selected: T?,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    onAdd: (() -> Unit)? = null,
    addLabel: String = "",
    searchable: Boolean = true,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Animate the sheet away before removing it, then run [after].
    val close: (() -> Unit) -> Unit = { after ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            after()
        }
    }
    val shown = remember(items, query) {
        if (query.isBlank()) items else items.filter { it.title.contains(query, true) || it.subtitle?.contains(query, true) == true }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(Modifier.padding(horizontal = 18.dp).navigationBarsPadding()) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.size(10.dp))
            if (searchable && items.size > 6) {
                LiforaTextField(query, { query = it }, stringResource(R.string.form_search), leading = Icons.Outlined.Search)
                Spacer(Modifier.size(8.dp))
            }
            LazyColumn(Modifier.heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (onAdd != null) {
                    item(key = "__add") {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { close(onAdd) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(addLabel, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                items(shown, key = { it.value.hashCode() }) { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onPick(item.value)
                                close {}
                            }
                            .padding(start = if (item.indent && query.isBlank()) 36.dp else 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item.icon != null) {
                            if (item.colors != null) {
                                GradientIcon(item.icon, item.colors, size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
                            } else {
                                Icon(item.icon, null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyLarge)
                            item.subtitle?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (item.value == selected) {
                            Box(Modifier.size(26.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The one premium dropdown for the whole app: a glass [PickerRow] showing the current choice that drops a rounded,
 * glass-tinted menu with gradient icons, subtitles and a selected tick. It is an anchored popup, so it works the same
 * on a plain screen, inside a dialog and inside a bottom sheet — use it everywhere a value is chosen from a short list
 * (accounts, businesses, categories, people), so every "dropdown" looks and feels the same.
 */
@Composable
fun <T> GlassSelect(
    label: String,
    items: List<PickItem<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    placeholder: String = "",
) {
    var open by remember { mutableStateOf(false) }
    val sel = items.firstOrNull { it.value == selected }
    Box(modifier.fillMaxWidth()) {
        PickerRow(
            label = label,
            value = sel?.title ?: placeholder,
            icon = sel?.icon ?: icon,
            colors = sel?.colors,
            onClick = { open = true },
        )
        androidx.compose.material3.DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            tonalElevation = 0.dp,
            modifier = Modifier
                .widthIn(min = 260.dp)
                .heightIn(max = 420.dp),
        ) {
            items.forEach { item ->
                val on = item.value == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelect(item.value); open = false }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.icon != null) {
                        if (item.colors != null) {
                            GradientIcon(item.icon, item.colors, size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(12.dp))
                        } else {
                            Icon(item.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (on) {
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
    )
}

/** Signed, coloured money text: green for money in, red for money out. */
@Composable
fun MoneyText(
    amountMinor: Long,
    currency: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    sign: Int = 0,
) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val color = when {
        sign > 0 -> ext.income
        sign < 0 -> ext.expense
        else -> MaterialTheme.colorScheme.onSurface
    }
    val prefix = when {
        sign > 0 -> "+"
        sign < 0 -> "−"
        else -> ""
    }
    Text(prefix + f.money(amountMinor, currency).removePrefix("−"), style = style, color = color, modifier = modifier, maxLines = 1)
}

/**
 * A form shown as a bottom sheet, with the same slots as AlertDialog so screens can swap between them.
 * Sheets keep the text field above the keyboard and match the rest of the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        modifier = modifier,
    ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            title?.let {
                androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.headlineSmall) { it() }
                Spacer(Modifier.size(14.dp))
            }
            text?.invoke()
            Spacer(Modifier.size(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                dismissButton?.invoke()
                Spacer(Modifier.width(8.dp))
                confirmButton()
            }
            Spacer(Modifier.size(16.dp))
        }
    }
}
