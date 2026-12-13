package com.lifora.feature.life

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.Dose
import com.lifora.core.model.records.DoseLogData
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.HealthType
import com.lifora.core.model.records.HealthTypes
import com.lifora.core.model.records.MedCourse
import com.lifora.core.model.records.Medicine
import com.lifora.core.model.records.Record
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.time12
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.DeleteOutline
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Every dose planned today, for the whole family, with Taken / Skip right here. */
@Composable
internal fun TodayDosesCard(all: List<Record>, logs: List<Pair<Long, DoseLogData>>, cat: FinanceCatalog, onDose: (Record, Medicine, String, Boolean, Long) -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val now = System.currentTimeMillis()
    val doses = all.flatMap { r ->
        val d = runCatching { r.typed<HealthData>() }.getOrNull() ?: return@flatMap emptyList()
        d.medicines.filter { it.name.isNotBlank() && (it.remind || it.amounts.any { a -> a > 0 }) }.flatMap { m ->
            val mine = MedCourse.logsFor(logs, r.id, m.name).filter { (at, l) -> Instant.ofEpochMilli(l.scheduledAt ?: at).atZone(zone).toLocalDate() == today }
            MedCourse.planned(m, r.startAt, today, today, zone).sortedBy { it.slot }.map { pd ->
                // The answer for this dose's own time slot (doses can be answered in any order).
                Triple(r to m, pd, mine.firstOrNull { (_, l) -> l.slot == pd.slot }?.second)
            }
        }
    }.sortedBy { it.second.slot }
    if (doses.isEmpty()) return
    val taken = doses.count { it.third != null && !it.third!!.skipped }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💊 " + stringResource(R.string.hx_today), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(f.number(taken.toLong()) + "/" + f.number(doses.size.toLong()), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        doses.forEach { (rm, pd, ans) ->
            val (r, m) = rm
            val who = r.personId?.let { cat.personById[it]?.name }
            val at = pd.at(zone)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.digits(pd.slot), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(52.dp), color = if (ans == null && at + MedCourse.GRACE_MS < now) ext.expense else MaterialTheme.colorScheme.onSurface)
                Column(Modifier.weight(1f)) {
                    Text(m.name + " · " + f.digits(Dose.amount(pd.amount)), style = MaterialTheme.typography.bodyMedium)
                    if (who != null) Text(who, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    ans != null && !ans.skipped -> Text("✓", color = ext.income, style = MaterialTheme.typography.titleMedium)
                    ans != null -> Text("⏭", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> {
                        TextButton(onClick = { onDose(r, m, pd.slot, true, at) }) { Text(stringResource(R.string.md_skip)) }
                        TextButton(onClick = { onDose(r, m, pd.slot, false, at) }) { Text(stringResource(R.string.md_take)) }
                    }
                }
            }
        }
    }
}

/**
 * The family's doses on a timeline for any day: the week strip on top (a dot on days with doses), then each dose
 * with its time, medicine and amount, who it is for, and its state — next, coming, taken, skipped or missed. Taken /
 * Skip by button or by swiping the card.
 */
