package com.lifora.core.model.smart

import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyMessages
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** What a captured note can become. */
enum class SmartKind {
    TASK, NOTE, IDEA, EXPENSE, INCOME, TRANSFER,
    /** Money given that will come back (a receivable due). */
    LEND,
    /** Money taken that must be paid back (a payable due). */
    BORROW,
    /** A login / password / key that belongs in the encrypted Vault, never a plain note. */
    SECRET,
    /** Things to buy: they go on the bazar list, with a reminder when one was asked for. */
    SHOPPING,
    /** The phone turns its screen off and locks itself, at a time or after a while. */
    PHONE_LOCK,
    /** A project of its own in the Projects section, with nothing in it yet. */
    PROJECT,
    ;

    val isMoney: Boolean get() = this == EXPENSE || this == INCOME || this == TRANSFER || this == LEND || this == BORROW
}

/** Why the brain thinks so; shown to the user in one short line. */
enum class ReasonCode { AMOUNT, DATE, TIME, TASK_WORDS, SPENT_WORDS, EARNED_WORDS, IDEA_WORDS, MONEY_SMS, CATEGORY_WORD, LEARNED, AI, LOAN_WORDS, COMMAND, RULE, SECRET_WORDS }

data class Reason(val code: ReasonCode, val detail: String = "")

/** Facts read from the text by fixed rules: no AI, no network, instant. */
data class Extracted(
    val amountMinor: Long? = null,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val categoryKey: String? = null,
    val categoryWord: String? = null,
    val money: MoneyMessage? = null,
    /** A person's name read from the text ("Rahim" in "gave Rahim 500"). */
    val person: String? = null,
    val cues: Map<SmartKind, Double> = emptyMap(),
    val reasons: List<Reason> = emptyList(),
)

