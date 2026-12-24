package com.lifora.core.ai

import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.smart.AiReading
import com.lifora.core.model.smart.BanglaLatin
import com.lifora.core.model.smart.MoneyPlace
import com.lifora.core.model.smart.SecretDetect
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.model.smart.SmartRule
import com.lifora.core.model.smart.SpokenNumbers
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

    private fun cached(said: String, at: Long?): List<SmartProposal>? = synchronized(recent) { recent[key(said, at)] }

    private fun key(said: String, at: Long?) = day(at).toString() + "|" + said.trim()
    private fun day(at: Long?) = (at?.let { Instant.ofEpochMilli(it) } ?: Instant.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    /** What the user meant by [said], said at [at] (now when null): one card per thing. Throws [AiException]. */
    suspend fun read(said: String, at: Long? = null): List<SmartProposal> {
        val text = said.trim()
        smart.loadRules()
        // Filled in anew each time: the defaults may have changed since the words were read.
        val place = smart.moneyPlace()
        cached(text, at)?.let { l -> return l.map { place.fill(it, text) } }
        val cat = finance.catalog.first()
        val lists = Lists.of(cat)
        val moment = LocalDateTime.ofInstant(at?.let { Instant.ofEpochMilli(it) } ?: Instant.now(), ZoneId.systemDefault())
        val system = prompt(moment, lists, habits(lists, text), smart.rules.value.map { rule(it, lists) }, defaults(place, lists), corrections(lists, text), smart.lockState())

        val result = interpret(text, lists, moment.toLocalDate()) { prompt, careful -> assistant.complete(system, prompt, careful = careful) }
        // An order to the lock depends on the moment and on what is set, so it is read anew each time.
        if (result.none { it.kind == SmartKind.SECRET || it.kind == SmartKind.PHONE_LOCK }) synchronized(recent) { recent[key(text, at)] = result }
        return result.map { place.fill(it, text) }
    }

    /** What the user set for money whose account or business is not said. */
    private fun defaults(p: MoneyPlace, l: Lists): List<String> = l.businesses.values.mapNotNull { b ->
        val pays = l.code(p.usual(b.id, false)?.id) ?: return@mapNotNull null
        "${l.code(b.id)}: pays from $pays, receives into ${l.code(p.usual(b.id, true)?.id)}" + if (b.id == p.mainBusiness) " (their usual one)" else ""
    }

    /** Where the user put the AI right before: the ones about the same words first, then the latest. */
    private suspend fun corrections(l: Lists, text: String): List<String> = closest(smart.corrections().asReversed(), text, 8, 12) { it.title + " " + it.newTitle }.map { c ->
        fun side(k: SmartKind, title: String, cat: String?) = listOfNotNull(k.name, "\"${title.take(60)}\"", l.code(cat)).joinToString(", ")
        side(c.kind, c.title, c.categoryId) + " → " + side(c.newKind, c.newTitle, c.newCategoryId)
    }

    /**
     * How the user filed earlier money entries, the best guide to their categories and accounts: those that share words
     * with [text] first, however old, then the latest ones.
     */
    private suspend fun habits(l: Lists, text: String): List<String> = runCatching {
        val past = txns.allActive().filter { (it.type == TxnType.EXPENSE || it.type == TxnType.INCOME) && it.description.isNotBlank() }
            .sortedByDescending { it.occurredAt }.distinctBy { it.description.trim().lowercase() }
        closest(past, text, 14, 30) { it.description }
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
                toAccountId = find(accounts, p.toAccountId, "toAccount"),
                businessUnitId = find(businesses, p.businessUnitId, "business"),
                categoryId = find(categories.filterValues { it.info.isBlank() || it.info == p.kind.name.lowercase() }, p.categoryId, "category"),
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
        /** Asks the AI through [ask] and checks its answer; one more try with more thought when its form is wrong. */
        internal suspend fun interpret(text: String, lists: Lists, today: java.time.LocalDate, ask: suspend (prompt: String, careful: Boolean) -> String): List<SmartProposal> {
            // Spoken numbers are also given as digits, so a price is read and not worked out.
            val digits = SpokenNumbers.normalize(text, banglaDigits = false)
            val letters = if (SecretDetect.detect(text) == null) "" else BanglaLatin.saidLetters(text).joinToString(", ") { (said, typed) -> "$said = $typed" }
            val message = text + (if (digits == text) "" else "\n\n(The same with its numbers as digits: $digits)") + (if (letters.isEmpty()) "" else "\n\n(Letters said one by one: $letters)")
            var reply = ask(message, false)
            var reading = AiReading.parse(reply)
            val problems = reading?.problems(text, today) ?: listOf("It was not one valid JSON object in the asked form.")
            if (problems.isNotEmpty()) {
                // Told exactly what was wrong.
                reply = ask("$message\n\n---\nYour earlier answer:\n$reply\n\nProblems with it:\n- ${problems.joinToString("\n- ")}\nGive the corrected JSON object only.", true)
                reading = AiReading.parse(reply)
            }
            val good = reading?.takeIf { r -> r.actions.isNotEmpty() && r.actions.all { it.smartKind != null } }
                ?: throw AiException(AiException.Kind.SERVER, "The AI's answer could not be read")
            return good.checked(text).actions.map { lists.resolve(it.toProposal()) }
        }

        /** At most [total] of [list] (newest first): up to [similar] that share a word with [text], best first, then the newest. */
        internal fun <T> closest(list: List<T>, text: String, similar: Int, total: Int, words: (T) -> String): List<T> {
            fun tokens(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.length >= 3 && it.any { c -> c.isLetter() } }.toSet()
            val said = tokens(text)
            val like = list.map { it to tokens(words(it)).count { w -> w in said } }.filter { it.second > 0 }.sortedByDescending { it.second }.take(similar).map { it.first }
            return (like + list).distinct().take(total)
        }

        /** The days around [now] by name, so no date has to be worked out. */
        private fun days(now: LocalDateTime): String {
            val d = now.toLocalDate()
            val names = mapOf(-2L to "day before yesterday (গত পরশু)", -1L to "yesterday (গতকাল)", 0L to "today (আজ)", 1L to "tomorrow (আগামীকাল)", 2L to "day after tomorrow (পরশু)")
            return (-2L..7L).joinToString("; ") { n ->
                val x = d.plusDays(n)
                listOfNotNull(names[n], x.dayOfWeek.name.lowercase()).joinToString(", ") + " = $x"
            } + "; next month starts " + d.plusMonths(1).withDayOfMonth(1)
        }

        /** Everything the AI is told. The user's words are the message itself. */
        internal fun prompt(now: LocalDateTime, lists: Lists, habits: List<String>, rules: List<String>, defaults: List<String> = emptyList(), corrections: List<String> = emptyList(), locks: String = "none"): String {
            fun Map<String, Lists.Named>.lines() = if (isEmpty()) "(none)" else entries.joinToString("; ") { (code, n) -> "$code = ${n.name}" + if (n.info.isBlank()) "" else " (${n.info})" }
            return """
You are the understanding of Lifora, one person's private life and money app in Bangladesh. The message is what they just said or typed, in Bangla, English or both, often through speech-to-text, so words may be misheard, misspelled or run together. Work out what they really mean, the way a good personal assistant would, and arrange it. Judge by the meaning of the whole message, never by single words: a price inside a plan is not an expense, and "I must buy" is not money already spent.

It was said on ${now.format(DateTimeFormatter.ofPattern("EEEE yyyy-MM-dd HH:mm", Locale.US))}. Days: ${days(now)}. "কাল" with something still to do is tomorrow, with something already done it is yesterday; "পরশু" likewise.

Answer with one JSON object only, no other text:
{"actions":[{"kind":"","title":"","note":"","amount":null,"date":null,"time":null,"remind":false,"keepReminding":false,"alarm":false,"repeat":null,"account":null,"toAccount":null,"business":null,"said":[],"category":null,"person":null,"items":[],"login":null,"minutes":null,"days":[],"stop":false,"unsure":[]}]}
Leave out fields that do not apply. One action for each separate thing they want; things that belong together stay one action. Miss nothing and invent nothing.

kind, one of:
- EXPENSE money spent; INCOME money received or earned; TRANSFER money moved between their own accounts, cash taken out or put in included (account is where it leaves, toAccount where it arrives); LEND money given that will come back; BORROW money taken that must be paid back (LEND and BORROW need person). Money someone gives back to them is INCOME, money they give back is EXPENSE.
- SHOPPING things to get later, also when they only say they need, want or are out of something that is bought ("লাগবে", "শেষ হয়ে গেছে"), medicines and ointments included. It is not a TASK. Put each in items as {"name":"","quantity":"","medicine":true or false}. Every thing they named gets its own item, also a name you do not recognise ("নাপা সেকলো" are two medicines, two items). If they said when, or want reminding, set date/time/remind on this same action.
- TASK something else to do or be reminded of, a payment that is still to be made included. NOTE something to keep. IDEA an idea or a plan to think about.
- SECRET a username, password, PIN, API key, card or other login.
- PHONE_LOCK the phone itself should turn its screen off and lock, after a while or at a time, or such a lock should be called off or moved ("আধা ঘণ্টা পর ফোন লক হয়ে যাবে", "রাত ১১টার পর যেন আর ফোন চালাতে না পারি"). Only when the phone is to do it by itself: being reminded to put the phone away is a TASK, a phone's password is a SECRET.

title: only the essence, in a few words, as a tidy person would write it in a notebook. Never the user's sentence, never words said to the app ("add", "write down", "remind me"), never the amount, date or time (they have their own fields). For money it is what it was for: the thing, not the story. Write it in the user's language and script (Bangla speech in Bangla letters, never Bangla in Latin letters) with correct spelling; repair misheard words from context (names of medicines, shops and brands in their usual spelling).
note: extra facts worth keeping that no other field holds; otherwise empty. For NOTE and IDEA it holds the content itself, cleaned up and well arranged, with nothing important lost.
amount: a number in taka, in Western digits ("সাড়ে চারশ" is 450, "দেড় হাজার" is 1500). Several prices for one purchase are added up; separate purchases are separate actions.
date: yyyy-MM-dd, time: HH:mm in 24 hours, worked out from the moment above. For money, the date only if it was not that day. "সকাল", "রাত ৮টা" and so on belong to the day meant.
remind: they want to be told at that time. keepReminding: until it is done ("যতক্ষণ না…", "বারবার"). alarm: they asked for an alarm rather than a plain reminder. repeat: DAILY, WEEKLY, MONTHLY or YEARLY when it comes back; date is then the first day it falls on.
account, business: the code from the lists below, for each action by itself. When they name one ("ব্যাংক থেকে", "দোকানের হিসাবে"), however loosely or misspelled, use it and put "account" or "business" in said. An account named only by its sort ("ব্যাংক", "বিকাশ") is the one of that sort that belongs to the business they mean; if several still fit, or nothing in the lists fits, leave it null and put "account" in both said and unsure: never take another one instead. The same for a business they name that is not in the list ("business" in said and unsure). A place, shop or work the message is clearly about gives its business even when not named. When they name neither, use what they did for the same sort of thing before, else null: the app then fills in their defaults.
category: the code that fits the meaning best, using how they filed similar things before. It is only for EXPENSE and INCOME, and must be of that sort; money for or to a family member is family.
person: the name as in the list below when it is the same person, otherwise as said.
login (SECRET only): {"template":"LOGIN|EMAIL_ACCOUNT|GITHUB|SERVER|WIFI|DATABASE|API_KEY|BANK_CARD|MOBILE_BANKING|CUSTOM","fields":[{"type":"USERNAME|PASSWORD|EMAIL|URL|PHONE|PIN|OTP|SECRET|TEXT","value":""}]}. Values are what would be typed on a keyboard: Latin letters, letter names spoken in Bangla joined into letters ("এবিসি" is abc), names in their usual English spelling, spoken digits as digits and symbols as symbols ("অ্যাট" is @, "নাইন নাইন" is 99), all of it in the order said, joined without spaces, dots or underscores unless those were said. Lower case unless they said otherwise. Example: "রোদ অ্যাট ওয়ান টু" is rod@12. title is the service or account. Never put a login value in title or note.
minutes, days, stop (PHONE_LOCK only; its title may be empty): for "after so long" give minutes (0 is right now), without date and time. For one lock at a clock time give time, with date only when a day was said. For a lock that comes back give time with repeat DAILY, or WEEKLY with days in English (["FRIDAY"]). stop true calls a lock off: without repeat only the next one, with repeat the set times are switched off; add time when they said which. To move or extend the lock that is set, give the new time worked out from the list below. If they did not say when, put "time" in unsure.
said: which of "account" and "business" the user themself named; otherwise empty.
unsure: names of the fields (such as "amount", "person", "date", "title") the user should check because the message was unclear. Do not guess silently.

Before answering, check quietly: is every thing they mentioned there exactly once, does each amount belong to the thing it was said with, is money already spent told apart from money still to be spent, and would each title make sense to them a year from now?

Examples of the judgement wanted (kinds and fields only; codes come from the lists):
- "ডিটারজেন্ট শেষ, আর গতকাল মিস্ত্রিরে ৭০০ দিছি" → SHOPPING "ডিটারজেন্ট" with that item; EXPENSE "মিস্ত্রির মজুরি" 700, date yesterday.
- "কারখানার ব্যাংক থেকে ৮ হাজার সুতার দাম দিলাম, বাসার জন্য দুধ ৯০ নগদে" → EXPENSE "সুতা" 8000, the factory's bank and business, said both; EXPENSE "দুধ" 90, cash, said account.
- "ভাবছি সামনের মাসে ফ্রিজটা বদলাবো, ৪০ হাজারের মতো লাগবে" → IDEA, no amount spent.

Accounts: ${lists.accounts.lines()}
Businesses: ${lists.businesses.lines()}
Categories: ${lists.categories.lines()}
People: ${lists.people.joinToString(", ").ifEmpty { "(none)" }}
Phone locks set now: $locks
""".trim() +
                (if (rules.isEmpty()) "" else "\n\nThe user's own standing rules, which come first:\n" + rules.joinToString("\n") { "- $it" }) +
                (if (corrections.isEmpty()) "" else "\n\nThey corrected your earlier answers (what you gave → what they wanted). Learn what they mean and do not repeat such mistakes:\n" + corrections.joinToString("\n") { "- $it" }) +
                (if (defaults.isEmpty()) "" else "\n\nTheir defaults, filled in by the app when you leave account or business null:\n" + defaults.joinToString("\n") { "- $it" }) +
                (if (habits.isEmpty()) "" else "\n\nHow they filed earlier entries (also a sign of how they like titles written):\n" + habits.joinToString("\n") { "- $it" })
        }
    }
}
