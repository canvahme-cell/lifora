package com.lifora.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.smart.SmartRules
import com.lifora.core.model.smart.SpokenNumbers
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A ready time in the smart clock ("After breakfast 8:00"); [label] null = the part of the day. */
data class TimePreset(val time: LocalTime, val label: String? = null)

/** "9:30 PM" in the app's digits (12-hour everywhere). */
fun AppFormatter.time12(t: LocalTime): String = digits(t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)))

/** "HH:mm" (as kept in settings) shown as "9:30 PM"; anything else as it is. */
fun AppFormatter.time12(hhmm: String): String = runCatching { time12(LocalTime.parse(hhmm.trim().padStart(5, '0'))) }.getOrDefault(digits(hhmm))

/** Dawn, morning, noon, afternoon, evening or night, with its sign. */
@Composable
fun partOfDay(t: LocalTime): String = when (t.hour) {
    in 4..5 -> "🌅 " + stringResource(R.string.st_dawn)
    in 6..11 -> "☀️ " + stringResource(R.string.st_morning)
    in 12..14 -> "🌤 " + stringResource(R.string.st_noon)
    in 15..17 -> "🌇 " + stringResource(R.string.st_afternoon)
    in 18..19 -> "🌆 " + stringResource(R.string.st_evening)
    else -> "🌙 " + stringResource(R.string.st_night)
}

private val DEFAULT_PRESETS = listOf(6 to 0, 8 to 0, 9 to 0, 13 to 0, 14 to 0, 17 to 0, 19 to 0, 21 to 0, 22 to 30).map { (h, m) -> TimePreset(LocalTime.of(h, m)) }