/** Bangla, English and Banglish rules for amounts, dates, times, intent words and spending categories. */
object SmartRules {
    private const val BN = "০১২৩৪৫৬৭৮৯"
    fun latinDigits(s: String) = s.map { c -> BN.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")

    private val amountRe = Regex(
        """(?:৳|tk\.?|bdt|taka)\s*([\d,]+(?:\.\d{1,2})?)|([\d,]+(?:\.\d{1,2})?)\s*(?:৳|/-|tk\b|taka\b|bdt\b|টাকা|টাকার|টাকায়|টাকা।)""",
        RegexOption.IGNORE_CASE,
    )

    private val TASK = listOf(
        "করতে হবে", "দিতে হবে", "নিতে হবে", "যেতে হবে", "কিনতে হবে", "আনতে হবে", "পাঠাতে হবে", "জমা দিতে", "মনে করিয়ে", "মনে রাখতে",
        "ফোন দিতে", "কল দিতে", "কল করতে", "দেখা করতে", "শেষ করতে", "remind", "todo", "to do", "call ", "meet", "submit", "pay ",
        "need to", "have to", "must ", "don't forget", "deadline", "appointment", "করবো", "করব", "যাবো", "যাব", "দেব", "দিবো",
    )
    private val SPENT = listOf(
        "খরচ", "কিনলাম", "কিনেছি", "কেনা", "দিলাম", "দিয়েছি", "পরিশোধ", "বিল", "ভাড়া", "বাজার", "পেমেন্ট", "spent", "bought", "paid",
        "bill", "expense", "purchase", "shopping", "fare", "rent", "রিচার্জ", "recharge", "gave", "lent", "ধার দিলাম",
    )
    private val EARNED = listOf(
        "পেলাম", "পেয়েছি", "আয়", "বেতন", "স্যালারি", "বিক্রি", "লাভ", "কমিশন", "জমা হলো", "received", "got paid", "salary", "income",
        "earned", "sold", "profit", "commission", "refund",
    )
    private val LEND = listOf(
        "ধার দিলাম", "ধার দিয়েছি", "ধার দিলাম", "ধার দিচ্ছি", "ফেরত দেবে", "ফেরত দিবে", "ফেরত দেবেন", "পাবো", "পাওনা", "lent", "loan to",
        "will return", "will pay back", "owes me", "dhar dilam",
    )
    private val BORROW = listOf(
        "ধার নিলাম", "ধার নিয়েছি", "ধার নিলাম", "ফেরত দিতে হবে", "দেনা", "borrowed", "loan from", "i owe", "have to pay back", "dhar nilam",
    )

    /** "/খ 850 বাজার" style commands: the first word decides the kind. */
    private val COMMANDS = mapOf(
        "/খ" to SmartKind.EXPENSE, "/খরচ" to SmartKind.EXPENSE, "/e" to SmartKind.EXPENSE, "/exp" to SmartKind.EXPENSE,
        "/আ" to SmartKind.INCOME, "/আয়" to SmartKind.INCOME, "/আয়" to SmartKind.INCOME, "/i" to SmartKind.INCOME, "/inc" to SmartKind.INCOME,
        "/কাজ" to SmartKind.TASK, "/k" to SmartKind.TASK, "/t" to SmartKind.TASK, "/task" to SmartKind.TASK,
        "/নোট" to SmartKind.NOTE, "/n" to SmartKind.NOTE, "/note" to SmartKind.NOTE,
        "/আইডিয়া" to SmartKind.IDEA, "/idea" to SmartKind.IDEA,
        "/ধার" to SmartKind.LEND, "/lend" to SmartKind.LEND, "/দেনা" to SmartKind.BORROW, "/borrow" to SmartKind.BORROW,
    )

    /** Any number in the text as an amount (used when a command or the user's rule already says it is money). */
    fun bareAmount(text: String): Long? =
        Regex("""(?<![\d.])(\d{1,9}(?:\.\d{1,2})?)(?![\d])""").find(latinDigits(text))?.groupValues?.get(1)?.let { minor(it) }

    /** The short commands, for the typing hints ("/খ" …). */
    val commandWords: List<String> get() = COMMANDS.keys.toList()

    fun command(text: String): SmartKind? = COMMANDS[text.trim().substringBefore(' ').lowercase()]

    /** The text without a leading command word. */
    fun withoutCommand(text: String): String = if (command(text) != null) text.trim().substringAfter(' ', "").trim() else text

    /** A name in the text: "Rahim" in "gave Rahim 5000", "রহিম" in "রহিমকে ৫০০ দিলাম" or "করিমের কাছ থেকে". */
    fun person(text: String): String? {
        val verbs = """(?:[Gg]ave|[Ll]ent|[Tt]o|[Ff]rom|[Bb]orrowed from|[Pp]ay|[Pp]aid)"""
        Regex("""\b$verbs\s+((?:(?:Md|Mr|Mrs|Mst)\.?\s+)?[A-Z][a-zA-Z]{1,20}(?:\s+[A-Z][a-zA-Z]{1,20})?)""").find(text)?.let { return it.groupValues[1] }
        Regex("""\b([A-Z][a-zA-Z]{1,20})\s+(?:owes|will return|will pay)""").find(text)?.let { return it.groupValues[1] }
        Names.bangla(text)?.let { return it }
        return null
    }


    private val IDEA = listOf("আইডিয়া", "আইডিয়া", "ভাবনা", "পরিকল্পনা", "idea", "maybe", "what if", "plan to", "হয়তো", "চিন্তা")

    /** Word → built-in category key (Seeds), checked in this order. */
    private val CATEGORY_WORDS = linkedMapOf(
        "groceries" to listOf("বাজার", "চাল", "ডাল", "তেল", "মাছ", "মাংস", "সবজি", "ডিম", "দুধ", "মুদি", "grocery", "groceries", "rice", "vegetable"),
        "restaurant" to listOf("রেস্টুরেন্ট", "হোটেল", "বিরিয়ানি", "লাঞ্চ", "ডিনার", "restaurant", "lunch", "dinner", "kfc", "pizza", "burger"),
        "snacks" to listOf("নাস্তা", "চা ", "কফি", "snacks", "tea", "coffee"),
        "rickshaw" to listOf("রিকশা", "rickshaw"),
        "cng" to listOf("সিএনজি", "cng"),
        "bus" to listOf("বাস", "bus "),
        "ride_share" to listOf("উবার", "পাঠাও", "uber", "pathao", "obhai"),
        "fuel" to listOf("পেট্রোল", "অকটেন", "ডিজেল", "fuel", "petrol", "octane"),
        "electricity" to listOf("বিদ্যুৎ", "কারেন্ট বিল", "electricity", "desco", "dpdc", "palli bidyut"),
        "gas" to listOf("গ্যাস বিল", "gas bill", "titas"),
        "water" to listOf("পানির বিল", "wasa", "water bill"),
        "internet" to listOf("ইন্টারনেট", "ওয়াইফাই", "wifi", "internet", "broadband"),
        "mobile_recharge" to listOf("রিচার্জ", "ফ্লেক্সি", "recharge", "flexiload"),
        "rent" to listOf("বাসা ভাড়া", "বাড়ি ভাড়া", "house rent"),
        "medicine" to listOf("ওষুধ", "ঔষধ", "medicine", "pharmacy"),
        "doctor" to listOf("ডাক্তার", "doctor", "চেকআপ", "checkup"),
        "medical_tests" to listOf("টেস্ট করা", "রিপোর্ট", "blood test", "x-ray"),
        "tuition" to listOf("টিউশন", "স্কুলের বেতন", "কোচিং", "tuition", "school fee"),
        "books" to listOf("বই", "books", "খাতা"),
        "clothing" to listOf("জামা", "কাপড়", "শার্ট", "প্যান্ট", "শাড়ি", "জুতা", "clothes", "shirt", "shoes"),
        "electronics" to listOf("মোবাইল কিনলাম", "চার্জার", "হেডফোন", "laptop", "charger", "headphone"),
        "gifts" to listOf("উপহার", "গিফট", "gift"),
        "charity" to listOf("দান", "সদকা", "যাকাত দিলাম", "charity", "donation"),
        "salary" to listOf("বেতন পেলাম", "স্যালারি", "salary"),
        "sales" to listOf("বিক্রি", "sold", "sale"),
        "commission" to listOf("কমিশন", "commission"),
    )

    private val WEEKDAYS = mapOf(
        "শনিবার" to DayOfWeek.SATURDAY, "রবিবার" to DayOfWeek.SUNDAY, "সোমবার" to DayOfWeek.MONDAY, "মঙ্গলবার" to DayOfWeek.TUESDAY,
        "বুধবার" to DayOfWeek.WEDNESDAY, "বৃহস্পতিবার" to DayOfWeek.THURSDAY, "শুক্রবার" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY, "sunday" to DayOfWeek.SUNDAY, "monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY, "thursday" to DayOfWeek.THURSDAY, "friday" to DayOfWeek.FRIDAY,
    )
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private fun minor(s: String): Long? {
        val parts = s.replace(",", "").split('.')
        val whole = parts[0].toLongOrNull() ?: return null
        return whole * 100 + (parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0)
    }

    fun amount(text: String): Long? {
        val t = latinDigits(text)
        amountRe.find(t)?.let { m -> return minor(m.groupValues[1].ifEmpty { m.groupValues[2] })?.takeIf { it > 0 } }
        return null
    }

    fun date(text: String, today: LocalDate, past: Boolean): LocalDate? {
        val t = latinDigits(text).lowercase()
        when {
            "আজ" in t || "today" in t -> return today
            "পরশু" in t -> return if (past) today.minusDays(2) else today.plusDays(2)
            "আগামীকাল" in t || "tomorrow" in t -> return today.plusDays(1)
            "গতকাল" in t || "yesterday" in t -> return today.minusDays(1)
            Regex("""(^|\s)কাল(\s|$|কে)""").containsMatchIn(t) -> return if (past) today.minusDays(1) else today.plusDays(1)
        }
        WEEKDAYS.entries.firstOrNull { it.key in t }?.let { (_, d) ->
            return if (past) today.with(TemporalAdjusters.previousOrSame(d)) else today.with(TemporalAdjusters.nextOrSame(d))
        }
        Regex("""(\d{1,2})\s*(?:তারিখ|তারিখে|st\b|nd\b|rd\b|th\b)""").find(t)?.let { m ->
            val day = m.groupValues[1].toInt()
            if (day in 1..31) {
                val thisMonth = runCatching { today.withDayOfMonth(day) }.getOrNull()
                return if (thisMonth != null && (past || !thisMonth.isBefore(today))) thisMonth else runCatching { today.plusMonths(1).withDayOfMonth(day) }.getOrNull()
            }
        }
        Regex("""(\d{1,2})\s*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*""").find(t)?.let { m ->
            val d = runCatching { LocalDate.of(today.year, MONTHS.indexOf(m.groupValues[2]) + 1, m.groupValues[1].toInt()) }.getOrNull()
            if (d != null) return if (!past && d.isBefore(today.minusDays(30))) d.plusYears(1) else d
        }
        Regex("""(?<![\d.])(\d{1,2})[/.-](\d{1,2})(?:[/.-](\d{2,4}))?(?![\d])""").find(t)?.let { m ->
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it } ?: today.year
            return runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
        }
        return null
    }