@Composable
internal fun DoseScheduleCard(all: List<Record>, logs: List<Pair<Long, DoseLogData>>, cat: FinanceCatalog, onDose: (Record, Medicine, String, Boolean, Long) -> Unit) {
    val f = LocalAppFormatter.current
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val dayState = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableLongStateOf(today.toEpochDay()) }
    val day = LocalDate.ofEpochDay(dayState.longValue)
    val now = System.currentTimeMillis()
    val meds = all.flatMap { r ->
        runCatching { r.typed<HealthData>() }.getOrNull()?.medicines.orEmpty().filter { it.name.isNotBlank() && (it.remind || it.amounts.any { a -> a > 0 }) }.map { r to it }
    }
    if (meds.isEmpty()) return
    val weekStart = day.minusDays(7)
    val marks = (0..14L).map { weekStart.plusDays(it) }.associateWith { d -> meds.sumOf { (r, m) -> MedCourse.planned(m, r.startAt, d, d, zone).size } }
    val doses = meds.flatMap { (r, m) ->
        val mine = MedCourse.logsFor(logs, r.id, m.name).filter { (at, l) -> Instant.ofEpochMilli(l.scheduledAt ?: at).atZone(zone).toLocalDate() == day }
        MedCourse.planned(m, r.startAt, day, day, zone).map { pd -> Triple(r to m, pd, mine.firstOrNull { (_, l) -> l.slot == pd.slot }?.second) }
    }.sortedBy { it.second.at(zone) }
    val statuses = com.lifora.core.model.agenda.RailMath.statuses(
        doses.map { (_, pd, ans) -> com.lifora.core.model.agenda.RailInput(pd.at(zone), done = ans != null && !ans.skipped, skipped = ans?.skipped == true) }, now, MedCourse.GRACE_MS,
    )
    val takeWord = stringResource(R.string.md_take)
    val skipWord = stringResource(R.string.md_skip)
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Text("🗓 " + stringResource(R.string.hx_schedule), style = MaterialTheme.typography.titleMedium)
        com.lifora.core.ui.WeekStrip(day, marks, { dayState.longValue = it.toEpochDay() })
        com.lifora.core.ui.TimelineRail(
            doses.mapIndexed { i, (rm, pd, ans) ->
                val (r, m) = rm
                val at = pd.at(zone)
                val open = ans == null && day <= today
                val take = com.lifora.core.ui.RailAction(takeWord) { onDose(r, m, pd.slot, false, at) }
                val skip = com.lifora.core.ui.RailAction(skipWord) { onDose(r, m, pd.slot, true, at) }
                com.lifora.core.ui.RailEntry(
                    "${r.id}${m.name}${pd.slot}", at, f.pattern(at, "h:mm a"), m.name,
                    subtitle = listOfNotNull(f.digits(Dose.amount(pd.amount)), r.personId?.let { cat.personById[it]?.name }).joinToString(" · "),
                    status = statuses[i], emoji = "💊",
                    actions = if (open) listOf(take, skip) else emptyList(),
                    swipeRight = take.takeIf { open }, swipeLeft = skip.takeIf { open },
                )
            },
            Modifier.padding(top = 8.dp), now = now, showNow = day == today, empty = stringResource(R.string.hx_no_doses),
        )
    }
}

/** Medicines that run out within a week (counted stock at the planned rate), with one tap to put them all on the bazar list. */
@Composable
internal fun RefillCard(all: List<Record>, onRefill: (List<Pair<Record, Medicine>>) -> Unit) {
    val f = LocalAppFormatter.current
    val today = LocalDate.now()
    val soon = all.flatMap { r ->
        runCatching { r.typed<HealthData>() }.getOrNull()?.medicines.orEmpty()
            .filter { m -> (m.until == null || Instant.ofEpochMilli(m.until!!).atZone(ZoneId.systemDefault()).toLocalDate() >= today) && (m.daysLeft()?.let { it <= 7 } ?: false) }
            .map { r to it }
    }
    if (soon.isEmpty()) return
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Text("⚠️ " + stringResource(R.string.hx_refill, f.number(soon.size.toLong())), style = MaterialTheme.typography.titleSmall, color = LiforaThemeExtras.colors.expense)
        soon.forEach { (_, m) -> Text("• " + m.name + " — " + stringResource(R.string.med_stock_days, m.daysLeft() ?: 0), style = MaterialTheme.typography.bodySmall) }
        TextButton(onClick = { onRefill(soon) }) { Text("🛒 " + stringResource(R.string.hx_refill_all)) }
    }
}

/**
 * A report to show the doctor, for one person: current medicines with how regularly they were taken (last 30 days),
 * recent tests with results and normal ranges, visits, vaccines and the latest measurements. Shared as a PDF.
 */
