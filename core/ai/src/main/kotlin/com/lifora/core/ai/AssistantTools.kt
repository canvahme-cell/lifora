package com.lifora.core.ai

import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.smart.SecretDetect
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the assistant may look at. Every tool only reads. Results mark items as [[type:id]] so
 * answers can point back to them ([Understanding] turns these into short codes). Secrets and document numbers are never shared.
 */
@Singleton
class AssistantTools @Inject constructor(
    private val search: SearchRepository,
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val ledger: LedgerRepository,
    private val records: RecordRepository,
    private val smart: com.lifora.core.data.smart.SmartInboxRepository,
    private val habits: com.lifora.core.data.records.HabitRepository,
    private val daily: com.lifora.core.data.records.DailyLogRepository,
    private val planning: com.lifora.core.data.finance.PlanningRepository,
    private val prayers: com.lifora.core.data.reminders.PrayerSettings,
) : ToolExecutor {
    private val zone: ZoneId = ZoneId.systemDefault()

    override suspend fun run(name: String, argumentsJson: String): String {
        val args = runCatching { Json.parseToJsonElement(argumentsJson).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        fun arg(k: String) = (args[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        return when (name) {
            "search" -> searchTool(arg("query").orEmpty())
            "finance_overview" -> overview(arg("period") ?: "this_month")
            "list_transactions" -> transactions(arg("from"), arg("to"), arg("type"))
            "list_dues" -> dues(arg("direction"))
            "day_report" -> dayReport(date(arg("date")) ?: today())
            "list_tasks" -> tasks(arg("filter") ?: "today", date(arg("from")), date(arg("to")))
            "list_habits" -> habitList()
            "list_prayers" -> prayerList(date(arg("from")), date(arg("to")))
            "list_records" -> recordList(arg("kind").orEmpty(), arg("project"))
            "project" -> project(arg("name"))
            "list_bills" -> bills()
            "list_medicines" -> medicines(arg("person"))
            "list_bazar" -> bazar()
            "get_item" -> item(arg("type").orEmpty(), arg("id").orEmpty())
            "list_phone_locks" -> smart.lockState()
            else -> "Unknown tool $name"
        }
    }

    private fun money(minor: Long, currency: String = "BDT"): String =
        BigDecimal.valueOf(minor).movePointLeft(2).stripTrailingZeros().toPlainString() + " " + currency

    private fun day(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()

    private suspend fun searchTool(q: String): String {
        val hits = search.search(q, 30)
        if (hits.isEmpty()) return "Nothing found for \"$q\"."
        return hits.map { h -> "[[${h.entityType}:${h.entityId}]] ${h.kind} · ${h.title}" + (h.snippet.takeIf { it.isNotBlank() && h.kind != RecordKind.DOCUMENT.name && !(h.entityType == EntityTypes.RECORD && records.get(h.entityId)?.hidden != false) }?.let { " · ${SecretDetect.veil(it.take(140))}" } ?: "") }.joinToString("\n")
    }

    private fun range(period: String): Pair<Long, Long> {
        val today = LocalDate.now(zone)
        val (a, b) = when (period) {
            "last_month" -> today.withDayOfMonth(1).minusMonths(1) to today.withDayOfMonth(1)
            "this_year" -> today.withDayOfYear(1) to today.plusDays(1)
            "last_12_months" -> today.withDayOfMonth(1).minusMonths(11) to today.plusDays(1)
            else -> today.withDayOfMonth(1) to today.plusDays(1)
        }
        return a.atStartOfDay(zone).toInstant().toEpochMilli() to b.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    private suspend fun overview(period: String): String {
        val cat = finance.catalog.first()
        val (from, to) = range(period)
        val rows = txns.observeRange(from, to).first()
        fun base(t: com.lifora.core.model.finance.Transaction) = cat.toBase(t.amountMinor, t.currency) ?: 0
        val sb = StringBuilder("Period: $period (${day(from)} to ${day(to - 1)}), amounts in ${cat.baseCurrency}\n")
        val all = Reports.summary(rows) { base(it) }
        sb.append("All: income ${money(all.incomeMinor)}, expense ${money(all.expenseMinor)}, profit ${money(all.profitMinor)}\n")
        Reports.byBusiness(rows) { base(it) }.forEach { b ->
            val name = b.businessUnitId?.let { cat.businessById[it] }?.let { it.name ?: it.systemKey } ?: "no business"
            sb.append("Business $name: income ${money(b.incomeMinor)}, expense ${money(b.expenseMinor)}, profit ${money(b.profitMinor)}\n")
        }
        Reports.byCategory(rows, TxnType.EXPENSE, { cat.topCategoryOf(it) }) { base(it) }.take(8).forEach { c ->
            val name = c.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey } ?: "uncategorised"
            sb.append("Spent on $name: ${money(c.totalMinor)}\n")
        }
        sb.append("Cash now:\n")
        cat.accounts.filter { !it.account.archived }.forEach { a -> sb.append("- ${a.account.name ?: a.account.systemKey}: ${money(a.balanceMinor, a.account.currency)}\n") }
        val open = ledger.dues.first().filter { !it.settled }
        sb.append("Owed to the user: ${money(open.filter { it.due.direction == DueDirection.RECEIVABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 })}; ")
        sb.append("user owes: ${money(open.filter { it.due.direction == DueDirection.PAYABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 })}")
        return sb.toString()
    }

    private suspend fun transactions(from: String?, to: String?, type: String?): String {
        val a = runCatching { LocalDate.parse(from) }.getOrElse { LocalDate.now(zone).withDayOfMonth(1) }
        val b = runCatching { LocalDate.parse(to) }.getOrElse { LocalDate.now(zone) }.plusDays(1)
        val cat = finance.catalog.first()
        val rows = txns.observeRange(a.atStartOfDay(zone).toInstant().toEpochMilli(), b.atStartOfDay(zone).toInstant().toEpochMilli()).first()
            .filter { t -> type == null || t.type.name == type || (type == "TRANSFER" && t.type.isTransfer) }
        if (rows.isEmpty()) return "No transactions in that range."
        return "${rows.size} entries.\n" + rows.take(60).joinToString("\n") { t ->
            txn(t, cat)
        } + if (rows.size > 60) "\n(${rows.size - 60} more not shown)" else ""
    }

    private fun txn(t: com.lifora.core.model.finance.Transaction, cat: com.lifora.core.data.finance.FinanceCatalog): String = "[[${EntityTypes.TXN}:${t.id}]] " + listOfNotNull(
        t.description.takeIf { it.isNotBlank() }, money(t.amountMinor, t.currency), t.type.name, day(t.occurredAt),
        t.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey },
        t.accountId?.let { cat.accountById[it] }?.let { it.name ?: it.type.name },
        t.businessUnitId?.let { cat.businessById[it] }?.let { it.name ?: it.systemKey },
        t.personId?.let { cat.personById[it]?.name },
    ).joinToString(" · ")

    private suspend fun dues(direction: String?): String {
        val cat = finance.catalog.first()
        val open = ledger.dues.first().filter { !it.settled && (direction == null || it.due.direction.name == direction) }
        if (open.isEmpty()) return "No open dues."
        return open.joinToString("\n") { d ->
            val who = cat.personById[d.due.personId]?.name ?: "?"
            val dir = if (d.due.direction == DueDirection.RECEIVABLE) "$who owes the user" else "the user owes $who"
            "[[${EntityTypes.DUE}:${d.due.id}]] $dir ${money(d.remainingMinor, d.due.currency)} of ${money(d.due.principalMinor, d.due.currency)}" +
                (d.due.reason.takeIf { it.isNotBlank() }?.let { " · for: $it" } ?: "") +
                (d.due.dueAt?.let { " · due ${day(it)}" } ?: "")
        }
    }

    private fun today(): LocalDate = LocalDate.now(zone)
    private fun date(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
    private fun start(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun moment(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime().let { "${it.toLocalDate()} ${it.toLocalTime().toString().take(5)}" }

    /** A note the user locked. */
    private val Record.hidden: Boolean get() = "🔒" in tags

    private fun Record.line(): String = "[[${EntityTypes.RECORD}:$id]] $title"

    private fun task(t: Record, now: Long, projects: Map<String, String>): String = t.line() +
        (t.doneAt?.let { " · done ${moment(it)}" } ?: "") + (t.dueAt?.let { " · due ${moment(it)}" + if (t.doneAt == null && it < now) " (time passed)" else "" } ?: " · no date") +
        (t.projectId?.let { projects[it] }?.let { " · project $it" } ?: "") + (if (t.priority > 0) " · priority ${t.priority}" else "")

    private suspend fun projects(): Map<String, String> = records.observeKind(RecordKind.PROJECT).first().associate { it.id to it.title }

    private fun Record.finished() = doneAt != null || status == "DONE"

    private suspend fun tasks(filter: String, from: LocalDate?, to: LocalDate?): String {
        val now = System.currentTimeMillis()
        val all = records.observeKind(RecordKind.TASK).first()
        val names = projects()
        if (filter == "done") {
            val a = from ?: to ?: today()
            val b = to ?: from ?: today()
            val done = all.filter { (it.doneAt ?: -1) in start(a) until start(b.plusDays(1)) }.sortedByDescending { it.doneAt }
            return "${done.size} tasks finished from $a to $b." + done.take(50).joinToString("") { "\n" + task(it, now, names) }
        }
        val open = all.filter { !it.finished() }
        val late = open.filter { (it.dueAt ?: Long.MAX_VALUE) < now }
        val list = when (filter) {
            "overdue" -> late
            "upcoming" -> open.filter { (it.dueAt ?: 0) >= start(today().plusDays(1)) }
            "all" -> open
            else -> open.filter { (it.dueAt ?: -1) in start(today()) until start(today().plusDays(1)) }
        }.sortedBy { it.dueAt ?: Long.MAX_VALUE }
        val what = when (filter) { "overdue" -> "open tasks whose time has passed"; "upcoming" -> "open tasks from tomorrow on"; "all" -> "open tasks in all"; else -> "open tasks due today" }
        val more = if (filter == "today") {
            val before = late.filter { it.dueAt!! < start(today()) }.sortedByDescending { it.dueAt }
            val undated = open.filter { it.dueAt == null }
            val done = all.count { (it.doneAt ?: -1) >= start(today()) }
            // The first few come along at once: looking for them again would cost as much as the whole question.
            fun few(l: List<Record>, what: String, filter: String) = "\n${l.size} $what" + (if (l.size > FEW) " (the first $FEW; the rest with filter $filter)" else "") + (if (l.isEmpty()) "." else ":") + l.take(FEW).joinToString("") { "\n" + task(it, now, names) }
            "\n$done finished today." + few(before, "more open from earlier days", "overdue") + few(undated, "open without a date", "all")
        } else ""
        return "${list.size} $what." + list.take(50).joinToString("") { "\n" + task(it, now, names) } + (if (list.size > 50) "\n(${list.size - 50} more not shown)" else "") + more
    }

    /** Today and yesterday in few words, sent along with what the user says to the assistant. */
    suspend fun glance(): String {
        val now = System.currentTimeMillis()
        val t = today()
        val all = records.observeKind(RecordKind.TASK).first()
        val open = all.filter { !it.finished() }
        val sb = StringBuilder()
        fun part(what: String, l: List<Record>) {
            if (l.isEmpty()) return
            sb.append("$what: ${l.size}").append(if (l.size > FEW) " (the first $FEW; for the rest look)\n" else "\n")
            l.take(FEW).forEach { r -> sb.append("[[${EntityTypes.RECORD}:${r.id}]] ${r.title.take(60)}").append((r.doneAt ?: r.dueAt)?.let { " · ${moment(it).drop(5)}" }.orEmpty()).append('\n') }
        }
        val cat = finance.catalog.first()
        for ((name, d) in listOf("Today" to t, "Yesterday" to t.minusDays(1))) {
            val (a, b) = start(d) to start(d.plusDays(1))
            val done = all.filter { (it.doneAt ?: -1) in a until b }
            val due = open.filter { (it.dueAt ?: -1) in a until b }.sortedBy { it.dueAt }
            val rows = txns.observeRange(a, b).first()
            val sum = Reports.summary(rows) { cat.toBase(it.amountMinor, it.currency) ?: 0 }
            sb.append("$name $d: ${due.size} tasks open, ${done.size} finished; spent ${money(sum.expenseMinor, cat.baseCurrency)}, received ${money(sum.incomeMinor, cat.baseCurrency)}\n")
            part("$name, open", due)
            part("$name, finished", done)
        }
        part("Late from before yesterday, still open (name these too when they ask what is left)", open.filter { (it.dueAt ?: Long.MAX_VALUE) < start(t.minusDays(1)) }.sortedByDescending { it.dueAt })
        part("Open without a date", open.filter { it.dueAt == null })
        return sb.toString().trim()
    }

    private suspend fun dayReport(d: LocalDate): String {
        val now = System.currentTimeMillis()
        val (a, b) = start(d) to start(d.plusDays(1))
        val names = projects()
        val all = records.observeKind(RecordKind.TASK).first()
        val done = all.filter { (it.doneAt ?: -1) in a until b }
        val open = all.filter { !it.finished() && (it.dueAt ?: -1) in a until b }
        val sb = StringBuilder("Day $d (${d.dayOfWeek})${if (d == today()) ", today, now ${moment(now).takeLast(5)}" else ""}\n")
        fun part(title: String, l: List<String>) { sb.append("$title: ${l.size}\n"); l.take(30).forEach { sb.append(it).append('\n') } }
        part("Tasks finished that day", done.map { task(it, now, names) })
        part("Tasks of that day still open", open.map { task(it, now, names) })
        if (d == today()) part("Open from earlier days", all.filter { !it.finished() && (it.dueAt ?: Long.MAX_VALUE) < a }.sortedByDescending { it.dueAt }.map { task(it, now, names) })
        val cat = finance.catalog.first()
        val rows = txns.observeRange(a, b).first()
        val sum = Reports.summary(rows) { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        sb.append("Money that day: spent ${money(sum.expenseMinor, cat.baseCurrency)}, received ${money(sum.incomeMinor, cat.baseCurrency)}, ${rows.size} entries\n")
        rows.take(30).forEach { sb.append(txn(it, cat)).append('\n') }
        sb.append(prayed(d)).append('\n')
        val list = records.observeKind(RecordKind.HABIT).first()
        if (list.isNotEmpty()) part("Habits", list.map { it.line() + if (habits.isDone(it.id, d.toEpochDay())) " · done" else " · not done" })
        val doses = daily.doseLogs.first().filter { (at, _) -> at in a until b }
        if (doses.isNotEmpty()) sb.append("Medicines: ").append(doses.joinToString(", ") { (_, x) -> x.medicine + if (x.skipped) " (skipped)" else " (taken)" }).append('\n')
        val written = listOf(RecordKind.NOTE, RecordKind.IDEA, RecordKind.JOURNAL, RecordKind.LINK).flatMap { k -> records.observeKind(k).first().filter { it.createdAt in a until b } }
        if (written.isNotEmpty()) part("Written down or kept", written.map { it.line() + " · ${it.kind}" })
        return sb.toString().trim()
    }

    private suspend fun prayed(d: LocalDate): String {
        val ticked = daily.prayersOn(d).first().keys.map { it.uppercase() }
        val five = FIVE.map { it.name }
        val yes = five.filter { it in ticked }
        val passed = if (d == today()) prayers.times(d).let { t -> FIVE.filter { t[it]?.isBefore(java.time.LocalDateTime.now(zone)) == true }.map { it.name } } else five
        return "Prayers ticked on $d: ${yes.size} of 5 (${yes.joinToString().ifEmpty { "none" }})" + (passed - yes.toSet()).takeIf { it.isNotEmpty() }?.let { "; not ticked though the time has begun: ${it.joinToString()} (they may have prayed without ticking)" }.orEmpty()
    }

    private suspend fun prayerList(from: LocalDate?, to: LocalDate?): String {
        val b = minOf(to ?: today(), today())
        val a = maxOf(from ?: b, b.minusDays(30))
        val days = generateSequence(b) { it.minusDays(1) }.takeWhile { !it.isBefore(a) }.toList()
        val times = prayers.times(today()).entries.joinToString(", ") { (p, t) -> "${p.name} ${t.toLocalTime().toString().take(5)}" }
        return days.map { prayed(it) }.joinToString("\n") + "\nToday's times: $times"
    }

    private suspend fun habitList(): String {
        val list = records.observeKind(RecordKind.HABIT).first()
        if (list.isEmpty()) return "No habits set up."
        val checks = habits.checks(60).first()
        val t = habits.today()
        return list.joinToString("\n") { h ->
            val on = checks[h.id].orEmpty()
            val row = generateSequence(if (t in on) t else t - 1) { it - 1 }.takeWhile { it in on }.count()
            h.line() + (if (t in on) " · done today" else " · not done today") + " · $row days in a row · ${on.count { it > t - 7 }} of the last 7 days · ${on.count { it > t - 30 }} of the last 30"
        }
    }

    /** The project called [q], in any spelling; those that merely hold its words when none is. */
    private fun called(q: String, names: Map<String, String>): Set<String> {
        val best = names.mapValues { com.lifora.core.model.smart.Names.closeness(it.value, q) }.filterValues { it >= 2 }
        val top = best.values.maxOrNull()
        return if (top != null) best.filterValues { it == top }.keys else names.filterValues { it.contains(q.trim(), true) || com.lifora.core.model.smart.Names.saidIn(q, it) }.keys
    }

    /** One project with what is in it, or how each of them stands. */
    private suspend fun project(name: String?): String {
        val now = System.currentTimeMillis()
        val all = records.observeKind(RecordKind.PROJECT).first().filter { !it.hidden }
        if (all.isEmpty()) return "They have no projects."
        val names = all.associate { it.id to it.title }
        val tasks = records.observeKind(RecordKind.TASK).first()
        fun head(p: Record) = tasks.filter { it.projectId == p.id }.let { t -> p.line() + " · ${p.status.ifBlank { "no status" }}" + (p.dueAt?.let { " · due ${day(it)}" } ?: "") + " · ${t.count { it.finished() }} of ${t.size} tasks finished" }
        val kept = listOf(RecordKind.NOTE, RecordKind.IDEA).associateWith { k -> records.observeKind(k).first().filter { !it.hidden }.sortedByDescending { it.updatedAt } }
        val hit = name?.let { called(it, names) }
        if (hit == null) return "${all.size} projects.\n" + all.sortedByDescending { it.updatedAt }.take(40).joinToString("\n") { head(it) }
        if (hit.isEmpty()) return "No project called \"$name\". Their projects: ${names.values.take(40).joinToString("; ")}"
        return all.filter { it.id in hit }.take(3).joinToString("\n\n") { p ->
            val mine = tasks.filter { it.projectId == p.id }
            head(p) + (if (p.body.isBlank()) "" else "\nAbout: " + SecretDetect.veil(p.body.take(600))) +
                "\nOpen tasks:" + mine.filter { !it.finished() }.sortedBy { it.dueAt ?: Long.MAX_VALUE }.take(25).joinToString("") { "\n" + task(it, now, emptyMap()) }.ifEmpty { " none" } +
                "\nFinished lately:" + mine.filter { it.finished() }.sortedByDescending { it.doneAt }.take(8).joinToString("") { "\n" + task(it, now, emptyMap()) }.ifEmpty { " none" } +
                kept.mapValues { (_, l) -> l.filter { it.projectId == p.id } }.entries.joinToString("") { (k, l) -> "\n${k.name}: ${l.size}" + l.take(12).joinToString("") { "\n" + it.line() + if (it.body.isBlank()) "" else " · " + SecretDetect.veil(it.body.replace('\n', ' ').take(120)) } }
        }
    }

    private suspend fun recordList(kind: String, project: String?): String {
        val k = RecordKind.entries.firstOrNull { it.name == kind.trim().uppercase() } ?: return "Unknown kind."
        val now = System.currentTimeMillis()
        val names = projects()
        val ids = project?.let { q -> called(q, names) }
        if (ids != null && ids.isEmpty()) return "No project called \"$project\"."
        val list = records.observeKind(k).first().filter { ids == null || it.projectId in ids }.sortedByDescending { it.updatedAt }
        return "${list.size} found." + list.take(30).joinToString("") { r ->
            "\n" + when (k) {
                RecordKind.TASK -> task(r, now, names)
                RecordKind.DOCUMENT -> r.line() + (r.dueAt?.let { " · expires ${day(it)}" } ?: "")
                else -> r.line() + (if (r.status.isNotBlank()) " · ${r.status}" else "") + (r.projectId?.let { names[it] }?.let { " · project $it" } ?: "") + (r.dueAt?.let { " · due ${day(it)}" } ?: "") + " · ${day(r.createdAt)}" +
                    (if (k != RecordKind.JOURNAL && !r.hidden && r.body.isNotBlank()) " · " + SecretDetect.veil(r.body.replace('\n', ' ').take(120)) else "")
            }
        }
    }

    private suspend fun bills(): String {
        val cat = finance.catalog.first()
        val list = planning.activeRecurring().sortedBy { it.nextDueAt }
        val out = StringBuilder("Recurring: ${list.size}")
        list.take(40).forEach { r -> out.append("\n${r.name} · ${r.type.name} · ${money(r.amountMinor, r.currency)} · ${r.rule.name} · next ${day(r.nextDueAt)}") }
        val budgets = planning.budgets.first()
        if (budgets.isNotEmpty()) {
            val (from, to) = range("this_month")
            val rows = txns.observeRange(from, to).first().filter { it.type == TxnType.EXPENSE }
            out.append("\nBudgets this month:")
            budgets.forEach { b ->
                val spent = rows.filter { t -> (b.categoryId == null || t.categoryId == b.categoryId || t.categoryId?.let { cat.topCategoryOf(it) } == b.categoryId) && (b.businessUnitId == null || t.businessUnitId == b.businessUnitId) }.sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
                val name = b.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey } ?: "all spending"
                out.append("\n$name: ${money(spent, cat.baseCurrency)} of ${money(b.amountMinor, cat.baseCurrency)}")
            }
        }
        out.append("\nOnly what comes back regularly is here. A single bill to pay is a task: list_tasks with filter all.")
        return out.toString()
    }

    private suspend fun medicines(person: String?): String {
        val today = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        val people = finance.catalog.first().personById
        val rows = records.observeKind(RecordKind.HEALTH).first().flatMap { r ->
            val who = r.personId?.let { people[it]?.name } ?: "me"
            if (person != null && !who.contains(person, ignoreCase = true)) return@flatMap emptyList()
            val d = runCatching { r.typed<com.lifora.core.model.records.HealthData>() }.getOrNull() ?: return@flatMap emptyList()
            d.medicines.filter { it.name.isNotBlank() && (it.until == null || it.until!! >= today) }.map { m ->
                "[[${EntityTypes.RECORD}:${r.id}]] $who · ${m.name}" + listOf(m.dose, m.frequency, m.times.joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · ", " · ") +
                    (m.stock?.let { " · stock ${com.lifora.core.model.records.Dose.amount(it)}" } ?: "") + (m.daysLeft()?.let { " · runs out in $it days" } ?: "") +
                    (m.until?.let { " · until ${day(it)}" } ?: "")
            }
        }
        return rows.take(60).joinToString("\n").ifEmpty { "No medicines being taken." }
    }

    private suspend fun bazar(): String {
        val list = records.observeKind(RecordKind.SHOPPING).first().mapNotNull { r ->
            val d = runCatching { r.typed<com.lifora.core.model.records.ShoppingData>() }.getOrNull() ?: return@mapNotNull null
            if (d.checked) null else "• ${r.title} ${d.quantity} ${d.unit}".trim() + (if (d.expectedMinor > 0) " · ~" + money(d.expectedMinor) else "") + (if (d.urgent) " · urgent" else "")
        }
        val trips = records.observeKind(RecordKind.KIT).first().filter { it.status == "SHOP_SPEND" && it.doneAt == null }.map { "Trip: ${it.title}" }
        return (listOf("Bazar list (${list.size}):") + list.take(80) + trips).joinToString("\n")
    }

    private suspend fun item(type: String, id: String): String {
        if (type == EntityTypes.RECORD) {
            val r = records.get(id) ?: return "Not found."
            if (r.kind == RecordKind.DOCUMENT) return "Document \"${r.title}\"" + (r.dueAt?.let { ", expires ${day(it)}" } ?: "") + ". Its number and files are private."
            if (r.hidden) return "${r.kind} \"${r.title}\" is locked by the user; what is in it is private."
            return buildString {
                append("${r.kind} \"${r.title}\"")
                r.dueAt?.let { append(", due ${day(it)}") }
                r.amountMinor?.let { append(", amount ${money(it, r.currency ?: "BDT")}") }
                if (r.tags.isNotEmpty()) append(", tags ${r.tags.joinToString()}")
                if (r.body.isNotBlank()) append("\n").append(SecretDetect.veil(r.body.take(3000)))
                if (r.data.length > 2) append("\nDetails: ").append(SecretDetect.veil(r.data.take(1500)))
            }
        }
        val d = search.describe(type, id) ?: return "Not found."
        return "${d.kind} \"${d.title}\"" + (d.subtitle?.let { " · $it" } ?: "") + (d.amountMinor?.let { " · ${money(it, d.currency ?: "BDT")}" } ?: "")
    }

    internal companion object {
        private const val FEW = 5

        /** The same by their names only, for the short rules. */
        const val SHORT = """search(query); finance_overview(period: this_month|last_month|this_year): also cash, debts; list_transactions(from, to, type?); list_dues(); day_report(date): all of one day; list_tasks(filter: today|overdue|upcoming|all|done, from?, to?); list_habits(); list_prayers(from?, to?); list_medicines(); list_bazar(); list_phone_locks(); project(name?): one of their projects with all in it, or all projects; list_records(kind: NOTE|IDEA|GOAL|JOURNAL|LINK|DOCUMENT|ASSET, project?); list_bills(); get_item(ref); list_vault(): names in their Vault; past_talk(words?, from?, to?): what was said earlier"""

        /** The tools in as few words as they need, for the instructions of the AI. */
        const val INDEX = """search(query): anything saved, in Bangla or English
finance_overview(period: this_month|last_month|this_year|last_12_months): income, expense, profit, cash, debts
list_transactions(from, to, type?: INCOME|EXPENSE|TRANSFER): each one; also what went to one sort of thing
list_dues(): who owes whom, until when
day_report(date?): all about one day (tasks, money, prayers, habits, notes)
list_tasks(filter: today|overdue|upcoming|all|done, from?, to?): all: every open one; from, to only with done
list_habits(); list_prayers(from?, to?); list_medicines(person?); list_bazar(); list_phone_locks()
project(name?): one of their projects, how it stands and its tasks, notes, ideas; without name all projects
list_records(kind: NOTE|IDEA|GOAL|JOURNAL|LINK|TASK|DOCUMENT|ASSET, project?)
list_bills(): recurring bills, budgets; one bill to pay may be a task: look at both
get_item(ref): all about one found item, by its code
list_vault(): names and open facts of the logins in their Vault"""

        val FIVE = with(com.lifora.core.model.prayer.Prayer.entries) { filter { it != com.lifora.core.model.prayer.Prayer.SUNRISE } }
    }
}