    fun time(text: String): LocalTime? {
        val t = latinDigits(text).lowercase()
        Regex("""(\d{1,2}):(\d{2})\s*(am|pm)?""").find(t)?.let { m ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (m.groupValues[3] == "pm" && h < 12) h += 12
            if (m.groupValues[3] == "am" && h == 12) h = 0
            if (h in 0..23 && min in 0..59) return LocalTime.of(h, min)
        }
        Regex("""(\d{1,2})\s*(am|pm)""").find(t)?.let { m ->
            var h = m.groupValues[1].toInt()
            if (m.groupValues[2] == "pm" && h < 12) h += 12
            if (m.groupValues[2] == "am" && h == 12) h = 0
            if (h in 0..23) return LocalTime.of(h, 0)
        }
        Regex("""(সকাল|দুপুর|বিকাল|বিকেল|সন্ধ্যা|রাত)?\s*(সাড়ে|সাড়ে)?\s*(\d{1,2})\s*টা(?:য়|য়)?""").find(t)?.let { m ->
            var h = m.groupValues[3].toInt()
            val half = m.groupValues[2].isNotEmpty()
            when (m.groupValues[1]) {
                "দুপুর" -> if (h < 12) h += 12
                "বিকাল", "বিকেল", "সন্ধ্যা" -> if (h < 12) h += 12
                "রাত" -> if (h in 6..11) h += 12
                "" -> if (h in 1..6) h += 12 // "৫টায়" usually means 5 pm
            }
            if (h in 0..23) return LocalTime.of(h, if (half) 30 else 0)
        }
        return null
    }