/**
 * The smart clock, used everywhere a time is chosen: a 12-hour dial (or typing hour and minute), the time said or
 * written in everyday words ("রাত সাড়ে ৯টা", "8:15 pm"), ready times for the part of the day ([presets]; e.g. meals
 * for medicines), "in 15 minutes / 1 hour" when [relative], and ±5 minutes. [extra] adds buttons beside Cancel.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmartTimeDialog(
    title: String,
    initial: LocalTime,
    onPick: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
    presets: List<TimePreset>? = null,
    relative: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    val f = LocalAppFormatter.current
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
    var typing by rememberSaveable { mutableStateOf(false) }
    var words by rememberSaveable { mutableStateOf("") }
    var notUnderstood by rememberSaveable { mutableStateOf(false) }
    val now = LocalTime.of(state.hour, state.minute)
    fun set(t: LocalTime) { state.hour = t.hour; state.minute = t.minute }
    fun understand(text: String) {
        words = text
        val t = SmartRules.time(SpokenNumbers.normalize(text))
        notUnderstood = text.isNotBlank() && t == null
        t?.let(::set)
    }
    val ext = LiforaThemeExtras.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassCard(
            Modifier.padding(16.dp).widthIn(max = 460.dp).fillMaxWidth(),
            strong = true, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) {
            Column(Modifier.heightIn(max = 720.dp).verticalScroll(rememberScrollState())) {
                // Header: what is being set, and the time chosen in words.
                Column(
                    Modifier.fillMaxWidth().background(Brush.linearGradient(ext.accentGradient.map { it.copy(alpha = 0.9f) })).padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Schedule, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                        com.lifora.core.designsystem.component.ActionIcon(
                            if (typing) Icons.Outlined.Schedule else Icons.Outlined.Keyboard, stringResource(if (typing) R.string.st_dial else R.string.st_type),
                            { typing = !typing }, tint = Color.White,
                        )
                    }
                    AnimatedContent(now, transitionSpec = { fadeIn().togetherWith(fadeOut()) }, label = "time") { t ->
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(f.time12(t), style = MaterialTheme.typography.displaySmall, color = Color.White, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(10.dp))
                            Text(partOfDay(t), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(bottom = 6.dp))
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Say it or write it.
                    LiforaTextField(
                        words, ::understand, stringResource(R.string.st_smart_hint),
                        trailing = { VoiceMic { heard -> understand(heard) } },
                        supporting = if (notUnderstood) stringResource(R.string.st_not_understood) else null,
                        isError = notUnderstood,
                    )
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (typing) {
                            androidx.compose.runtime.key(now.hour, now.minute) { ClockField(now, ::set) }
                        } else {
                            TimePicker(
                                state,
                                colors = TimePickerDefaults.colors(
                                    clockDialColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    periodSelectorSelectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            )
                        }
                    }
                    // Fine-tune and "from now".
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                        AssistChip(onClick = { set(now.minusMinutes(5)) }, label = { Text(f.digits("−5")) })
                        AssistChip(onClick = { set(now.plusMinutes(5)) }, label = { Text(f.digits("+5")) })
                        listOf(0, 15, 30, 45).forEach { m ->
                            FilterChip(now.minute == m, { set(now.withMinute(m)) }, label = { Text(f.digits(":%02d".format(m))) })
                        }
                    }
                    if (relative) {
                        Text(stringResource(R.string.st_from_now), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(15L, 30L, 60L, 120L).forEach { m ->
                                AssistChip(
                                    onClick = { set(LocalTime.now().plusMinutes(m).withSecond(0).withNano(0)) },
                                    label = { Text(if (m < 60) stringResource(R.string.st_in_minutes, f.number(m)) else stringResource(R.string.st_in_hours, f.number(m / 60))) },
                                )
                            }
                        }
                    }
                    Text(stringResource(R.string.st_quick), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        (presets ?: DEFAULT_PRESETS).forEach { p ->
                            FilterChip(
                                now == p.time, { set(p.time) },
                                label = { Text((p.label ?: partOfDay(p.time).substringBefore(' ')) + " " + f.time12(p.time)) },
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        extra()
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                        GradientButton(stringResource(R.string.action_save), { onPick(now) })
                    }
                }
            }
        }
    }
}

/** A tappable time ("⏰ 9:30 PM") that opens the smart clock. [hhmm] is "HH:mm" or empty. */
@Composable
fun TimeField(label: String, hhmm: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, presets: List<TimePreset>? = null) {
    val f = LocalAppFormatter.current
    var open by rememberSaveable { mutableStateOf(false) }
    val t = runCatching { LocalTime.parse(hhmm.trim().padStart(5, '0')) }.getOrNull()
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClickLabel = label) { open = true }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Schedule, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(t?.let { f.time12(it) + "  ·  " + partOfDay(it) } ?: stringResource(R.string.st_choose), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (open) {
        SmartTimeDialog(label, t ?: LocalTime.of(9, 0), onPick = { onChange("%02d:%02d".format(it.hour, it.minute)); open = false }, onDismiss = { open = false }, presets = presets)
    }
}

/**
 * Several times of day as chips ("⏰ 8:00 AM ✕", "+ Add time"), each opening the smart clock. [times] are "HH:mm",
 * kept sorted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimesEditor(title: String, times: List<String>, onChange: (List<String>) -> Unit, presets: List<TimePreset>? = null) {
    val f = LocalAppFormatter.current
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    fun parse(s: String) = runCatching { LocalTime.parse(s.trim().padStart(5, '0')) }.getOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            times.forEachIndexed { i, s ->
                InputChip(
                    selected = true, onClick = { editing = i },
                    label = { Text("⏰ " + f.time12(s)) },
                    trailingIcon = {
                        Text("✕", modifier = Modifier.clickable(onClickLabel = stringResource(R.string.st_remove)) { onChange(times.filterIndexed { j, _ -> j != i }) }.padding(4.dp))
                    },
                )
            }
            AssistChip(onClick = { editing = -1 }, label = { Text("＋ " + stringResource(R.string.st_add_time)) })
        }
    }
    editing?.let { i ->
        val start = times.getOrNull(i)?.let(::parse) ?: LocalTime.of(9, 0)
        SmartTimeDialog(
            stringResource(R.string.st_add_time), start, presets = presets,
            onPick = { t ->
                val v = "%02d:%02d".format(t.hour, t.minute)
                val next = if (i >= 0) times.mapIndexed { j, s -> if (j == i) v else s } else times + v
                onChange(next.distinct().sortedBy { parse(it) ?: LocalTime.MIDNIGHT })
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}
