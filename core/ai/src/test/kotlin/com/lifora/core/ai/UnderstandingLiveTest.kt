package com.lifora.core.ai

import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartKind.*
import com.lifora.core.model.smart.SmartProposal
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicLong

/**
 * Real sentences through a real AI, to measure the prompt. Skipped unless LIFORA_AI_KEY_FILE names a file with a Claude
 * key (LIFORA_AI_BASE and LIFORA_AI_MODEL are optional; LIFORA_AI_OUT gets the report). Costs a little on that key.
 */
class UnderstandingLiveTest {
    /** One expected entry: kind, amount in taka, words of which one must be in its title or items, and a check of the rest. */
    private class Want(val kind: SmartKind, val taka: Double? = null, vararg val words: String, val also: (SmartProposal) -> Boolean = { true })
    private class Case(val said: String, vararg val want: Want)

    private val now = LocalDateTime.of(2026, 12, 24, 14, 30) // Thursday afternoon
    private fun day(d: Int): (SmartProposal) -> Boolean = { it.date?.dayOfMonth == d }
    private fun at(h: Int, d: Int? = null): (SmartProposal) -> Boolean = { it.time?.hour == h && (d == null || it.date?.dayOfMonth == d) }

    private fun named(id: String, info: String = "") = Understanding.Lists.Named("id-$id", id, info)
    private val lists = Understanding.Lists(
        accounts = mapOf("a1" to named("Cash", "CASH"), "a2" to named("বিকাশ পার্সোনাল", "BKASH"), "a3" to named("দোকানের বিকাশ", "BKASH, for কাপড়ের দোকান"), "a4" to named("ইসলামী ব্যাংক", "BANK")),
        businesses = mapOf("b1" to named("personal"), "b2" to named("কাপড়ের দোকান")),
        categories = listOf("groceries", "transport", "food_out", "medicine", "bills", "education", "clothing", "family", "gifts", "rent", "other_expense").mapIndexed { i, c -> "c${i + 1}" to named(c, "expense") }.toMap() +
            listOf("salary", "sales", "other_income").mapIndexed { i, c -> "c${i + 12}" to named(c, "income") }.toMap(),
        people = listOf("রহিম", "Karim Uddin", "সুমন"),
    )

    private fun cat(id: String): (SmartProposal) -> Boolean = { it.categoryId == "id-$id" }
    private fun acc(id: String): (SmartProposal) -> Boolean = { it.accountId == "id-$id" }
    private fun login(user: String?, pass: String): (SmartProposal) -> Boolean = { p ->
        val f = p.secret!!.fields.associate { it.type.name to it.value }
        (user == null || f["USERNAME"].equals(user, true) || f["EMAIL"].equals(user, true) || f["PHONE"] == user) && (f["PASSWORD"] ?: f["PIN"]) == pass && pass !in p.line() && pass !in p.body
    }