    /** "প্রতিদিন" / "every day" → DAILY, "প্রতি শুক্রবার" / "weekly" → WEEKLY, "প্রতি মাসে" → MONTHLY, "প্রতি বছর" → YEARLY. */
    fun repeat(text: String): com.lifora.core.model.records.Repeat? {
        val t = text.lowercase()
        return when {
            "প্রতিদিন" in t || "রোজ" in t || "every day" in t || "daily" in t -> com.lifora.core.model.records.Repeat.DAILY
            "প্রতি বছর" in t || "প্রতিবছর" in t || "every year" in t || "yearly" in t -> com.lifora.core.model.records.Repeat.YEARLY
            "প্রতি মাস" in t || "প্রতিমাস" in t || "মাসে মাসে" in t || "every month" in t || "monthly" in t -> com.lifora.core.model.records.Repeat.MONTHLY
            "প্রতি সপ্তাহ" in t || "সপ্তাহে সপ্তাহে" in t || "weekly" in t || "every week" in t ||
                (("প্রতি " in t || "every " in t) && WEEKDAYS.keys.any { it in t }) -> com.lifora.core.model.records.Repeat.WEEKLY
            else -> null
        }
    }

    /** A task typed or spoken in everyday words: its due day and time (null when not said) and repeat. */
    data class TaskDraft(val date: LocalDate?, val time: java.time.LocalTime?, val repeat: com.lifora.core.model.records.Repeat?)

    fun task(text: String, today: LocalDate, now: java.time.LocalTime = java.time.LocalTime.now()): TaskDraft {
        val tm = time(text)
        var d = date(text, today, past = false)
        // A time alone means today, or tomorrow when it has already passed.
        if (d == null && tm != null) d = if (tm.isAfter(now)) today else today.plusDays(1)
        return TaskDraft(d, tm, repeat(text))
    }

    /** The category the words of [name] (a shop, a biller) stand for, by its key. */
    fun categoryOf(name: String): String? = name.lowercase().let { n -> CATEGORY_WORDS.entries.firstOrNull { (_, words) -> words.any { it in n } }?.key }

