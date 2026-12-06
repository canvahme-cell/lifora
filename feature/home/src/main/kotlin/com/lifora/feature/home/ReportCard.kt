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
import kotlinx.coroutines.launch

@Serializable data object ReportCardRoute

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportCardViewModel @Inject constructor(
    records: RecordRepository,
    txns: TransactionRepository,
    habits: HabitRepository,
    finance: FinanceRepository,
    private val assistant: com.lifora.core.ai.AssistantRepository,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()

    /** The AI's short Bangla summary of the shown period: null = not asked, "…" = working, "!" = failed. */
    val summary = MutableStateFlow<String?>(null)

    fun summarize(heading: String, lines: List<Pair<String, String>>) = viewModelScope.launch {
        summary.value = "…"
        summary.value = runCatching {
            val system = """
                You write a short, warm month-end summary in Bangla for a personal life and money app in Bangladesh.
                Use only the numbers given. 4 to 6 short lines: how money went (spent, earned, saved, top spending), tasks and
                habits, and one practical, kind suggestion for next month. No headings, no English, no made-up facts.
            """.trimIndent()
            assistant.complete(system, heading + "\n" + lines.joinToString("\n") { "${it.first}: ${it.second}" }, com.lifora.core.ai.AiTask.ASSISTANT).trim()
        }.getOrElse { "!" }
    }
    val month = MutableStateFlow(YearMonth.now().minusMonths(1))
    /** Whole-year report instead of one month. */
    val yearMode = MutableStateFlow(false)
    val catalog = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, com.lifora.core.data.finance.FinanceCatalog())
    init { viewModelScope.launch { combine(month, yearMode) { _, _ -> }.collect { summary.value = null } } }

    val report: StateFlow<LifeReport?> = combine(month, yearMode) { m, y -> m to y }.flatMapLatest { (m, y) ->
        val start = if (y) YearMonth.of(m.year, 1) else m
        val end = if (y) YearMonth.of(m.year + 1, 1) else m.plusMonths(1)
        val from = start.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = end.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        combine(records.observeKinds(listOf(RecordKind.TASK, RecordKind.HABIT, RecordKind.JOURNAL, RecordKind.NOTE, RecordKind.IDEA)), txns.observeRange(from, to), habits.checks(), finance.catalog) { r, t, h, cat ->
            val toBase: (com.lifora.core.model.finance.Transaction) -> Long = { cat.toBase(it.amountMinor, it.currency) ?: 0 }
            if (y) LifeReports.year(m.year, r, t, h, zone, toBase) { cat.topCategoryOf(it) } else LifeReports.build(m, r, t, h, zone, toBase) { cat.topCategoryOf(it) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val MOODS = listOf("😞", "🙁", "😐", "🙂", "😄")

/** The month as a card: money in / out / kept, top spending, tasks done, habits, journal mood — save or share as a picture. */
@Composable
fun ReportCardScreen(onBack: () -> Unit, onWeekly: () -> Unit = {}, viewModel: ReportCardViewModel = hiltViewModel()) {
    val r by viewModel.report.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val yearMode by viewModel.yearMode.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val title = if (yearMode) f.number(month.year.toLong()) else f.pattern(month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), "MMMM yyyy")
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
            ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.rpt_prev), { viewModel.month.value = month.minusMonths(if (yearMode) 12 else 1) })
            ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.rpt_next), { viewModel.month.value = month.plusMonths(if (yearMode) 12 else 1) }, enabled = if (yearMode) month.year < YearMonth.now().year else month < YearMonth.now())
            ActionIcon(Icons.Outlined.Share, stringResource(R.string.rpt_share), { shareCard(context, heading, lines) }, enabled = lines.isNotEmpty())
        })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                androidx.compose.material3.FilterChip(!yearMode, { viewModel.yearMode.value = false }, label = { Text(stringResource(R.string.rpt_month)) })
                androidx.compose.material3.FilterChip(yearMode, { viewModel.yearMode.value = true }, label = { Text(stringResource(R.string.rpt_year)) })
                androidx.compose.material3.AssistChip(onClick = onWeekly, label = { Text("🗓 " + stringResource(R.string.wr_title)) })
            }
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
            val summary by viewModel.summary.collectAsStateWithLifecycle()
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 12.dp))
            com.lifora.core.designsystem.component.GlassCard(Modifier.fillMaxWidth()) {
                Text("✨ " + stringResource(R.string.rpt_ai_title), style = MaterialTheme.typography.titleMedium)
                when (val s = summary) {
                    null -> Text(stringResource(R.string.rpt_ai_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    "…" -> androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    "!" -> Text(stringResource(R.string.rpt_ai_fail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    else -> Text(s, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = { viewModel.summarize(heading, lines) }, enabled = lines.isNotEmpty() && summary != "…") {
                        Text(stringResource(if (summary == null || summary == "!") R.string.rpt_ai_btn else R.string.rpt_ai_again))
                    }
                    summary?.takeIf { it.length > 2 }?.let { s ->
                        ActionIcon(Icons.Outlined.Share, stringResource(R.string.rpt_share), {
                            runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, heading + "\n\n" + s), null)) }
                        })
                    }
                }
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
