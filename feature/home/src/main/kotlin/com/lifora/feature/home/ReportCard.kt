package com.lifora.feature.home

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.records.LifeReport
import com.lifora.core.model.records.LifeReports
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import java.io.File
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

@Serializable data object ReportCardRoute

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportCardViewModel @Inject constructor(
    records: RecordRepository,
    txns: TransactionRepository,
    habits: HabitRepository,
    finance: FinanceRepository,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    val month = MutableStateFlow(YearMonth.now().minusMonths(1))
    val catalog = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, com.lifora.core.data.finance.FinanceCatalog())
    val report: StateFlow<LifeReport?> = month.flatMapLatest { m ->
        val from = m.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = m.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        combine(records.observeKinds(listOf(RecordKind.TASK, RecordKind.HABIT, RecordKind.JOURNAL, RecordKind.NOTE, RecordKind.IDEA)), txns.observeRange(from, to), habits.checks(), finance.catalog) { r, t, h, cat ->
            LifeReports.build(m, r, t, h, zone, { cat.toBase(it.amountMinor, it.currency) ?: 0 }, { cat.topCategoryOf(it) })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val MOODS = listOf("😞", "🙁", "😐", "🙂", "😄")

/** The month as a card: money in / out / kept, top spending, tasks done, habits, journal mood — save or share as a picture. */
@Composable
fun ReportCardScreen(onBack: () -> Unit, viewModel: ReportCardViewModel = hiltViewModel()) {
    val r by viewModel.report.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val title = f.pattern(month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), "MMMM yyyy")
    val rep = r
    val lines = if (rep == null) emptyList() else listOf(
        stringResource(R.string.rpt_spent) to f.money(rep.spent),
        stringResource(R.string.rpt_earned) to f.money(rep.earned),
        stringResource(R.string.rpt_saved) to f.money(rep.saved),
        stringResource(R.string.rpt_top) to (rep.topCategoryId?.let { cat.categoryById[it]?.label() } ?: "—"),
        stringResource(R.string.rpt_tasks) to "${f.number(rep.tasksDone.toLong())} (${f.number(rep.taskRate.toLong())}%)",
        stringResource(R.string.rpt_habits) to "${f.number(rep.habitRate.toLong())}%",
        stringResource(R.string.rpt_journal) to (f.number(rep.journalDays.toLong()) + (rep.avgMood?.let { " · " + MOODS[(it.toInt() - 1).coerceIn(0, 4)] } ?: "")),
        stringResource(R.string.rpt_notes) to f.number(rep.notes.toLong()),
    )
    val heading = stringResource(R.string.rpt_heading, title)
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.rpt_title), onBack = onBack, backDescription = stringResource(R.string.rpt_back), actions = {
            ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.rpt_prev), { viewModel.month.value = month.minusMonths(1) })
            ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.rpt_next), { viewModel.month.value = month.plusMonths(1) }, enabled = month < YearMonth.now())
            ActionIcon(Icons.Outlined.Share, stringResource(R.string.rpt_share), { shareCard(context, heading, lines) }, enabled = lines.isNotEmpty())
        })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Column(
                Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF6366F1), Color(0xFF06B6D4))), RoundedCornerShape(28.dp)).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(heading, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                lines.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(k, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.weight(1f))
                        Text(v, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.End)
                    }
                }
                Text("Lifora", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

/** Draws the card as a picture (made on the phone) and opens Android's share sheet (Save to gallery, WhatsApp…). */
private fun shareCard(context: Context, heading: String, lines: List<Pair<String, String>>) {
    val w = 1080
    val h = 360 + lines.size * 96
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val bg = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF6366F1.toInt(), 0xFF06B6D4.toInt(), Shader.TileMode.CLAMP) }
    c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 64f, 64f, bg)
    val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 64f; isFakeBoldText = true }
    val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDDFFFFFF.toInt(); textSize = 44f }
    val value = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 48f; isFakeBoldText = true; textAlign = Paint.Align.RIGHT }
    c.drawText(heading, 72f, 150f, white)
    lines.forEachIndexed { i, (k, v) ->
        val y = 270f + i * 96
        c.drawText(k, 72f, y, soft)
        c.drawText(v, w - 72f, y, value)
    }
    c.drawText("Lifora", 72f, h - 50f, soft)
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "life-report.png")
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }
}
