package com.lifora.core.data.agenda

import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.reminders.PrayerConfig
import com.lifora.core.data.reminders.PrayerSettings
import com.lifora.core.model.agenda.Agenda
import com.lifora.core.model.agenda.AgendaItem
import com.lifora.core.model.agenda.AgendaKind
import com.lifora.core.model.agenda.AgendaStatus
import com.lifora.core.model.finance.BillEventData
import com.lifora.core.model.finance.BillEvents
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Recurring
import com.lifora.core.model.finance.Schedules
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.prayer.Prayer
import com.lifora.core.model.prayer.PrayerEvents
import com.lifora.core.model.records.AppointmentData
import com.lifora.core.model.records.DailyLog
import com.lifora.core.model.records.DoseLogData
import com.lifora.core.model.records.GoalData
import com.lifora.core.model.records.HabitData
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.MedCourse
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.StudyData
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.model.records.TenantData
import com.lifora.core.model.records.VehicleData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Everything with a time in Lifora on one line: tasks and call reminders, medicine doses, prayers and jamaats,
 * money owed both ways and repayments, bills, goals and projects, vaccines and doctor visits, appointments,
 * document expiry and warranties, habits, rent, exams, festivals, shopping trips and vehicle service.
 * Each item is coming, done or missed. Nothing new is stored: it is all read from the sections themselves.
 */