    private val cases = listOf(
        Case("আচ্ছা আজকের সকালে চিংড়ি মাছ বাবদ 450 টাকা উঠাও", Want(EXPENSE, 450.0, "চিংড়ি", also = cat("groceries"))),
        Case("আজকে ঔষধ কিনতে হবে নাপা এলসেট আর সেকলো রাত 8টার পর থেকে অ্যালার্ম দিয়ে মনে করাবা যতক্ষণ না কিনবো", Want(SHOPPING, null, "নাপা", "Napa") { it.items.size == 3 && it.items.all { i -> i.medicine } && it.time?.hour == 20 && it.keepReminding && it.alarm }),
        Case("চিংড়ি ৪৫০ আর রিকশা ৬০ টাকা, আর রাতে নাপা কিনতে হবে", Want(EXPENSE, 450.0, "চিংড়ি"), Want(EXPENSE, 60.0, "রিকশা", also = cat("transport")), Want(SHOPPING, null, "নাপা", "Napa")),
        Case("সাড়ে চারশ টাকার বাজার করলাম", Want(EXPENSE, 450.0, "বাজার")),
        Case("দেড় হাজার টাকা কারেন্ট বিল দিলাম বিকাশ থেকে", Want(EXPENSE, 1500.0, "বিল", "বিদ্যুৎ") { cat("bills")(it) }),
        Case("রহিমকে পাঁচ হাজার টাকা ধার দিলাম আগামী মাসের দশ তারিখে দিবে", Want(LEND, 5000.0, "ধার", "রহিম") { it.person == "রহিম" && it.date?.dayOfMonth == 10 && it.date?.monthValue == 1 }),
        Case("করিম উদ্দিনের কাছ থেকে দুই হাজার টাকা ধার নিলাম", Want(BORROW, 2000.0, "ধার", "Karim", "করিম") { it.person?.contains("Karim") == true || it.person?.contains("করিম") == true }),
        Case("আজকে দোকানে বিক্রি হইছে বারো হাজার পাঁচশো টাকা", Want(INCOME, 12500.0, "বিক্র") { it.businessUnitId == "id-কাপড়ের দোকান" && cat("sales")(it) }),
        Case("বেতন পাইলাম পঁয়ত্রিশ হাজার টাকা ইসলামী ব্যাংকে", Want(INCOME, 35000.0, "বেতন") { cat("salary")(it) && acc("ইসলামী ব্যাংক")(it) }),
        Case("ইসলামী ব্যাংক থেকে দশ হাজার টাকা ক্যাশ তুললাম", Want(TRANSFER, 10000.0)),
        Case("কাল সকাল দশটায় ডাক্তারের কাছে যাইতে হবে মনে করায় দিও", Want(TASK, null, "ডাক্তার", also = at(10, 25))),
        Case("কালকে বিকাল পাঁচটায় ব্যাংকে গিয়ে পঞ্চাশ হাজার টাকা জমা দিতে হবে", Want(TASK, null, "ব্যাংক", also = at(17, 25))),
        Case("আধা ঘণ্টা পর ফোনটা লক করে দিও", Want(PHONE_LOCK) { it.lock?.minutes == 30 }),
        Case("আর মাত্র বিশ মিনিট মোবাইল চালাবো তারপর যেন অটোমেটিক বন্ধ হয়ে লক হয়ে যায়", Want(PHONE_LOCK) { it.lock?.minutes == 20 }),
        Case("প্রতিদিন রাত এগারোটায় ফোন লক হবে", Want(PHONE_LOCK) { it.lock?.regular == true && it.lock?.time?.hour == 23 && it.lock?.days.isNullOrEmpty() }),
        Case("ফোন লকের টাইমারটা বাতিল করো", Want(PHONE_LOCK) { it.lock?.off == true }),
        Case("রাত দশটায় মনে করায় দিও ফোন রেখে ঘুমাইতে হবে", Want(TASK, null, "ঘুম", "ফোন", also = at(22))),
        Case("ভাবতেছি একটা নতুন ল্যাপটপ কিনবো আশি হাজার টাকার মধ্যে", Want(IDEA, null, "ল্যাপটপ")),
        Case("শুক্রবারে জুম্মার পর সুমনের সাথে মিটিং আছে", Want(TASK, null, "মিটিং", "সুমন", also = day(25))),
        Case("প্রতি মাসের এক তারিখে বাড়ি ভাড়া দিতে হবে মনে করাইয়া দিবা", Want(TASK, null, "ভাড়া") { it.repeat == "MONTHLY" && it.date?.dayOfMonth == 1 }),
        Case("চাল পাঁচ কেজি ডাল দুই কেজি আর এক লিটার তেল আনতে হবে", Want(SHOPPING, null, "চাল") { it.items.size == 3 && it.items.none { i -> i.medicine } && it.items.all { i -> i.quantity.isNotBlank() } }),
        Case("গতকাল রাতে বন্ধুদের সাথে খাইছি বিল আসছে নয়শো আশি টাকা", Want(EXPENSE, 980.0, "খা") { cat("food_out")(it) && day(23)(it) }),
        Case("ওয়াইফাই এর পাসওয়ার্ড হইলো এবিসি এক দুই তিন চার", Want(SECRET, also = login(null, "abc1234"))),
        Case("জিমেইল ইউজার নেম আর কে রহমান পাসওয়ার্ড সানি অ্যাট নাইন নাইন", Want(SECRET, also = login("rkrahman", "sani@99"))),
        Case("আমাদের লাইপোরা অ্যাপের ভয়েসের জন্য যে জেমিনাই কি ব্যবহার হয় ওটা রহিমা খাতুন নামের গুগল একাউন্ট থেকে আনা, এটা অ্যাপস ডিটেইলে লিখে রাখো", Want(SECRET) { p ->
            p.secret?.project.equals("Lifora", true) && p.secret?.service.equals("Gemini", true) && p.secret!!.fields.any { "রহিমা খাতুন" in it.value } && p.secret!!.fields.any { it.type.name == "SECRET" && it.value.isEmpty() }
        }),
        Case("উবান্টু সার্ভারের ইউজারনেম এ বি রহিম পাসওয়ার্ড রহিম ওয়ান টু থ্রি", Want(SECRET, also = login("abrahim", "rahim123"))),
        Case("আইডিয়া মাথায় আসলো দোকানের জন্য একটা ফেসবুক পেজ খুলে লাইভে কাপড় বিক্রি করা যায়", Want(IDEA, null, "ফেসবুক", "লাইভ", "Facebook")),
        Case("নোট রাখো মায়ের প্রেসার আজকে একশো চল্লিশ বাই নব্বই", Want(NOTE, null, "প্রেসার", "রক্তচাপ") { "140" in it.title + it.body || "১৪০" in it.title + it.body }),
        Case("lunch 250 tk with client from bkash personal", Want(EXPENSE, 250.0, "unch", "লাঞ্চ", "লঞ্চ", "খাবার", also = acc("বিকাশ পার্সোনাল"))),
        Case("রিকশা ভাড়া ত্রিশ টাকা", Want(EXPENSE, 30.0, "রিকশা", also = cat("transport"))),
        Case("আলু ৮০ পেঁয়াজ ১২০ আর মরিচ ৪০ টাকা দিয়ে কিনলাম", Want(EXPENSE, 240.0, "আলু", "সবজি", "বাজার")),
        Case("সুমন পাঁচশো টাকা ফেরত দিছে", Want(INCOME, 500.0, "ফেরত", "সুমন")),
        Case("মেয়ের স্কুলের বেতন বাইশশো টাকা দিলাম আর খাতা কিনছি একশো বিশ টাকার", Want(EXPENSE, 2200.0, "স্কুল", also = cat("education")), Want(EXPENSE, 120.0, "খাতা")),
        Case("আধা ঘন্টা পর গ্যাসের চুলা বন্ধ করার কথা মনে করাও", Want(TASK, null, "চুলা") { it.time?.hour == 15 && it.time?.minute == 0 }),
        Case("প্রতিদিন রাত দশটায় প্রেসারের ওষুধ খাওয়ার কথা মনে করাবা", Want(TASK, null, "ওষুধ") { it.time?.hour == 22 && it.repeat == "DAILY" }),
        Case("দোকানের জন্য শান্তিপুরি কাপড় আনছি পঁচিশ হাজার টাকার দোকানের বিকাশ থেকে দিছি", Want(EXPENSE, 25000.0, "কাপড়") { acc("দোকানের বিকাশ")(it) && it.businessUnitId == "id-কাপড়ের দোকান" }),
        Case("আম্মুকে তিন হাজার টাকা পাঠাইলাম", Want(EXPENSE, 3000.0, "আম্মু", "মা", also = cat("family"))),
        Case("পরশু দিন সকালে গাড়ির কাগজ রিনিউ করতে হবে আর আজকে তেল ভরছি পাঁচশো টাকার", Want(TASK, null, "কাগজ", also = day(26)), Want(EXPENSE, 500.0, "তেল")),
        Case("যতক্ষণ না পর্যন্ত করিমকে ফোন দিব ততক্ষণ মনে করাইতে থাকবা সন্ধ্যা সাতটা থেকে", Want(TASK, null, "ফোন") { at(19)(it) && it.keepReminding }),
        Case("ডিম এক ডজন একশো পঞ্চাশ টাকা দাম দেখলাম", Want(NOTE, null, "ডিম")),
        Case("মোবাইলে একশো টাকা রিচার্জ করছি", Want(EXPENSE, 100.0, "রিচার্জ")),
        Case("আড়াই হাজার টাকা দিয়া একটা শার্ট আর একটা প্যান্ট কিনলাম", Want(EXPENSE, 2500.0, "শার্ট", also = cat("clothing"))),
    )