internal fun shareDoctorReport(context: Context, person: String, records: List<Record>, logs: List<Pair<Long, DoseLogData>>, date: (Long) -> String, t: (Int) -> String) {
    val doc = PdfDocument()
    var pageNo = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
    var c = page.canvas
    val p = Paint().apply { textSize = 11f; isAntiAlias = true }
    val b = Paint(p).apply { isFakeBoldText = true; textSize = 13f }
    val h = Paint(p).apply { isFakeBoldText = true; textSize = 18f }
    var y = 50f
    fun line(text: String, paint: Paint = p, x: Float = 40f, step: Float = 15f) {
        if (y > 805) {
            doc.finishPage(page); pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create()); c = page.canvas; y = 50f
        }
        c.drawText(text.take(110), x, y, paint); y += step
    }
    line(t(R.string.hx_report_title) + " — " + person, h, step = 22f)
    line(date(System.currentTimeMillis()), p, step = 20f)
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val typed = records.map { it to (runCatching { it.typed<HealthData>() }.getOrNull() ?: HealthData()) }
    val meds = typed.flatMap { (r, d) -> d.medicines.filter { it.name.isNotBlank() }.map { r to it } }
        .filter { (_, m) -> m.until == null || m.until!! >= LocalDate.now(zone).minusDays(30).atStartOfDay(zone).toInstant().toEpochMilli() }
    if (meds.isNotEmpty()) {
        line(t(R.string.health_medicines), b, step = 18f)
        meds.forEach { (r, m) ->
            val s = MedCourse.summary(m, r.startAt, MedCourse.logsFor(logs, r.id, m.name), now, zone)
            val freq = m.amounts.takeIf { it.isNotEmpty() }?.let { Dose.frequency(it) } ?: m.frequency
            line("• " + listOf(m.name, m.dose, freq, m.meal).filter { it.isNotBlank() }.joinToString("  "), x = 48f)
            line(listOfNotNull(
                t(R.string.md_started) + " " + date(s.startDay.atStartOfDay(zone).toInstant().toEpochMilli()),
                s.endDay?.let { t(R.string.md_ends) + " " + date(it.atStartOfDay(zone).toInstant().toEpochMilli()) },
                s.adherence?.let { t(R.string.md_regular) + " $it% (" + s.taken + "/" + s.dueSoFar + ")" },
            ).joinToString("   "), x = 62f)
        }
        y += 6f
    }
    val tests = typed.flatMap { (r, d) -> d.tests.filter { it.done && it.name.isNotBlank() }.map { (it.date ?: r.startAt ?: r.createdAt) to it } }.sortedByDescending { it.first }.take(15)
    if (tests.isNotEmpty()) {
        line(t(R.string.health_tests), b, step = 18f)
        tests.forEach { (at, x) -> line("• " + date(at) + "   " + x.name + ": " + x.result + " " + x.unit + (if (x.range.isNotBlank()) "  (" + x.range + ")" else ""), x = 48f) }
        y += 6f
    }
    val visits = typed.filter { HealthTypes.of(it.second) == HealthType.VISIT }.sortedByDescending { it.first.startAt ?: it.first.createdAt }.take(8)
    if (visits.isNotEmpty()) {
        line(t(R.string.hh_tab_visits).dropWhile { !it.isLetter() }, b, step = 18f)
        visits.forEach { (r, d) -> line("• " + date(r.startAt ?: r.createdAt) + "   " + listOf(r.title, d.diagnosis, d.doctor).filter { it.isNotBlank() }.joinToString(" · "), x = 48f) }
        y += 6f
    }
    val vaccines = typed.flatMap { (_, d) -> d.vaccines }
    if (vaccines.isNotEmpty()) {
        line(t(R.string.health_vaccines), b, step = 18f)
        vaccines.forEach { v -> line("• " + v.name + listOfNotNull(v.givenAt?.let { "  " + date(it) }, v.nextDueAt?.let { "  → " + date(it) }).joinToString(""), x = 48f) }
        y += 6f
    }
    val vitals = typed.flatMap { (_, d) -> d.vitals }.sortedByDescending { it.at }.distinctBy { it.type }
    if (vitals.isNotEmpty()) {
        line(t(R.string.hx_vitals), b, step = 18f)
        vitals.forEach { v -> line("• " + v.type.name + ": " + (v.value2?.let { "${v.value.toInt()}/${it.toInt()}" } ?: "%.1f".format(v.value)) + "   " + date(v.at), x = 48f) }
    }
    line("")
    line(t(R.string.health_disclaimer), Paint(p).apply { textSize = 9f })
    doc.finishPage(page)
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "doctor-report.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    runCatching {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
}

