package com.lifora.core.ai

import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.smart.AiReading
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.model.smart.SmartRule
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one place where what the user says or writes is understood. The AI makes every decision (how many things were
 * said, what each one is, its title, amount, time, account, category…) from the instructions below and the user's own
 * lists; the phone checks the answer's form and turns it into cards. Nothing is saved here, and a login is never kept.
 */
@Singleton
class Understanding @Inject constructor(
    private val assistant: AssistantRepository,
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val smart: SmartInboxRepository,
) {
    /** The last readings, so the same words are not sent (and paid for) twice. In memory only; never holds a login. */
    private val recent = object : LinkedHashMap<String, List<SmartProposal>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SmartProposal>>?) = size > 40
    }

    fun cached(said: String, at: Long? = null): List<SmartProposal>? = synchronized(recent) { recent[key(said, at)] }

    private fun key(said: String, at: Long?) = day(at).toString() + "|" + said.trim()
    private fun day(at: Long?) = (at?.let { Instant.ofEpochMilli(it) } ?: Instant.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    /** What the user meant by [said], said at [at] (now when null): one card per thing. Throws [AiException]. */
    suspend fun read(said: String, at: Long? = null): List<SmartProposal> {
        val text = said.trim()
        cached(text, at)?.let { return it }
        val cat = finance.catalog.first()
        smart.loadRules()
        val lists = Lists.of(cat)
        val moment = LocalDateTime.ofInstant(at?.let { Instant.ofEpochMilli(it) } ?: Instant.now(), ZoneId.systemDefault())
        val system = prompt(moment, lists, habits(lists), smart.rules.value.map { rule(it, lists) })

        var reply = assistant.complete(system, text)
        var reading = AiReading.parse(reply)
        var problems = reading?.problems(text) ?: listOf("It was not one valid JSON object in the asked form.")
        if (problems.isNotEmpty()) {
            // One more try with more thought, told exactly what was wrong.
            reply = assistant.complete(system, "$text\n\n---\nYour earlier answer:\n$reply\n\nProblems with it:\n- ${problems.joinToString("\n- ")}\nGive the corrected JSON object only.", careful = true)
            reading = AiReading.parse(reply)
            problems = reading?.problems(text).orEmpty()
        }
        val good = reading?.takeIf { r -> r.actions.isNotEmpty() && r.actions.all { it.smartKind != null } }
            ?: throw AiException(AiException.Kind.SERVER, "The AI's answer could not be read")
        val result = good.checked(text).actions.map { a ->
            val p = a.toProposal()
            lists.resolve(if (problems.isEmpty()) p else p.copy(unsure = (p.unsure + "title").distinct()))
        }
        if (result.none { it.kind == SmartKind.SECRET }) synchronized(recent) { recent[key(text, at)] = result }
        return result
    }

    /** How the user filed their latest money entries: the best guide to their categories and accounts. */
    private suspend fun habits(l: Lists): List<String> = runCatching {
        txns.allActive().filter { (it.type == TxnType.EXPENSE || it.type == TxnType.INCOME) && it.description.isNotBlank() }
            .sortedByDescending { it.occurredAt }.distinctBy { it.description.trim().lowercase() }.take(25)
            .map { t -> "\"${t.description.lineSequence().first().take(50)}\" → ${t.type.name}" + listOfNotNull(l.code(t.categoryId), l.code(t.accountId), l.code(t.businessUnitId)).joinToString("") { ", $it" } }
    }.getOrDefault(emptyList())

    private fun rule(r: SmartRule, l: Lists) = "when it has \"${r.phrase}\" → ${r.kind.name}" + listOfNotNull(l.code(r.categoryId), l.code(r.accountId)).joinToString("") { ", $it" }

    /** The user's accounts, businesses and categories under short codes (a1, b1, c1), so long ids are never typed by the AI. */
    internal class Lists(val accounts: Map<String, Named>, val businesses: Map<String, Named>, val categories: Map<String, Named>, val people: List<String>) {
        class Named(val id: String, val name: String, val info: String = "")

        private val codes = (accounts + businesses + categories).entries.associate { it.value.id to it.key }
        fun code(id: String?): String? = id?.let { codes[it] }

        /** Turns the codes in [p] into real ids. A code (or name) that does not exist is dropped and marked for the user. */
        fun resolve(p: SmartProposal): SmartProposal {
            val unsure = p.unsure.toMutableList()
            fun find(list: Map<String, Named>, said: String?, field: String): String? {
                val q = said?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                val hit = list[q.lowercase()] ?: list.values.firstOrNull { it.id == q || it.name.equals(q, ignoreCase = true) }
                if (hit == null) unsure += field
                return hit?.id
            }
            return p.copy(
                accountId = find(accounts, p.accountId, "account"),
                businessUnitId = find(businesses, p.businessUnitId, "business"),
                categoryId = find(categories, p.categoryId, "category"),
                unsure = unsure.distinct(),
            )
        }

        companion object {
            fun of(cat: FinanceCatalog): Lists {
                fun <T> coded(prefix: String, list: List<T>, make: (T) -> Named) = list.mapIndexed { i, x -> "$prefix${i + 1}" to make(x) }.toMap()
                return Lists(
                    accounts = coded("a", cat.accounts.map { it.account }.filter { !it.archived }) { a ->
                        Named(a.id, a.name ?: a.systemKey ?: a.type.name, listOfNotNull(a.type.name, a.defaultBusinessUnitId?.let { cat.businessById[it] }?.let { "for " + (it.name ?: it.systemKey) }).joinToString(", "))
                    },
                    businesses = coded("b", cat.businessUnits.filter { !it.archived }) { b -> Named(b.id, b.name ?: b.systemKey ?: "Personal") },
                    categories = coded("c", cat.categories.filter { !it.archived }) { c -> Named(c.id, c.name ?: c.systemKey ?: "?", if (c.kind == CategoryKind.INCOME) "income" else "expense") },
                    people = cat.people.map { it.name }.filter { it.isNotBlank() }.take(80),
                )
            }
        }
    }

    companion object {
        /** Everything the AI is told. The user's words are the message itself. */
        internal fun prompt(now: LocalDateTime, lists: Lists, habits: List<String>, rules: List<String>): String {
            fun Map<String, Lists.Named>.lines() = if (isEmpty()) "(none)" else entries.joinToString("; ") { (code, n) -> "$code = ${n.name}" + if (n.info.isBlank()) "" else " (${n.info})" }
            return """
You are the understanding of Lifora, one person's private life and money app in Bangladesh. The message is what they just said or typed, in Bangla, English or both, often through speech-to-text, so words may be misheard, misspelled or run together. Work out what they really mean, the way a good personal assistant would, and arrange it. Judge by the meaning of the whole message, never by single words: a price inside a plan is not an expense, and "I must buy" is not money already spent.

It was said on ${now.format(DateTimeFormatter.ofPattern("EEEE yyyy-MM-dd HH:mm", Locale.US))}.

Answer with one JSON object only, no other text:
{"actions":[{"kind":"","title":"","note":"","amount":null,"date":null,"time":null,"remind":false,"keepReminding":false,"alarm":false,"repeat":null,"account":null,"business":null,"category":null,"person":null,"items":[],"login":null,"unsure":[]}]}
Leave out fields that do not apply. One action for each separate thing they want; things that belong together stay one action. Miss nothing and invent nothing.

kind, one of:
- EXPENSE money spent; INCOME money received or earned; TRANSFER money moved between their own accounts; LEND money given that will come back; BORROW money taken that must be paid back (LEND and BORROW need person).
- SHOPPING things to buy later: put each in items as {"name":"","quantity":"","medicine":true or false}. If they said when, or want reminding, set date/time/remind on this same action.
- TASK something else to do or be reminded of. NOTE something to keep. IDEA an idea or a plan to think about.
- SECRET a username, password, PIN, API key, card or other login.

title: only the essence, in a few words, as a tidy person would write it in a notebook. Never the user's sentence, never "add", "write down" or other words said to the app, never the amount, date or time (they have their own fields). For money it is what it was for: the thing, not the story. Write it in the user's language with correct spelling; repair misheard words from context (names of medicines, shops and brands in their usual spelling).
note: extra facts worth keeping that no other field holds; otherwise empty. For NOTE and IDEA it holds the content itself, cleaned up and well arranged, with nothing important lost.
amount: a number in taka, in Western digits ("সাড়ে চারশ" is 450, "দেড় হাজার" is 1500). Several prices for one purchase are added up; separate purchases are separate actions.
date: yyyy-MM-dd, time: HH:mm in 24 hours, worked out from the moment above. For money, the date only if it was not that day. "সকাল", "রাত ৮টা" and so on belong to the day meant.
remind: they want to be told at that time. keepReminding: until it is done ("যতক্ষণ না…", "বারবার"). alarm: they asked for an alarm rather than a plain reminder. repeat: DAILY, WEEKLY, MONTHLY or YEARLY when it comes back.
account, business, category: the code from the lists below that fits the meaning best, using how they filed similar things before. Null when the message gives no sign of it. category is only for EXPENSE and INCOME.
person: the name as in the list below when it is the same person, otherwise as said.
login (SECRET only): {"template":"LOGIN|EMAIL_ACCOUNT|GITHUB|SERVER|WIFI|DATABASE|API_KEY|BANK_CARD|MOBILE_BANKING|CUSTOM","fields":[{"type":"USERNAME|PASSWORD|EMAIL|URL|PHONE|PIN|OTP|SECRET|TEXT","value":""}]}. Values are what would be typed on a keyboard: Latin letters, letter names spoken in Bangla joined into letters ("এবিসি" is abc), names in their usual English spelling, spoken symbols as symbols, no spaces unless said. title is the service or account. Never put a login value in title or note.
unsure: names of the fields (such as "amount", "person", "date", "title") the user should check because the message was unclear. Do not guess silently.

Accounts: ${lists.accounts.lines()}
Businesses: ${lists.businesses.lines()}
Categories: ${lists.categories.lines()}
People: ${lists.people.joinToString(", ").ifEmpty { "(none)" }}
""".trim() +
                (if (rules.isEmpty()) "" else "\n\nThe user's own standing rules, which come first:\n" + rules.joinToString("\n") { "- $it" }) +
                (if (habits.isEmpty()) "" else "\n\nHow they filed earlier entries (also a sign of how they like titles written):\n" + habits.joinToString("\n") { "- $it" })
        }
    }
}