    @Test
    fun realSentencesAreUnderstood() = runBlocking {
        val key = System.getenv("LIFORA_AI_KEY_FILE")?.let { File(it) }?.takeIf { it.exists() }?.readText()?.trim()
        assumeTrue("no key given", !key.isNullOrEmpty())
        val model = System.getenv("LIFORA_AI_MODEL") ?: "claude-haiku-5-5"
        val provider = ClaudeProvider().apply { baseUrl = System.getenv("LIFORA_AI_BASE") }
        val habits = listOf("\"চাল\" → EXPENSE, c1, a1", "\"অফিসে যাওয়া\" → EXPENSE, c2, a1")
        val gate = Semaphore(6)
        val tokensIn = AtomicLong(); val tokensOut = AtomicLong(); val calls = AtomicLong()
        val lines = cases.mapIndexed { i, c ->
            async {
                // Services count requests by the minute.
                kotlinx.coroutines.delay(i * 1_300L)
                gate.withPermit {
                    val start = System.currentTimeMillis()
                    val got = runCatching {
                        val told = Understanding.Told.of(c.said, null)
                        Understanding.hear(c.said, lists, now.toLocalDate(), told = told) { prompt, careful ->
                            val system = Understanding.prompt(now, lists, habits, emptyList(), names = listOf("Lifora"), told = told).text
                            val r = provider.chat(model, key!!, system, listOf(ChatTurn("user", prompt)), emptyList(), { _, _ -> "" }, 1, !careful)
                            tokensIn.addAndGet(r.inputTokens); tokensOut.addAndGet(r.outputTokens); calls.incrementAndGet()
                            r.text
                        }.cards.map { it.second }
                    }
                    val ms = System.currentTimeMillis() - start
                    val list = got.getOrDefault(emptyList())
                    val wrong = buildList {
                        got.exceptionOrNull()?.let { add("error ${(it as? AiException)?.kind} ${it.message?.take(160)}") }
                        if (list.size != c.want.size) add("${list.size} entries, wanted ${c.want.size}")
                        val left = list.toMutableList()
                        c.want.forEach { w ->
                            val p = left.firstOrNull { it.kind == w.kind && (w.taka == null || it.amountMinor == (w.taka * 100).toLong()) }
                            if (p == null) add("no ${w.kind} ${w.taka ?: ""}") else {
                                left -= p
                                val text = p.title + " " + p.items.joinToString(" ") { it.name }
                                if (w.words.isNotEmpty() && w.words.none { it in text }) add("${w.kind} words")
                                if (!w.also(p)) add("${w.kind} details")
                            }
                        }
                    }
                    val shown = list.joinToString("\n     ") { p ->
                        "${p.kind} «${p.title}» ${p.body.take(120)} ${p.amountMinor?.div(100.0) ?: ""} ${p.date ?: ""} ${p.time ?: ""} rem=${p.remind} keep=${p.keepReminding} alarm=${p.alarm} ${p.repeat ?: ""} " +
                            "acc=${p.accountId} biz=${p.businessUnitId} cat=${p.categoryId} who=${p.person} ${p.items} ${p.secret?.fields?.map { it.type.name + "=" + it.value } ?: ""} unsure=${p.unsure}"
                    }
                    (wrong.isEmpty()) to "${if (wrong.isEmpty()) "OK " else "BAD"} ${ms}ms ${c.said}\n     $shown" + if (wrong.isEmpty()) "" else "\n     !! $wrong"
                }
            }
        }.awaitAll()
        val good = lines.count { it.first }
        val report = lines.sortedBy { it.first }.joinToString("\n") { it.second } + "\n$model: $good of ${lines.size} right, ${calls.get()} calls, in ${tokensIn.get()} out ${tokensOut.get()} tokens, " +
            "\$${AiPrices.estimateUsd(model, tokensIn.get(), tokensOut.get())}"
        System.getenv("LIFORA_AI_OUT")?.let { File(it).writeText(report) }
        println(report)
        assertTrue("$good of ${lines.size}", good >= lines.size * 0.9)
    }
}
