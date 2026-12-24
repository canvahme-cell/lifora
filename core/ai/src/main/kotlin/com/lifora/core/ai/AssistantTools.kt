package com.lifora.core.ai

import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.smart.AiAction
import com.lifora.core.model.smart.BuyItem
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Something the assistant offers to add. Nothing is saved until the user taps Add on its card in the chat.
 * [hint] is a short, display-only line of where a money entry will land ("দোকানের বিকাশ · কাপড়ের ব্যবসা").
 */
data class WriteProposal(
    val id: String,
    val kind: com.lifora.core.model.smart.SmartKind,
    val text: String,
    val proposal: com.lifora.core.model.smart.SmartProposal,
    val hint: String? = null,
)

/**
 * What the assistant may look at. Every tool only reads; "propose_entry" only offers a card the user confirms.
 * Results cite items as [[type:id]] so answers can link back to them. Secrets and document numbers are never shared.
 */
@Singleton
class AssistantTools @Inject constructor(
    private val search: SearchRepository,
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val ledger: LedgerRepository,
    private val records: RecordRepository,
    private val smart: com.lifora.core.data.smart.SmartInboxRepository,
) : ToolExecutor {
    /** Offers waiting for the user's Add / Cancel, newest last. */
    val proposals = kotlinx.coroutines.flow.MutableStateFlow<List<WriteProposal>>(emptyList())
    private val zone: ZoneId = ZoneId.systemDefault()

    val specs: List<ToolSpec> = listOf(
        spec("search", "Search everything the user saved in Lifora (tasks, notes, projects, health, documents, products and prices, transactions, dues, people, inbox). Bangla or English words.", "query" to "string"),
        spec(
            "finance_overview", "Income, expense and profit per business, cash in each account, and money owed to / by the user, for a period.",
            "period" to "string:this_month|last_month|this_year|last_12_months",
        ),
        spec(
            "list_transactions", "Transactions between two dates (yyyy-mm-dd), newest first, at most 60. Optional type: INCOME, EXPENSE, TRANSFER.",
            "from" to "string", "to" to "string", "type" to "string?",
        ),
        spec("list_dues", "Open dues: who owes the user (RECEIVABLE) and whom the user owes (PAYABLE), with reasons and due dates.", "direction" to "string?:RECEIVABLE|PAYABLE"),
        spec("list_tasks", "The user's open tasks. filter: today, overdue, upcoming or all.", "filter" to "string:today|overdue|upcoming|all"),
        spec("list_medicines", "The family's medicines now being taken: who takes each, dose and times, stock left and the day it runs out.", "person" to "string?"),
        spec("list_bazar", "What is on the bazar (shopping) list now, with quantities and rough prices, and the shopping trips under way.", "scope" to "string?:list|trips"),
        spec("get_item", "Full details of one item found by another tool, by its type and id.", "type" to "string", "id" to "string"),
        spec(
            "finance_catalog",
            "The user's money setup, to route a transaction to the right place: every account (id, name, type, and the business it " +
                "defaults to), every business / asset (id, name), and the income and expense categories (id, name). Call this before " +
                "propose_entry for EXPENSE, INCOME, LEND or BORROW whenever the user has more than one account or business, so the entry " +
                "lands under the account and business the user meant.",
        ),
        spec(
            "propose_entry",
            "Offer to add one entry for the user: it shows a card they confirm; nothing is saved by this call. You decide every field from " +
                "what the user meant. title is only the essence in a few words (what it is or was for), never the user's sentence, amount or date. " +
                "note holds extra facts, or the content of a NOTE / IDEA. amount is a number in taka, required for money. date is yyyy-MM-dd and " +
                "time HH:mm (24 hours). keep_reminding rings until it is done. SHOPPING is for things to buy: list them in items as " +
                "'name: quantity' separated by ';'. LEND and BORROW need person. For EXPENSE, INCOME, LEND or BORROW call finance_catalog first and pass " +
                "account, business and category as ids from it; leave one out only when you cannot tell, then the user picks on the card. " +
                "Never offer a password, PIN or key here.",
            "kind" to "string:TASK|NOTE|IDEA|SHOPPING|EXPENSE|INCOME|LEND|BORROW", "title" to "string", "note" to "string?", "amount" to "number?",
            "date" to "string?", "time" to "string?", "remind" to "boolean?", "keep_reminding" to "boolean?", "person" to "string?", "items" to "string?",
            "account" to "string?", "business" to "string?", "category" to "string?",
        ),
        spec("list_phone_locks", "When the phone will turn its screen off and lock by itself: the one-time lock and the set times."),
        spec(
            "propose_phone_lock",
            "Offer to make the user's phone turn its screen off and lock by itself, or to call such a lock off: it shows a card they confirm. " +
                "minutes: after so long (0 is now). Or time (HH:mm, 24 hours), with date (yyyy-MM-dd) only when a day was said. For a lock that " +
                "comes back give time with repeat DAILY, or WEEKLY with days as FRIDAY,SATURDAY. stop calls off the next lock; with repeat it " +
                "switches the set times off. To move a lock call list_phone_locks first and give the new time.",
            "minutes" to "number?", "time" to "string?", "date" to "string?", "repeat" to "string?:DAILY|WEEKLY", "days" to "string?", "stop" to "boolean?",
        ),
    )

    private fun spec(name: String, description: String, vararg params: Pair<String, String>): ToolSpec {
        val props = buildJsonObject {
            params.forEach { (key, t) ->
                val type = t.substringBefore(':').removeSuffix("?")
                val values = t.substringAfter(':', "").split('|').filter { it.isNotBlank() }
                put(key, buildJsonObject {
                    put("type", type)
                    if (values.isNotEmpty()) put("enum", buildJsonArray { values.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                })
            }
        }
        val required = params.filter { !it.second.substringBefore(':').endsWith("?") }.map { it.first }
        return ToolSpec(name, description, buildJsonObject {
            put("type", "object")
            put("properties", props)
            put("required", buildJsonArray { required.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        })
    }

    override suspend fun run(name: String, argumentsJson: String): String {
        val args = runCatching { Json.parseToJsonElement(argumentsJson).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        fun arg(k: String) = args[k]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        return when (name) {
            "search" -> searchTool(arg("query").orEmpty())
            "finance_overview" -> overview(arg("period") ?: "this_month")
            "list_transactions" -> transactions(arg("from"), arg("to"), arg("type"))
            "list_dues" -> dues(arg("direction"))
            "list_tasks" -> tasks(arg("filter") ?: "today")
            "list_medicines" -> medicines(arg("person"))
            "list_bazar" -> bazar()
            "get_item" -> item(arg("type").orEmpty(), arg("id").orEmpty())
            "finance_catalog" -> financeCatalog()
            "propose_entry" -> propose(::arg)
            "list_phone_locks" -> smart.lockState()
            "propose_phone_lock" -> proposeLock(::arg)
            else -> "Unknown tool $name"
        }
    }

    private suspend fun propose(arg: (String) -> String?): String {
        val kind = arg("kind")
        val action = AiAction(
            kind = kind.orEmpty(), title = arg("title").orEmpty().take(120), note = arg("note").orEmpty(), amount = arg("amount")?.replace(",", "")?.toDoubleOrNull(),
            date = arg("date"), time = arg("time"), remind = arg("remind") == "true", keepReminding = arg("keep_reminding") == "true", person = arg("person"),
            items = arg("items").orEmpty().split(';', '\n').filter { it.isNotBlank() }.map { BuyItem(it.substringBefore(':').trim(), it.substringAfter(':', "").trim()) },
        )
        val k = action.smartKind ?: return "Unknown kind"
        if (k == com.lifora.core.model.smart.SmartKind.SECRET) return "Logins are not added here; tell the user to add it from Capture, which puts it in the Vault."
        if (action.date != null && action.day == null) return "date must be yyyy-MM-dd."
        if (action.time != null && action.clock == null) return "time must be HH:mm in 24 hours."
        var p = action.toProposal()
        p.missing?.let { return "Missing: $it. Ask the user for it if they did not say it." }
        val account = arg("account")
        val business = arg("business")
        val category = arg("category")
        var hint: String? = null
        if (k.isMoney && (account != null || business != null || category != null)) {
            val cat = finance.catalog.first()
            val accounts = cat.accounts.map { it.account }.filter { !it.archived }
            // Match the account by id first, then exact name, then a name that contains it, then the provider type.
            val acc = account?.trim()?.takeIf { it.isNotEmpty() }?.let { q ->
                accounts.firstOrNull { it.id == q }
                    ?: accounts.firstOrNull { it.name?.equals(q, ignoreCase = true) == true }
                    ?: accounts.firstOrNull { it.name?.contains(q, ignoreCase = true) == true }
                    ?: accounts.firstOrNull { it.type.name.equals(q, ignoreCase = true) }
            }
            val biz = business?.trim()?.takeIf { it.isNotEmpty() }?.let { q ->
                cat.businessUnits.filter { !it.archived }.let { units ->
                    units.firstOrNull { it.id == q }
                        ?: units.firstOrNull { it.name?.equals(q, ignoreCase = true) == true }
                        ?: units.firstOrNull { it.name?.contains(q, ignoreCase = true) == true }
                }
            }
            val catId = category?.trim()?.let { q -> cat.categories.firstOrNull { it.id == q } ?: cat.categories.firstOrNull { (it.name ?: it.systemKey).equals(q, ignoreCase = true) } }?.id
            p = p.copy(accountId = acc?.id, businessUnitId = biz?.id, categoryId = catId, said = listOfNotNull("account".takeIf { acc != null }, "business".takeIf { biz != null }))
        }
        if (k.isMoney) {
            // What was not said comes from the user's habits and defaults, so the card shows where it lands.
            p = smart.moneyPlace().fill(p)
            val cat = finance.catalog.first()
            val accName = p.accountId?.let { cat.accountById[it] }?.let { it.name ?: it.type.name }
            val bizName = p.businessUnitId?.let { cat.businessById[it] }?.let { it.name ?: it.systemKey }
            hint = listOfNotNull(accName, bizName).joinToString(" · ").ifBlank { null }
        }
        proposals.value = (proposals.value + WriteProposal(java.util.UUID.randomUUID().toString(), k, listOf(p.title, p.body, p.items.joinToString { (it.name + " " + it.quantity).trim() }).filter { it.isNotBlank() }.joinToString("\n").take(400), p, hint)).takeLast(5)
        return if (hint != null) "Shown to the user as a card to confirm (will go to: $hint). Not saved yet; do not say it was saved."
        else "Shown to the user as a card to confirm. Not saved yet; do not say it was saved."
    }

    private fun proposeLock(arg: (String) -> String?): String {
        if (!smart.lockReady()) return "The phone cannot be locked yet: Lifora helper (Accessibility) is off, or Android is older than 9. Tell the user to turn it on in Lifora, Settings, Phone lock."
        val action = AiAction(
            kind = com.lifora.core.model.smart.SmartKind.PHONE_LOCK.name, minutes = arg("minutes")?.toDoubleOrNull(), date = arg("date"), time = arg("time"),
            repeat = arg("repeat"), days = arg("days").orEmpty().split(',', ' ').filter { it.isNotBlank() }, stop = arg("stop") == "true",
        )
        val p = action.toProposal()
        val wrong = com.lifora.core.model.smart.AiReading(listOf(action)).problems("") + listOfNotNull(p.missing?.let { "The time is not said or already past." })
        if (wrong.isNotEmpty()) return wrong.joinToString(" ") + " Ask the user when, if they did not say it."
        proposals.value = (proposals.value + WriteProposal(java.util.UUID.randomUUID().toString(), p.kind, "", p)).takeLast(5)
        return "Shown to the user as a card to confirm. Not set yet; do not say it was set."
    }

    /** The accounts, businesses and categories the user set up, so the assistant can route a transaction to the right one. */
    private suspend fun financeCatalog(): String {
        val cat = finance.catalog.first()
        val accounts = cat.accounts.map { it.account }.filter { !it.archived }
        val businesses = cat.businessUnits.filter { !it.archived }
        val sb = StringBuilder()
        sb.append("Accounts (use the id as propose_entry's account) — id · name · type · default business:\n")
        if (accounts.isEmpty()) sb.append("(none set up yet)\n")
        accounts.forEach { a ->
            val biz = a.defaultBusinessUnitId?.let { cat.businessById[it] }?.let { it.name ?: it.systemKey } ?: "—"
            sb.append("[[account:${a.id}]] ${a.name ?: a.systemKey ?: a.type.name} · ${a.type.name} · $biz\n")
        }
        sb.append("Businesses / assets (use the id as propose_entry's business) — id · name:\n")
        if (businesses.isEmpty()) sb.append("(only the personal/default unit)\n")
        businesses.forEach { b -> sb.append("[[business:${b.id}]] ${b.name ?: b.systemKey ?: "Personal"}\n") }
        val inc = cat.categories.filter { it.kind == CategoryKind.INCOME && !it.archived }.joinToString(", ") { "${it.name ?: it.systemKey} (${it.id})" }
        val exp = cat.categories.filter { it.kind == CategoryKind.EXPENSE && !it.archived }.joinToString(", ") { "${it.name ?: it.systemKey} (${it.id})" }
        if (inc.isNotBlank()) sb.append("Income categories: $inc\n")
        if (exp.isNotBlank()) sb.append("Expense categories: $exp")
        return sb.toString().trimEnd()
    }

    /**
     * The user tapped Add: saved exactly as the card shows it. For a money entry the account,
     * business and category the user picked on the card are applied here, so nothing lands in an account by guesswork.
     * False when it needs the editor (kept in Inbox).
     */
    suspend fun confirm(id: String, accountId: String? = null, businessUnitId: String? = null, categoryId: String? = null): Boolean {
        val w = proposals.value.firstOrNull { it.id == id } ?: return false
        proposals.value = proposals.value.filter { it.id != id }
        val p = w.proposal.copy(
            accountId = accountId ?: w.proposal.accountId,
            businessUnitId = businessUnitId ?: w.proposal.businessUnitId,
            categoryId = categoryId ?: w.proposal.categoryId,
        )
        return smart.addAll(listOf(p)).first == 1
    }

    fun cancel(id: String) { proposals.value = proposals.value.filter { it.id != id } }

    private fun money(minor: Long, currency: String = "BDT"): String =
        BigDecimal.valueOf(minor).movePointLeft(2).stripTrailingZeros().toPlainString() + " " + currency

    private fun day(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()

    private suspend fun searchTool(q: String): String {
        val hits = search.search(q, 30)
        if (hits.isEmpty()) return "Nothing found for \"$q\"."
        return hits.joinToString("\n") { h -> "[[${h.entityType}:${h.entityId}]] ${h.kind} · ${h.title}" + (h.snippet.takeIf { it.isNotBlank() && h.kind != RecordKind.DOCUMENT.name }?.let { " · ${it.take(140)}" } ?: "") }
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
        return rows.take(60).joinToString("\n") { t ->
            val parts = listOfNotNull(
                day(t.occurredAt), t.type.name, money(t.amountMinor, t.currency),
                t.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey },
                t.businessUnitId?.let { cat.businessById[it] }?.let { it.name ?: it.systemKey },
                t.personId?.let { cat.personById[it]?.name },
                t.description.takeIf { it.isNotBlank() },
            )
            "[[${EntityTypes.TXN}:${t.id}]] " + parts.joinToString(" · ")
        } + if (rows.size > 60) "\n(${rows.size - 60} more not shown)" else ""
    }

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

    private suspend fun tasks(filter: String): String {
        val now = System.currentTimeMillis()
        val endToday = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val open = records.observeKind(RecordKind.TASK).first().filter { it.doneAt == null && it.status != "DONE" }
        val list = when (filter) {
            "overdue" -> open.filter { (it.dueAt ?: Long.MAX_VALUE) < now }
            "upcoming" -> open.filter { (it.dueAt ?: 0) >= endToday }
            "all" -> open
            else -> open.filter { (it.dueAt ?: Long.MAX_VALUE) < endToday }
        }.sortedBy { it.dueAt ?: Long.MAX_VALUE }
        if (list.isEmpty()) return "No tasks."
        return list.take(50).joinToString("\n") { t ->
            "[[${EntityTypes.RECORD}:${t.id}]] ${t.title}" + (t.dueAt?.let { " · due ${day(it)}" } ?: "") + (if (t.priority > 0) " · priority ${t.priority}" else "")
        }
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
            return buildString {
                append("${r.kind} \"${r.title}\"")
                r.dueAt?.let { append(", due ${day(it)}") }
                r.amountMinor?.let { append(", amount ${money(it, r.currency ?: "BDT")}") }
                if (r.tags.isNotEmpty()) append(", tags ${r.tags.joinToString()}")
                if (r.body.isNotBlank()) append("\n").append(r.body.take(3000))
                if (r.data.length > 2) append("\nDetails: ").append(r.data.take(1500))
            }
        }
        val d = search.describe(type, id) ?: return "Not found."
        return "${d.kind} \"${d.title}\"" + (d.subtitle?.let { " · $it" } ?: "") + (d.amountMinor?.let { " · ${money(it, d.currency ?: "BDT")}" } ?: "")
    }
}
