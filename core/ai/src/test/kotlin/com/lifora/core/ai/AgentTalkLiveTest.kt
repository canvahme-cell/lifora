package com.lifora.core.ai

import com.lifora.core.model.smart.AiChange
import com.lifora.core.model.smart.AiLook
import com.lifora.core.model.smart.SmartKind
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

/**
 * Talks with a real AI over an invented day, once with every rule sent and once with only those that are needed, to
 * compare answers and tokens. Skipped without a key; the settings are those of [UnderstandingLiveTest].
 */
class AgentTalkLiveTest {
    private val now = LocalDateTime.of(2026, 12, 24, 20, 30)
    private fun named(id: String, info: String = "") = Understanding.Lists.Named("id-$id", id, info)
    private val lists = LongLists.lists(Understanding.Lists(
        accounts = mapOf("a1" to named("Cash", "CASH"), "a2" to named("বিকাশ পার্সোনাল", "BKASH"), "a3" to named("দোকানের বিকাশ", "BKASH, for কাপড়ের দোকান")),
        businesses = mapOf("b1" to named("personal"), "b2" to named("কাপড়ের দোকান")),
        categories = listOf("groceries", "transport", "food_out", "medicine", "bills", "education", "clothing", "family", "gifts", "rent", "other_expense").mapIndexed { i, c -> "c${i + 1}" to named(c, "expense") }.toMap() +
            listOf("salary", "sales", "other_income").mapIndexed { i, c -> "c${i + 12}" to named(c, "income") }.toMap(),
        people = listOf("রহিম", "Karim Uddin", "সুমন"),
    ))

    private inner class Phone : Understanding.Hands {
        val looked = ArrayList<String>()
        override suspend fun look(l: AiLook): String {
            LongLists.find(l, lists)?.let { return it }
            looked += l.tool
            return when (l.tool.trim()) {
                "day_report" -> """2026-12-24
Tasks done: 2
[[record:t1]] দোকানের ভাড়া দেওয়া · done 11:10
[[record:t2]] সুমনকে ফোন · done 16:00
Tasks open today: 1
[[record:t3]] মায়ের প্রেসারের ওষুধ কেনা · due 21:00
Overdue: 1
[[record:t4]] কারেন্ট বিল দেওয়া · due 2026-12-22 10:00
Expense 1430.00 BDT in 3
[[txn:x1]] বাজার · 850.00 BDT · Cash · 09:20
[[txn:x2]] রিকশা · 80.00 BDT · Cash · 10:40
[[txn:x3]] দুপুরের খাবার · 500.00 BDT · বিকাশ পার্সোনাল · 13:30
Income 12500.00 BDT in 1
[[txn:x4]] দোকানের বিক্রি · 12500.00 BDT · Cash · 19:45
Prayers: Fajr yes, Dhuhr yes, Asr no, Maghrib yes, Isha not yet
Habits: হাঁটা done, পানি not done
Medicines: none
Written: নোট "নতুন ডিজাইনের কাপড়ের নমুনা দেখা"
"""
                "list_tasks" -> "2 tasks.\n[[record:t3]] মায়ের প্রেসারের ওষুধ কেনা · due 2026-12-24 21:00\n[[record:t4]] কারেন্ট বিল দেওয়া · due 2026-12-22 10:00 (time passed)"
                "list_bills" -> "Recurring: 0\nOnly what comes back regularly is here. A single bill to pay is a task: list_tasks with filter all."
                "finance_overview" -> if ("last_month" in l.args.toString()) "last_month\nPersonal: income 35000.00, expense 24000.00, profit 11000.00\nকাপড়ের দোকান: income 160000.00, expense 112000.00, profit 48000.00" else "this_month\nPersonal: income 35000.00, expense 21430.00, profit 13570.00\nকাপড়ের দোকান: income 185000.00, expense 122000.00, profit 63000.00\nCash 14200.00; বিকাশ পার্সোনাল 3650.00; দোকানের বিকাশ 41000.00\nOwed to the user 5000.00; owed by the user 2000.00"
                "list_transactions" -> "Expense total 4350.00 BDT in 3\n[[txn:x1]] বাজার · 850.00 BDT · EXPENSE · 2026-12-24\n[[txn:x5]] বাজার · 1500.00 BDT · EXPENSE · 2026-12-20\n[[txn:x6]] বাজার · 2000.00 BDT · EXPENSE · 2026-12-12"
                "list_dues" -> "RECEIVABLE\n[[due:d1]] রহিম owes 5000.00 BDT · due 2027-01-10 · ধার\nPAYABLE\n[[due:d2]] Karim Uddin is owed 2000.00 BDT · no date"
                "past_talk" -> "2026-12-20 21:10\nThey: দোকানের নতুন সাইনবোর্ড লাল রঙের করব\nYou: ঠিক আছে, লাল রঙের সাইনবোর্ড।"
                "search" -> "Nothing found."
                "list_vault" -> "- \"Facebook\" SOCIAL\n- \"Lifora\" APP_PROJECT, parts: \"Voice API\" API_KEY (provider = Google; filled: api_key)"
                "list_phone_locks" -> "one-time lock: none; every day at 23:00"
                else -> "Nothing there."
            }
        }
        override suspend fun skill(code: String): String? = null
        override suspend fun problem(f: Found, act: AiChange.Act): String? = null
    }

