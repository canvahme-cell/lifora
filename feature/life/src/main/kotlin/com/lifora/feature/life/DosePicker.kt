package com.lifora.feature.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lifora.core.model.records.Dose
import com.lifora.core.model.records.Medicine
import java.time.LocalDate
import java.time.ZoneId

private val UNITS = listOf("tablet", "capsule", "spoon", "ml", "drop", "puff", "injection")
private val DAYS = listOf(3, 5, 7, 10, 14, 30, 0) // 0 = keeps going

internal fun unitLabel(u: String) = when (u) {
    "tablet" -> R.string.dose_u_tablet
    "capsule" -> R.string.dose_u_capsule
    "spoon" -> R.string.dose_u_spoon
    "ml" -> R.string.dose_u_ml
    "drop" -> R.string.dose_u_drop
    "puff" -> R.string.dose_u_puff
    else -> R.string.dose_u_injection
}

/**
 * Buttons instead of typing "1+0+1": how much in the morning, at noon and at night (½ steps), what it is (tablet,
 * spoon…), before or after food, and for how many days. Reminder times follow the chosen times of day.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun DosePicker(m: Medicine, startAt: Long?, onChange: (Medicine) -> Unit) {
    val amounts = m.amounts.takeIf { it.size == 3 } ?: Dose.parse(m.frequency).ifEmpty { listOf(0.0, 0.0, 0.0) }
    fun setAmounts(a: List<Double>) = onChange(m.copy(amounts = a, frequency = Dose.frequency(a), times = if (m.remind) Dose.times(a) else m.times))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(R.string.dose_morning to "🌅", R.string.dose_noon to "☀️", R.string.dose_night to "🌙").forEachIndexed { i, (label, emoji) ->
                val v = amounts[i]
                val on = v > 0
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("$emoji " + stringResource(label), style = MaterialTheme.typography.labelMedium)
                    Text(Dose.amount(v), style = MaterialTheme.typography.headlineSmall, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Row {
                        TextButton(onClick = { setAmounts(amounts.mapIndexed { j, x -> if (j == i) (x - 0.5).coerceAtLeast(0.0) else x }) }, enabled = on) { Text("−") }
                        TextButton(onClick = { setAmounts(amounts.mapIndexed { j, x -> if (j == i) (x + if (x == 0.0) 1.0 else 0.5).coerceAtMost(5.0) else x }) }) { Text("+") }
                    }
                }
            }
        }
        if (amounts.any { it > 0 }) {
            Text(
                Dose.frequency(amounts) + (if (m.unit.isNotEmpty()) " " + stringResource(unitLabel(m.unit)) else "") +
                    when (m.meal) { "before" -> " · " + stringResource(R.string.dose_before); "after" -> " · " + stringResource(R.string.dose_after); "empty" -> " · " + stringResource(R.string.dose_empty); else -> "" },
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UNITS.forEach { u -> FilterChip(m.unit == u, { onChange(m.copy(unit = if (m.unit == u) "" else u)) }, label = { Text(stringResource(unitLabel(u))) }) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("before" to R.string.dose_before, "after" to R.string.dose_after, "empty" to R.string.dose_empty).forEach { (k, l) ->
                FilterChip(m.meal == k, { onChange(m.copy(meal = if (m.meal == k) "" else k)) }, label = { Text(stringResource(l)) })
            }
        }
        Text(stringResource(R.string.health_med_days), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val zone = ZoneId.systemDefault()
            val start = startAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: LocalDate.now()
            DAYS.forEach { n ->
                val label = if (n == 0) stringResource(R.string.dose_ongoing) else stringResource(R.string.dose_days, n)
                FilterChip(m.days == label, {
                    onChange(m.copy(days = label, until = if (n == 0) null else start.plusDays(n.toLong() - 1).atStartOfDay(zone).toInstant().toEpochMilli()))
                }, label = { Text(label) })
            }
        }
    }
}
