package com.lifora.feature.finance

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.CashflowRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.Forecast
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import java.time.ZoneId
import java.time.format.FormatStyle
import javax.inject.Inject

@Serializable data object CashflowRoute

@HiltViewModel
class CashflowViewModel @Inject constructor(repo: CashflowRepository) : ViewModel() {
    val forecast: StateFlow<Forecast?> = repo.forecast.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** The next 30 days: a line of the expected balance, the lowest day, and the bills, income and loans that move it. */
@Composable
fun CashflowScreen(onBack: () -> Unit, viewModel: CashflowViewModel = hiltViewModel()) {
    val fc by viewModel.forecast.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    fun date(d: java.time.LocalDate) = f.date(d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), FormatStyle.MEDIUM)
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.cf_title), onBack = onBack, backDescription = stringResource(R.string.cf_back), actions = {
            InfoTip(stringResource(R.string.cf_title), stringResource(R.string.cf_info))
        })
        val forecast = fc ?: return@Column
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    val short = forecast.shortDay
                    Text(
                        if (short != null) stringResource(R.string.cf_short, date(short.date)) else stringResource(R.string.cf_ok),
                        style = MaterialTheme.typography.titleMedium, color = if (short != null) ext.expense else ext.income,
                    )
                    forecast.lowest?.let { Text(stringResource(R.string.cf_lowest, f.money(it.balance), date(it.date)), style = MaterialTheme.typography.bodyMedium) }
                    Text(stringResource(R.string.cf_daily, f.money(forecast.dailySpend)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BalanceLine(forecast, Modifier.fillMaxWidth().height(160.dp).padding(top = 12.dp))
                }
            }
            val events = forecast.days.flatMap { d -> d.events.map { d.date to it } }
            if (events.isEmpty()) item { Text(stringResource(R.string.cf_no_events), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(events) { (d, e) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.label.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge)
                        Text(date(d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (e.amountMinor > 0) "+" else "−") + f.money(kotlin.math.abs(e.amountMinor)), color = if (e.amountMinor > 0) ext.income else ext.expense, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun BalanceLine(fc: Forecast, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val zero = LiforaThemeExtras.colors.expense
    Canvas(modifier) {
        val values = fc.days.map { it.balance }
        if (values.isEmpty()) return@Canvas
        val max = maxOf(values.max(), 0L).toFloat()
        val min = minOf(values.min(), 0L).toFloat()
        val span = (max - min).takeIf { it > 0 } ?: 1f
        fun y(v: Float) = size.height - (v - min) / span * size.height
        val step = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(0f, y(v.toFloat())) else path.lineTo(i * step, y(v.toFloat())) }
        drawLine(zero.copy(alpha = 0.6f), Offset(0f, y(0f)), Offset(size.width, y(0f)), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        drawPath(path, line, style = Stroke(width = 5f))
    }
}
