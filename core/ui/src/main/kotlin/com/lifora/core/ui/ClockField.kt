package com.lifora.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lifora.core.common.Digits
import java.time.LocalTime

/**
 * Hour and minute as two separate boxes with ▲▼ and AM / PM. Unlike the platform's time input, clearing the minute box
 * never sends the cursor back to the hour: each box keeps focus until you move on yourself.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClockField(time: LocalTime, onChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    val pm = time.hour >= 12
    val h12 = (time.hour % 12).let { if (it == 0) 12 else it }
    var hourText by rememberSaveable { mutableStateOf(h12.toString()) }
    var minuteText by rememberSaveable { mutableStateOf("%02d".format(time.minute)) }
    fun set(h: Int, m: Int, isPm: Boolean) {
        val hh = (h.coerceIn(1, 12) % 12) + if (isPm) 12 else 0
        onChange(LocalTime.of(hh, m.coerceIn(0, 59)))
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(onClick = { val h = if (h12 == 12) 1 else h12 + 1; hourText = h.toString(); set(h, time.minute, pm) }) { Text("▲") }
                OutlinedTextField(
                    value = hourText,
                    onValueChange = { v ->
                        val d = Digits.toLatin(v).filter { it.isDigit() }.take(2)
                        hourText = d
                        d.toIntOrNull()?.takeIf { it in 1..12 }?.let { set(it, time.minute, pm) }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = Modifier.width(84.dp),
                    label = { Text(stringResource(R.string.clock_hour)) },
                )
                TextButton(onClick = { val h = if (h12 == 1) 12 else h12 - 1; hourText = h.toString(); set(h, time.minute, pm) }) { Text("▼") }
            }
            Text(":", style = MaterialTheme.typography.headlineMedium)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(onClick = { val m = (time.minute + 1) % 60; minuteText = "%02d".format(m); set(h12, m, pm) }) { Text("▲") }
                OutlinedTextField(
                    value = minuteText,
                    onValueChange = { v ->
                        // Empty is allowed while typing: the cursor stays here.
                        val d = Digits.toLatin(v).filter { it.isDigit() }.take(2)
                        minuteText = d
                        d.toIntOrNull()?.takeIf { it in 0..59 }?.let { set(h12, it, pm) }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.width(84.dp),
                    label = { Text(stringResource(R.string.clock_minute)) },
                )
                TextButton(onClick = { val m = (time.minute + 59) % 60; minuteText = "%02d".format(m); set(h12, m, pm) }) { Text("▼") }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(!pm, { set(h12, time.minute, false) }, label = { Text("AM") })
                FilterChip(pm, { set(h12, time.minute, true) }, label = { Text("PM") })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 15, 30, 45).forEach { m ->
                FilterChip(time.minute == m, { minuteText = "%02d".format(m); set(h12, m, pm) }, label = { Text(":" + "%02d".format(m)) })
            }
        }
    }
}

/** A dialog around [ClockField]. [extra] adds buttons beside Cancel (e.g. "Off"). */
@Composable
fun ClockDialog(title: String, initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit, extra: @Composable () -> Unit = {}) {
    var t by rememberSaveable { mutableStateOf(initial.toString()) }
    val time = runCatching { LocalTime.parse(t) }.getOrDefault(initial)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { ClockField(time, { t = it.toString() }) },
        confirmButton = { TextButton(onClick = { onPick(time) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = {
            Row {
                extra()
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}