@Singleton
class AgendaRepository @Inject constructor(
    private val records: RecordRepository,
    private val ledger: LedgerRepository,
    private val planning: PlanningRepository,
    private val txns: TransactionRepository,
    private val finance: FinanceRepository,
    private val habits: HabitRepository,
    private val prayers: PrayerSettings,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) {
    private val prefs = context.getSharedPreferences("agenda", android.content.Context.MODE_PRIVATE)
    private val _showPrayers = kotlinx.coroutines.flow.MutableStateFlow(prefs.getBoolean("show_prayers", true))

    /**
     * Whether "All" includes the five prayers (the page, the Home card and the widget follow it). Prayers appear only
     * when prayer times are also turned on in Prayer; the Prayer widget has them anyway.
     */
    val showPrayers: kotlinx.coroutines.flow.StateFlow<Boolean> = _showPrayers

    fun setShowPrayers(on: Boolean) {
        prefs.edit().putBoolean("show_prayers", on).apply()
        _showPrayers.value = on
        // The What's-coming widget follows this at once (not at its next half-hourly update).
        com.lifora.core.data.reminders.refreshTodayWidget(context)
    }

    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** All items whose time falls in [from]..[to], as of [now]. */
    fun observe(from: Long, to: Long, now: Long = System.currentTimeMillis()): Flow<List<AgendaItem>> {
        val recs = records.observeKinds(
            listOf(RecordKind.TASK, RecordKind.HEALTH, RecordKind.GOAL, RecordKind.PROJECT, RecordKind.DOCUMENT, RecordKind.ASSET, RecordKind.HABIT, RecordKind.KIT, RecordKind.ACTIVITY),
        )
        val money = combine(ledger.dues, planning.recurring, txns.observeRange(from, to), finance.catalog) { d, r, t, c -> MoneyIn(d, r, t, c) }
        return combine(recs, money, prayers.config, habits.checks(60)) { all, m, pc, checks ->
            build(all, m, pc, checks, from, to, now)
        }
    }

    private data class MoneyIn(val dues: List<DueState>, val recurring: List<Recurring>, val txns: List<Transaction>, val cat: FinanceCatalog)

    private fun build(all: List<Record>, m: MoneyIn, pc: PrayerConfig, checks: Map<String, Set<Long>>, from: Long, to: Long, now: Long): List<AgendaItem> {
        val out = ArrayList<AgendaItem>()
        val byKind = all.groupBy { it.kind }
        fun inRange(t: Long) = t in from..to
        fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val today = day(now)
        val fromDay = day(from)
        val toDay = day(to)

        // ---- Tasks and call reminders (repeating ones show their next dates too).
        byKind[RecordKind.TASK].orEmpty().forEach { t ->
            val data = runCatching { t.typed<TaskData>() }.getOrDefault(TaskData())
            val kind = if (data.phone.isNotBlank()) AgendaKind.CALL else AgendaKind.TASK
            if (t.status == TaskStatus.DONE.name) {
                val at = t.doneAt ?: return@forEach
                if (inRange(at)) out += AgendaItem("task-done:${t.id}", kind, at, t.title, AgendaStatus.DONE, data.phone, refId = t.id)
                return@forEach
            }
            val due = t.dueAt ?: return@forEach
            val allDay = !data.remindAtTime
            // A task with no time is due all day: missed only after its day has passed. Overdue ones stay under Missed.
            val missed = if (allDay) day(due).isBefore(today) else due < now
            if (missed) {
                out += AgendaItem("task:${t.id}", kind, due, t.title, AgendaStatus.MISSED, data.phone, allDay, refId = t.id, open = true)
            } else {
                val at = if (allDay && day(due) == today) maxOf(due, now) else due
                if (inRange(at)) out += AgendaItem("task:${t.id}", kind, at, t.title, AgendaStatus.UPCOMING, data.phone, allDay, refId = t.id)
            }
            if (data.repeat != Repeat.NONE) {
                Agenda.occurrences(due, maxOf(from, now), to, 30) { RecordRepository.nextDue(it, data.repeat, zone) ?: it }.drop(1).forEach { at ->
                    out += AgendaItem("task:${t.id}:$at", kind, at, t.title, AgendaStatus.UPCOMING, data.phone, allDay, refId = t.id)
                }
            }
        }

        // ---- Medicine doses: planned times, answered (taken / skipped) or missed.
        val activities = byKind[RecordKind.ACTIVITY].orEmpty()
        val doseLogs = activities.filter { DailyLog.MEDICINE in it.tags }.mapNotNull { r ->
            runCatching { r.typed<DoseLogData>() }.getOrNull()?.takeIf { it.medicine.isNotBlank() }?.let { (r.startAt ?: r.createdAt) to it }
        }
        val usedLogs = HashSet<Pair<Long, DoseLogData>>()
        byKind[RecordKind.HEALTH].orEmpty().forEach { h ->
            val d = runCatching { h.typed<HealthData>() }.getOrNull() ?: return@forEach
            val who = h.personId?.let { m.cat.personById[it]?.name }.orEmpty()
            d.medicines.filter { it.name.isNotBlank() && (it.remind || it.amounts.any { a -> a > 0 }) }.forEach { med ->
                val planned = MedCourse.planned(med, h.startAt, fromDay, toDay, zone)
                val logs = MedCourse.logsFor(doseLogs, h.id, med.name)
                planned.groupBy { it.day }.forEach { (d0, doses) ->
                    val answers = logs.filter { (at, l) -> day(l.scheduledAt ?: at) == d0 }.sortedBy { it.second.scheduledAt ?: it.first }
                    doses.sortedBy { it.slot }.forEachIndexed { i, pd ->
                        val at = pd.at(zone)
                        val ans = answers.getOrNull(i)
                        val detail = com.lifora.core.model.records.Dose.amount(pd.amount) + "|" + med.unit + "|" + med.meal + "|" + who
                        when {
                            ans != null -> {
                                usedLogs += ans
                                if (inRange(ans.first)) out += AgendaItem("dose:${h.id}:${med.name}:${pd.slot}:$d0", AgendaKind.MEDICINE, ans.first, med.name,
                                    AgendaStatus.DONE, detail, refId = h.id, ref2 = med.name, ref3 = if (ans.second.skipped) "skipped" else pd.slot)
                            }
                            at + MedCourse.GRACE_MS <= now -> if (inRange(at)) out += AgendaItem("dose:${h.id}:${med.name}:${pd.slot}:$d0", AgendaKind.MEDICINE, at, med.name,
                                AgendaStatus.MISSED, detail, refId = h.id, ref2 = med.name, ref3 = pd.slot)
                            else -> if (inRange(at) || (at < from && at + MedCourse.GRACE_MS > now && from <= now)) out += AgendaItem("dose:${h.id}:${med.name}:${pd.slot}:$d0", AgendaKind.MEDICINE, maxOf(at, if (at < from) from else at), med.name,
                                AgendaStatus.UPCOMING, detail, refId = h.id, ref2 = med.name, ref3 = pd.slot)
                        }
                    }
                }
            }
            // Next visit, vaccines due.
            d.nextVisitAt?.let { v ->
                if (inRange(v)) out += AgendaItem("visit:${h.id}", AgendaKind.VISIT, v, d.doctorId?.let { m.cat.personById[it]?.name } ?: d.doctor.ifBlank { h.title },
                    if (day(v).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING, who, allDay = true, refId = h.id)
            }
            d.vaccines.forEach { v ->
                v.nextDueAt?.let { n -> if (inRange(n)) out += AgendaItem("vac:${h.id}:${v.name}", AgendaKind.VACCINE, n, v.name, if (day(n).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING, who, allDay = true, refId = h.id) }
                v.givenAt?.let { g -> if (inRange(g) && g <= now) out += AgendaItem("vacg:${h.id}:${v.name}", AgendaKind.VACCINE, g, v.name, AgendaStatus.DONE, who, allDay = true, refId = h.id) }
            }
        }
        // Older dose answers with no plan behind them.
        doseLogs.filter { it !in usedLogs && inRange(it.first) && it.second.recordId.isEmpty() }.forEach { (at, l) ->
            out += AgendaItem("dlog:$at:${l.medicine}", AgendaKind.MEDICINE, at, l.medicine, AgendaStatus.DONE, "", ref2 = l.medicine, ref3 = if (l.skipped) "skipped" else l.slot)
        }

        // ---- Prayers: times and jamaats coming; prayed (ticked) ones done; unticked ones missed if you tick prayers.
        if (pc.enabled) {
            val prayerLogs = activities.filter { DailyLog.PRAYER in it.tags }
            val ticksPrayers = prayerLogs.any { (it.startAt ?: it.createdAt) > now - 7 * 86_400_000L }
            var d = fromDay
            while (!d.isAfter(toDay)) {
                val times = prayers.times(d, pc, zone).filterKeys { it != Prayer.SUNRISE }
                val ordered = times.entries.sortedBy { it.value }
                ordered.forEachIndexed { i, (p, t) ->
                    val at = t.atZone(zone).toInstant().toEpochMilli()
                    val end = ordered.getOrNull(i + 1)?.value?.atZone(zone)?.toInstant()?.toEpochMilli() ?: (ms(d.plusDays(1)))
                    val jamaat = PrayerEvents.at(t, pc.jamaatSlot(p, d))
                    val jamaatText = jamaat?.toLocalTime()?.toString().orEmpty()
                    val logged = prayerLogs.firstOrNull { r -> p.name in r.tags && day(r.startAt ?: r.createdAt) == d }
                    when {
                        logged != null -> if (inRange(logged.startAt ?: logged.createdAt)) out += AgendaItem("prayer:$p:$d", AgendaKind.PRAYER, logged.startAt ?: logged.createdAt, p.name, AgendaStatus.DONE, jamaatText, ref2 = p.name)
                        end < now -> if (ticksPrayers && inRange(at)) out += AgendaItem("prayer:$p:$d", AgendaKind.PRAYER, at, p.name, AgendaStatus.MISSED, jamaatText, ref2 = p.name)
                        else -> {
                            if (inRange(at)) out += AgendaItem("prayer:$p:$d", AgendaKind.PRAYER, at, p.name, AgendaStatus.UPCOMING, jamaatText, ref2 = p.name)
                            jamaat?.atZone(zone)?.toInstant()?.toEpochMilli()?.let { j ->
                                if (j >= now && inRange(j)) out += AgendaItem("jamaat:$p:$d", AgendaKind.JAMAAT, j, p.name, AgendaStatus.UPCOMING, jamaatText, ref2 = p.name)
                            }
                        }
                    }
                }
                d = d.plusDays(1)
            }
        }

        // ---- Money owed both ways (by the date given), and repayments made.
        m.dues.filter { !it.settled }.forEach { s ->
            val due = s.due.dueAt ?: return@forEach
            val kind = if (s.due.direction == DueDirection.RECEIVABLE) AgendaKind.DUE_IN else AgendaKind.DUE_OUT
            val overdue = day(due).isBefore(today)
            val at = if (!overdue && day(due) == today) maxOf(due, now) else due
            if (overdue || inRange(at)) {
                out += AgendaItem("due:${s.due.id}", kind, at, m.cat.personById[s.due.personId]?.name ?: "?", if (overdue) AgendaStatus.MISSED else AgendaStatus.UPCOMING, s.due.reason,
                    allDay = true, amountMinor = s.remainingMinor, currency = s.due.currency, refId = s.due.id, ref2 = s.due.personId, open = overdue)
            }
        }
        m.txns.filter { inRange(it.occurredAt) }.forEach { t ->
            val kind = when (t.type) {
                TxnType.REPAYMENT_RECEIVED, TxnType.LOAN_TAKEN -> AgendaKind.PAYMENT_IN
                TxnType.REPAYMENT_PAID, TxnType.LOAN_GIVEN -> AgendaKind.PAYMENT_OUT
                else -> return@forEach
            }
            out += AgendaItem("pay:${t.id}", kind, t.occurredAt, t.personId?.let { m.cat.personById[it]?.name } ?: t.description, AgendaStatus.DONE, t.type.name,
                amountMinor = t.amountMinor, currency = t.currency, refId = t.dueId.orEmpty(), ref2 = t.id)
        }

        // ---- Bills and regular income: next dates coming, overdue ones missed, paid ones done.
        m.recurring.filter { !it.paused }.forEach { r ->
            val kind = if (r.type == TxnType.INCOME) AgendaKind.BILL_INCOME else AgendaKind.BILL
            if (day(r.nextDueAt).isBefore(today)) {
                out += AgendaItem("bill:${r.id}", kind, r.nextDueAt, r.name, AgendaStatus.MISSED, "", allDay = true, amountMinor = r.amountMinor, currency = r.currency, refId = r.id, open = true)
            }
            Agenda.occurrences(r.nextDueAt, ms(today), to, 24) { Schedules.next(it, r.rule, r.intervalN, zone) }
                .filter { it <= (r.endAt ?: Long.MAX_VALUE) && !day(it).isBefore(today) }
                .map { if (day(it) == today) maxOf(it, now) else it }
                .filter { inRange(it) }
                .forEach { at -> out += AgendaItem("bill:${r.id}:$at", kind, at, r.name, AgendaStatus.UPCOMING, "", allDay = true, amountMinor = r.amountMinor, currency = r.currency, refId = r.id) }
        }
        activities.filter { BillEvents.TAG in it.tags && inRange(it.startAt ?: it.createdAt) }.forEach { a ->
            val e = runCatching { a.typed<BillEventData>() }.getOrNull() ?: return@forEach
            if (e.event != BillEvents.PAID) return@forEach
            out += AgendaItem("billpaid:${a.id}", AgendaKind.BILL, a.startAt ?: a.createdAt, a.title.removePrefix("🧾 "), AgendaStatus.DONE, e.event,
                amountMinor = e.amountMinor, currency = e.currency, refId = e.recurringId)
        }

        // ---- Goals and projects with a deadline.
        byKind[RecordKind.GOAL].orEmpty().forEach { g ->
            val due = g.dueAt ?: return@forEach
            val done = g.doneAt != null || g.status == "DONE"
            if (done) { g.doneAt?.let { if (inRange(it)) out += AgendaItem("goal:${g.id}", AgendaKind.GOAL, it, g.title, AgendaStatus.DONE, refId = g.id) }; return@forEach }
            if (inRange(due)) out += AgendaItem("goal:${g.id}", AgendaKind.GOAL, due, g.title, if (day(due).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING,
                runCatching { g.typed<GoalData>() }.getOrNull()?.let { gd -> if (gd.money) "" else gd.unit }.orEmpty(), allDay = true, amountMinor = g.amountMinor, refId = g.id)
        }
        byKind[RecordKind.PROJECT].orEmpty().forEach { p ->
            val due = p.dueAt ?: return@forEach
            if (p.status == "DONE") { p.doneAt?.let { if (inRange(it)) out += AgendaItem("proj:${p.id}", AgendaKind.PROJECT, it, p.title, AgendaStatus.DONE, refId = p.id) }; return@forEach }
            if (inRange(due)) out += AgendaItem("proj:${p.id}", AgendaKind.PROJECT, due, p.title, if (day(due).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING, allDay = true, refId = p.id)
        }

        // ---- Document expiry and warranties.
        byKind[RecordKind.DOCUMENT].orEmpty().forEach { d -> d.dueAt?.let { e -> if (inRange(e)) out += AgendaItem("doc:${d.id}", AgendaKind.DOCUMENT, e, d.title, if (day(e).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING, allDay = true, refId = d.id) } }
        byKind[RecordKind.ASSET].orEmpty().forEach { d -> d.dueAt?.let { e -> if (inRange(e)) out += AgendaItem("war:${d.id}", AgendaKind.WARRANTY, e, d.title, if (day(e).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING, allDay = true, refId = d.id) } }

        // ---- Habits with a reminder time: coming today and later; ticked days done.
        byKind[RecordKind.HABIT].orEmpty().forEach { h ->
            val hd = runCatching { h.typed<HabitData>() }.getOrNull() ?: return@forEach
            val ticked = checks[h.id].orEmpty()
            var d = fromDay
            while (!d.isAfter(toDay)) {
                val first = hd.times().firstOrNull().orEmpty()
                val time = runCatching { LocalTime.parse(first) }.getOrNull()
                val at = time?.let { d.atTime(it).atZone(zone).toInstant().toEpochMilli() } ?: ms(d)
                when {
                    d.toEpochDay() in ticked -> if (inRange(at) || inRange(ms(d))) out += AgendaItem("habit:${h.id}:$d", AgendaKind.HABIT, if (inRange(at)) at else ms(d), h.title, AgendaStatus.DONE, refId = h.id)
                    !hd.dueOn(d.toEpochDay()) || hd.dayLog(d.toEpochDay()).skipped -> Unit
                    time != null && at >= now && inRange(at) -> out += AgendaItem("habit:${h.id}:$d", AgendaKind.HABIT, at, h.title, AgendaStatus.UPCOMING, first, refId = h.id)
                }
                d = d.plusDays(1)
            }
        }

        // ---- Everyday tools: appointments, rent, exams, festivals, shopping trips, vehicle service.
        byKind[RecordKind.KIT].orEmpty().forEach { k ->
            when (k.status) {
                KitTool.DOCTOR.name -> k.startAt?.let { at ->
                    if (inRange(at)) {
                        val ad = runCatching { k.typed<AppointmentData>() }.getOrDefault(AppointmentData())
                        out += AgendaItem("appt:${k.id}", AgendaKind.APPOINTMENT, at, k.title, if (at < now) AgendaStatus.DONE else AgendaStatus.UPCOMING,
                            listOf(ad.forWhom, ad.place, ad.serial.takeIf { it.isNotBlank() }?.let { "#$it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "), refId = k.id)
                    }
                }
                KitTool.RENT.name -> {
                    val td = runCatching { k.typed<TenantData>() }.getOrNull() ?: return@forEach
                    var ym = YearMonth.from(fromDay)
                    while (!ym.atDay(1).isAfter(toDay)) {
                        val dueDay = ym.atDay(td.dueDay.coerceIn(1, ym.lengthOfMonth()))
                        val at = ms(dueDay)
                        if (inRange(at)) {
                            val paid = ym.toString() in td.paid
                            out += AgendaItem("rent:${k.id}:$ym", AgendaKind.RENT, at, k.title,
                                when { paid -> AgendaStatus.DONE; dueDay.isBefore(today) -> AgendaStatus.MISSED; else -> AgendaStatus.UPCOMING },
                                td.unit, allDay = true, amountMinor = k.amountMinor, refId = k.id)
                        }
                        ym = ym.plusMonths(1)
                    }
                }
                KitTool.STUDY.name -> runCatching { k.typed<StudyData>() }.getOrNull()?.exams?.forEach { e ->
                    if (inRange(e.at)) out += AgendaItem("exam:${k.id}:${e.at}", AgendaKind.EXAM, e.at, e.subject, if (e.at < now) AgendaStatus.DONE else AgendaStatus.UPCOMING, e.note, refId = k.id)
                }
                KitTool.FESTIVAL.name -> k.dueAt?.let { at -> if (inRange(at)) out += AgendaItem("fest:${k.id}", AgendaKind.FESTIVAL, at, k.title, if (day(at).isBefore(today)) AgendaStatus.DONE else AgendaStatus.UPCOMING, allDay = true, refId = k.id) }
                KitTool.VEHICLE.name -> runCatching { k.typed<VehicleData>() }.getOrNull()?.nextServiceAt?.let { at ->
                    if (inRange(at)) out += AgendaItem("veh:${k.id}", AgendaKind.VEHICLE, at, k.title, if (day(at).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING, allDay = true, refId = k.id)
                }
                KitTool.SHOP_SPEND.name -> {
                    val done = k.doneAt
                    if (done != null) {
                        if (inRange(done)) out += AgendaItem("bazar:${k.id}", AgendaKind.BAZAR, done, k.title, AgendaStatus.DONE, amountMinor = k.amountMinor, refId = k.id)
                    } else k.dueAt?.let { at ->
                        if (inRange(at)) out += AgendaItem("bazar:${k.id}", AgendaKind.BAZAR, at, k.title, if (day(at).isBefore(today)) AgendaStatus.MISSED else AgendaStatus.UPCOMING, allDay = true, amountMinor = k.amountMinor, refId = k.id)
                    }
                }
            }
        }
        return out.distinctBy { it.key + it.status }
    }
}