/** "Report for the doctor": a quiet card at the end of a list, not at the top of the page. */
@Composable
internal fun DoctorReportCard(onShare: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onShare, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("📄", style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hx_report), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.hx_report_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * A medicine as a card: its name with a status chip (taking / finished), the amount, "⏰ 8:15 PM | twice a day",
 * "📅 ongoing" or the last day, stock, and ✏️ open / 🗑 remove.
 */
@Composable
internal fun MedicineCard(rec: Record, m: Medicine, own: Boolean, active: Boolean, onOpen: () -> Unit, onDelete: (() -> Unit)?) {
    val f = LocalAppFormatter.current
    val confirmState = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💊", style = MaterialTheme.typography.titleLarge)
            androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                    androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                    com.lifora.core.ui.StatusChip(
                        if (active) com.lifora.core.model.agenda.RailStatus.NEXT else com.lifora.core.model.agenda.RailStatus.DONE,
                        stringResource(if (active) R.string.hh_active else R.string.hh_done),
                    )
                }
                val amount = m.amounts.withIndex().filter { it.value > 0 }.map { it.value }.firstOrNull()
                if (m.dose.isNotBlank() || amount != null) Text(listOfNotNull(amount?.let { f.digits(Dose.amount(it)) }, m.dose.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                val freq = m.amounts.takeIf { it.isNotEmpty() }?.let { Dose.frequency(it) } ?: m.frequency
                val times = m.times.joinToString(", ") { t -> f.time12(t) }
                if (times.isNotBlank() || freq.isNotBlank()) Text(listOfNotNull(times.ifBlank { null }?.let { "⏰ $it" }, freq.ifBlank { null }).joinToString(" | "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("📅 " + (m.until?.let { stringResource(R.string.hx_until, f.date(it)) } ?: stringResource(R.string.hx_ongoing)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!own) Text(rec.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                m.stock?.let { s ->
                    Text(
                        stringResource(R.string.med_stock_line, Dose.amount(s), m.daysLeft()?.let { stringResource(R.string.med_stock_days, it) }.orEmpty()),
                        style = MaterialTheme.typography.labelMedium, color = if (com.lifora.core.model.records.MedStock.low(m)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            com.lifora.core.designsystem.component.ActionIcon(androidx.compose.material.icons.Icons.Outlined.Create, stringResource(R.string.hx_edit), onOpen)
            onDelete?.let { com.lifora.core.designsystem.component.ActionIcon(androidx.compose.material.icons.Icons.Outlined.DeleteOutline, stringResource(R.string.hx_delete), { confirmState.value = true }) }
        }
    }
    if (confirmState.value && onDelete != null) com.lifora.core.ui.ConfirmDialog(stringResource(R.string.hx_delete) + "?", m.name, stringResource(R.string.hx_delete), onDelete, { confirmState.value = false })
}

/** The log book: answered doses of the last two weeks on the timeline (taken green, skipped grey), newest first. */
@Composable
internal fun LogBookCard(all: List<Record>, logs: List<Pair<Long, DoseLogData>>, cat: FinanceCatalog) {
    val f = LocalAppFormatter.current
    val since = System.currentTimeMillis() - 14 * 86_400_000L
    val byId = all.associateBy { it.id }
    val recent = logs.filter { it.first >= since }.sortedByDescending { it.first }.take(40)
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Text("📒 " + stringResource(R.string.hx_logbook), style = MaterialTheme.typography.titleMedium)
        com.lifora.core.ui.TimelineRail(
            recent.map { (at, l) ->
                val who = byId[l.recordId]?.personId?.let { cat.personById[it]?.name }
                com.lifora.core.ui.RailEntry(
                    "$at${l.recordId}${l.medicine}${l.slot}", at, f.pattern(at, "d MMM, h:mm a"), l.medicine,
                    subtitle = listOfNotNull(l.slot.ifBlank { null }?.let { f.digits(it) }, who).joinToString(" · "),
                    status = if (l.skipped) com.lifora.core.model.agenda.RailStatus.SKIPPED else com.lifora.core.model.agenda.RailStatus.DONE, emoji = "💊",
                )
            },
            Modifier.padding(top = 8.dp), showNow = false, empty = stringResource(R.string.hx_logbook_empty),
        )
    }
}