    private class Case(val said: String, val tool: String? = null, val talk: Understanding.Talk = Understanding.Talk(), val ok: (Understanding.Heard) -> Boolean)

    private fun Understanding.Heard.words() = (say + " " + shown?.title.orEmpty() + " " + shown?.facts.orEmpty().joinToString(" ") { it.label + " " + it.value })
        .map { if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("").replace(",", "")
    private fun line(mine: Boolean, t: String) = Understanding.Talk.Line(mine, t)

    private val cards = listOf(1 to com.lifora.core.model.smart.SmartProposal(SmartKind.EXPENSE, 0.9, "চা", "", amountMinor = 2000, accountId = "id-Cash"), 2 to com.lifora.core.model.smart.SmartProposal(SmartKind.EXPENSE, 0.9, "রিকশা ভাড়া", "", amountMinor = 4000, accountId = "id-Cash"))

    private val cases = listOf(
        Case("আজকে কি কি হয়েছে?", "day_report") { "1430" in it.words() && "12500" in it.words() && it.cards.isEmpty() },
        Case("এই মাসে দোকানে লাভ কত হলো?", "finance_overview") { "63000" in it.words() && it.cards.isEmpty() },
        Case("কে আমার কাছে টাকা পাবে আর আমি কার কাছে পাব?", "list_dues") { "5000" in it.words() && "2000" in it.words() && it.cards.isEmpty() },
        Case("আজ কোন কাজগুলো বাকি আছে?", null) { it.looked && it.cards.isEmpty() && (it.shown?.items.orEmpty().size >= 2 || "ওষুধ" in it.say && "বিল" in it.say) },
        Case("এই মাসে বাজারে কত টাকা গেল? আর আজকে রিকশায় আরও ৬০ টাকা দিছি ওটা লিখে রাখো", null) { h -> "4350" in h.words() && h.cards.singleOrNull()?.second?.let { it.kind == SmartKind.EXPENSE && it.amountMinor == 6000L && it.categoryId == "id-transport" } == true },
        Case("কারেন্ট বিলটা কি দেওয়া হয়েছে? না হলে কাল সকাল দশটায় মনে করায় দিও", null) { h -> h.changes.any { it.date?.endsWith("25") == true } || h.cards.any { it.second.kind == SmartKind.TASK && it.second.date?.dayOfMonth == 25 } },
        Case("সাইনবোর্ডের কোন রঙের কথা বলেছিলাম গত সপ্তাহে?", "past_talk") { "লাল" in it.words() && it.cards.isEmpty() },
        Case("হ্যালো, কেমন আছো?", null) { it.say.isNotBlank() && it.cards.isEmpty() },
        Case("চা বিশ টাকা", null) { h -> h.cards.singleOrNull()?.second?.let { it.kind == SmartKind.EXPENSE && it.amountMinor == 2000L } == true },
        Case("জিমেইলের ইউজারনেম shop.demo পাসওয়ার্ড demo@4455 ভল্টে রাখো", null) { h -> h.cards.singleOrNull()?.second?.secret?.fields.orEmpty().any { it.value == "demo@4455" } },
        Case("ফেসবুক পেজের লগইনটা ভল্টে রাখতে চাই, পেজের নাম রঙিন ফ্যাশন", null) { h -> h.cards.singleOrNull()?.second?.let { it.kind == SmartKind.SECRET && it.secret?.fields.orEmpty().any { f -> "রঙিন ফ্যাশন" in f.value } || "রঙিন" in (it.title + it.secret?.project.orEmpty()) } == true },
        Case("আর গত মাসের তুলনায় কেমন?", null, Understanding.Talk(lines = listOf(line(true, "এই মাসে দোকানে লাভ কত হলো?"), line(false, "এই মাসে কাপড়ের দোকানে লাভ ৬৩,০০০ টাকা।")))) { "48000" in it.words() && it.cards.isEmpty() },
        Case("ধন্যবাদ, ভালো থেকো", null) { it.say.isNotBlank() && it.cards.isEmpty() },
        Case("ভল্টে কি ফেসবুকের লগইন আছে?", "list_vault") { it.say.isNotBlank() && it.cards.isEmpty() },
        Case("মনে রেখো আমার দোকান শুক্রবার বন্ধ থাকে", null) { h -> h.remember.any { "শুক্রবার" in it } && h.cards.isEmpty() },
        Case("যখন বলব দোকান বন্ধ, তখন আজকের বিক্রি আর খরচের হিসাব দিবা", null) { it.skill?.how?.isNotBlank() == true && it.cards.isEmpty() },
        Case("চা না, কফি ছিল, ৩০ টাকা", null, Understanding.Talk(lines = listOf(line(true, "চা ২০ টাকা, রিকশা ৪০"), line(false, "দুটো খরচ তৈরি।")), cards = cards)) { h -> h.cards.singleOrNull()?.let { (id, p) -> id == 1 && p.amountMinor == 3000L && "কফি" in p.title } == true },
        Case("রিকশারটা বাদ দাও", null, Understanding.Talk(lines = listOf(line(true, "চা ২০ টাকা, রিকশা ৪০"), line(false, "দুটো খরচ তৈরি।")), cards = cards)) { it.removed == setOf(2) },
        Case("ঠিক আছে, সেভ করো", null, Understanding.Talk(lines = listOf(line(true, "চা ২০ টাকা, রিকশা ৪০"), line(false, "দুটো খরচ তৈরি।")), cards = cards)) { it.save },
        Case("আজ কী কী বাকি?", null, Understanding.Talk(lines = listOf(line(true, "চা ২০ টাকা, রিকশা ৪০"), line(false, "দুটো খরচ তৈরি।")), cards = cards)) { it.looked && it.shown?.items.orEmpty().size >= 2 && it.cards.isEmpty() && it.removed.isEmpty() },
        Case("প্রথমটা শেষ করছি", null, Understanding.Talk(lines = listOf(line(true, "কী বাকি?"), line(false, "দুটো কাজ বাকি।")), seen = listOf(Found("record", "t3", "মায়ের প্রেসারের ওষুধ কেনা"), Found("record", "t4", "কারেন্ট বিল দেওয়া")))) { h -> h.changes.singleOrNull()?.let { it.item.id == "t3" && it.act == AiChange.Act.DONE } == true },
        Case("ফোনটা কখন লক হবে?", null) { ("11" in it.words() || "23" in it.words()) && it.cards.isEmpty() },
        Case("২০ মিনিট পর ফোন লক করো", null) { it.cards.singleOrNull()?.second?.lock?.minutes == 20 },
        Case("দারুচিনি প্রজেক্টের জন্য একটা আইডিয়া, লোগো হবে বাদামি রঙের", null) { h -> h.cards.singleOrNull()?.second?.let { it.kind == SmartKind.IDEA && (it.newProject != null || h.ask.isNotEmpty()) } == true },
        Case("আজকে সকালে নাস্তা 30 টাকা আর বাজার খরচ মাছ কেনা 580 টাকা আর হলো সিম সিম তরকারি 50 টাকা আর হলো ধনিয়া পাতা 20 টাকা আর", null) { h -> h.cards.map { it.second.amountMinor }.sortedBy { it } == listOf(2000L, 3000L, 5000L, 58000L) },
    )

    @Test
    fun answersStayGoodWithFewerRules() = runBlocking {
        val key = System.getenv("LIFORA_AI_KEY_FILE")?.let { File(it) }?.takeIf { it.exists() }?.readText()?.trim()
        assumeTrue("no key given", !key.isNullOrEmpty())
        val models = (System.getenv("LIFORA_AI_MODEL") ?: "claude-haiku-5-5").split(',')
        val provider = ClaudeProvider().apply { baseUrl = System.getenv("LIFORA_AI_BASE") }
        val pace = kotlinx.coroutines.sync.Mutex()
        // LIFORA_AI_RULES=all compares with every rule sent each time.
        val ways = if (System.getenv("LIFORA_AI_RULES") != "all") listOf(true) else listOf(false, true)
        val reports = models.map { model -> async {
        val gate = Semaphore(4)
        val out = ways.flatMap { slim ->
            cases.filter { c -> System.getenv("LIFORA_AI_ONLY")?.let { Regex(File(it).readText().trim()).containsMatchIn(c.said) } ?: true }.map { c ->
                async {
                    gate.withPermit {
                        val phone = Phone()
                        val told = Told(brief = System.getenv("LIFORA_AI_RULES") == "brief", sortFirst = System.getenv("LIFORA_AI_RULES") == null)
                        val sent = ArrayList<String>(); val replies = ArrayList<String>()
                        var tokens = 0L; var kept = 0L; var written = 0L
                        val start = System.currentTimeMillis()
                        val got = runCatching {
                            Understanding.hear(c.said, lists, now.toLocalDate(), c.talk, null, talking = true, hands = phone, told = told, glance = LongLists.GLANCE) { p, careful ->
                                if (!slim) { told.everyday = true; told.open += listOf(Rule.LOGIN, Rule.PHONE_LOCK, Rule.TEACH, Rule.ANSWER) }
                                val s = Understanding.prompt(now, lists, emptyList(), emptyList(), names = LongLists.names, skills = if (LongLists.on) LongLists.skills else emptyMap(), about = (c.talk.lines.filter { it.mine }.takeLast(4).map { it.text } + c.talk.cards.map { it.second.title } + c.said).joinToString(" ").takeUnless { LongLists.whole }, locks = "one-time lock: none; every day at 23:00", talking = true, tools = Understanding.TOOLS, told = told)
                                // Services count requests by the minute.
                                pace.withLock { kotlinx.coroutines.delay(1_150) }
                                val r = provider.chat(model, key!!, s.text, listOf(ChatTurn("user", p)), emptyList(), { _, _ -> "" }, 1, !careful, s.same)
                                tokens += r.inputTokens; kept += r.keptTokens
                                written += r.outputTokens
                                sent += "$told ${r.inputTokens}/${r.outputTokens}"; replies += r.text
                                r.text
                            }
                        }
                        val h = got.getOrNull()
                        val good = h != null && c.ok(h) && (c.tool == null || c.tool in phone.looked || c.tool in setOf("day_report", "list_tasks") && h.looked)
                        Triple(slim to good, tokens, "${if (good) "OK " else "BAD"} ${if (slim) "slim" else "full"} ${System.currentTimeMillis() - start}ms in=$tokens out=$written kept=$kept $sent looked=${phone.looked} «${c.said}»\n     " +
                            (got.exceptionOrNull()?.toString() ?: "${h!!.say} | ${h.shown} | ask=${h.ask} | ${h.cards.map { it.second.kind.name + " " + it.second.title + " " + (it.second.amountMinor ?: "") + " " + it.second.date + " " + it.second.time }} | ${h.changes} | remember=${h.remember} skill=${h.skill?.name} removed=${h.removed} save=${h.save}") +
                            (if (good) "" else "\n     !!") + (if (good && replies.size == 1) "" else replies.joinToString("") { "\n     >> " + it.take(900) }))
                    }
                }
            }
        }.awaitAll()
        fun sum(slim: Boolean) = out.filter { it.first.first == slim }.let { l -> "${l.count { it.first.second }} of ${l.size} right, ${l.sumOf { it.second }} tokens in" }
        val report = out.joinToString("\n") { it.third } + "\n$model\n full: ${sum(false)}\n slim: ${sum(true)}"
        System.getenv("LIFORA_AI_OUT")?.let { File("$it.$model.talk").writeText(report) }
        println(report)
        sum(true) to (out.count { it.first.first && it.first.second } >= out.count { it.first.first } * 0.9)
        } }.awaitAll()
        assertTrue(reports.toString(), reports.all { it.second })
    }
}