    fun extract(text: String, today: LocalDate): Extracted {
        val t = latinDigits(text).lowercase()
        val reasons = ArrayList<Reason>()
        val cues = HashMap<SmartKind, Double>()
        fun hit(words: List<String>) = words.firstOrNull { it in t }

        val money = MoneyMessages.parse("", text)
        if (money != null) {
            val kind = when {
                money.kind == "cash out" || money.kind == "cash in" -> SmartKind.TRANSFER
                money.incoming -> SmartKind.INCOME
                else -> SmartKind.EXPENSE
            }
            return Extracted(
                amountMinor = money.amountMinor, money = money, cues = mapOf(kind to 1.0),
                reasons = listOf(Reason(ReasonCode.MONEY_SMS, money.provider.name)), date = date(text, today, true), time = time(text),
                categoryKey = if (kind != SmartKind.EXPENSE) null else if (money.kind == MoneyMessages.RECHARGE || money.kind == MoneyMessages.PACK || MoneyMessages.operator(money.payee) != null) "mobile_recharge" else money.payee.ifBlank { null }?.let(::categoryOf),
            )
        }

        val cmd = command(text)
        if (cmd != null) {
            val rest = withoutCommand(text)
            val amt = amount(rest) ?: bareAmount(rest)
            val c = CATEGORY_WORDS.entries.firstNotNullOfOrNull { (k, words) -> words.firstOrNull { it in rest.lowercase() }?.let { k to it.trim() } }
            return Extracted(
                amountMinor = amt, date = date(rest, today, cmd != SmartKind.TASK), time = time(rest), categoryKey = c?.first, categoryWord = c?.second,
                person = if (cmd == SmartKind.LEND || cmd == SmartKind.BORROW) person(rest) else null,
                cues = mapOf(cmd to 1.0), reasons = listOf(Reason(ReasonCode.COMMAND)),
            )
        }
        val amount = amount(text)
        val spent = hit(SPENT)
        val earned = hit(EARNED)
        val task = hit(TASK)
        val idea = hit(IDEA)
        val past = spent != null || earned != null || Regex("""লাম|েছি|িলাম|ed\b""").containsMatchIn(t)
        val date = date(text, today, past && task == null)
        val time = time(text)

        if (amount != null) reasons += Reason(ReasonCode.AMOUNT)
        if (spent != null) { cues[SmartKind.EXPENSE] = 0.6; reasons += Reason(ReasonCode.SPENT_WORDS, spent.trim()) }
        if (earned != null) { cues[SmartKind.INCOME] = 0.7; reasons += Reason(ReasonCode.EARNED_WORDS, earned.trim()) }
        if (amount != null) {
            cues[SmartKind.EXPENSE] = (cues[SmartKind.EXPENSE] ?: 0.0) + if (earned == null) 0.35 else 0.0
            cues[SmartKind.INCOME] = (cues[SmartKind.INCOME] ?: 0.0) + if (earned != null) 0.3 else 0.0
        }
        if (task != null) { cues[SmartKind.TASK] = 0.7; reasons += Reason(ReasonCode.TASK_WORDS, task.trim()) }
        if (date != null && !past) { cues[SmartKind.TASK] = (cues[SmartKind.TASK] ?: 0.0) + 0.25; reasons += Reason(ReasonCode.DATE) }
        if (time != null && !past) { cues[SmartKind.TASK] = (cues[SmartKind.TASK] ?: 0.0) + 0.2; reasons += Reason(ReasonCode.TIME) }
        // "pay the bill tomorrow" is a task, not a spend yet.
        if (task != null && spent != null && !past) cues[SmartKind.EXPENSE] = (cues[SmartKind.EXPENSE] ?: 0.0) * 0.4
        if (idea != null) { cues[SmartKind.IDEA] = 0.7; reasons += Reason(ReasonCode.IDEA_WORDS, idea.trim()) }
        val lend = hit(LEND)
        val borrow = hit(BORROW)
        if (lend != null && amount != null) {
            cues[SmartKind.LEND] = 0.95; reasons += Reason(ReasonCode.LOAN_WORDS, lend.trim())
            cues[SmartKind.EXPENSE] = (cues[SmartKind.EXPENSE] ?: 0.0) * 0.3
            cues[SmartKind.TASK] = (cues[SmartKind.TASK] ?: 0.0) * 0.3
        }
        if (borrow != null && amount != null) {
            cues[SmartKind.BORROW] = 0.95; reasons += Reason(ReasonCode.LOAN_WORDS, borrow.trim())
            cues[SmartKind.INCOME] = (cues[SmartKind.INCOME] ?: 0.0) * 0.3
            cues[SmartKind.TASK] = (cues[SmartKind.TASK] ?: 0.0) * 0.3
        }
        if (cues.isEmpty()) cues[SmartKind.NOTE] = 0.3

        val cat = CATEGORY_WORDS.entries.firstNotNullOfOrNull { (k, words) -> words.firstOrNull { it in t }?.let { k to it.trim() } }
        if (cat != null && (amount != null || spent != null || earned != null)) reasons += Reason(ReasonCode.CATEGORY_WORD, cat.second)
        // A loan's date is when it comes back, so read it as a future date.
        val loanDate = if (lend != null || borrow != null) date(text, today, past = false) else date
        return Extracted(amount, loanDate, time, cat?.first, cat?.second, null, person = if (lend != null || borrow != null) person(text) else null, cues = cues.mapValues { it.value.coerceAtMost(1.0) }, reasons = reasons)
    }
}
