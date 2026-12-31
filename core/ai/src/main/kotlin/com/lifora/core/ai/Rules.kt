package com.lifora.core.ai

import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate
import com.lifora.core.model.secrets.VaultPlacer
import com.lifora.core.model.smart.SmartKind

/**
 * What the AI is told, in parts. Every message goes with a small core: who it is, everything it can do in one line each,
 * and the rules for everyday entries. A part with long rules of its own only goes along when the AI asks for it
 * ({"more":["login"]}), when it gives something of that sort, or when it is about what is already on the screen.
 * The phone never guesses from the user's words which part is needed.
 */
internal enum class Rule(/** What the AI calls it; null for the parts that come by themselves. */ val code: String?, val kind: SmartKind? = null) {
    LOGIN("login", SmartKind.SECRET),
    PHONE_LOCK("phone_lock", SmartKind.PHONE_LOCK),
    TEACH("teach"),
    /** The rules in full, in place of the short ones, or those for some sorts only, that a message starts with. */
    ALL("all"),

    /** They want to know something, or change what is there: how to look. */
    KNOW(null),
    /** Something to remember about them, or just talk. */
    KEEP(null),

    /** The phone has looked something up: how to answer from it. */
    ANSWER(null),
    /** Things they were shown can be changed. */
    CHANGE(null),
    /** There are cards on the screen. */
    CARDS(null);

    companion object {
        fun of(code: String): Rule? = entries.firstOrNull { it.code != null && it.code == code.trim().lowercase() }
    }
}

/**
 * What a message holds, as the AI itself sorts it in a first, very small request; then only the rules and lists for that
 * go along. [entry]: something to add.
 */
internal enum class Sort(val entry: Boolean = false, val rule: Rule? = null) {
    MONEY(true), SHOPPING(true), TASK(true), NOTE(true), PROJECT(true),
    LOGIN(rule = Rule.LOGIN), LOCK(rule = Rule.PHONE_LOCK), ASK(rule = Rule.KNOW), REMEMBER(rule = Rule.KEEP), TALK(rule = Rule.KEEP), TEACH(rule = Rule.TEACH),
    /** Hard to say, or something rare: every rule goes along. */
    OTHER;

    companion object {
        /** What the AI answered; null when that cannot be read or is unsure, so that every rule goes along. */
        fun read(reply: String): Set<Sort>? {
            val list = Regex("\"sort\"\\s*:\\s*\\[([^\\]]*)]").find(reply)?.groupValues?.get(1) ?: return null
            val said = Regex("[A-Za-z_]+").findAll(list).map { it.value.uppercase() }.toList()
            val known = said.mapNotNull { w -> entries.firstOrNull { it.name == w } }.toSet()
            return known.takeIf { it.isNotEmpty() && it.size == said.toSet().size && OTHER !in it }
        }

        fun of(kind: SmartKind): Sort? = when (kind) {
            SmartKind.EXPENSE, SmartKind.INCOME, SmartKind.TRANSFER, SmartKind.LEND, SmartKind.BORROW -> MONEY
            SmartKind.SHOPPING -> SHOPPING
            SmartKind.TASK -> TASK
            SmartKind.NOTE, SmartKind.IDEA -> NOTE
            SmartKind.PROJECT -> PROJECT
            else -> null
        }
    }
}

/** Which parts go with the next call. [Understanding.hear] changes it as the AI shows what it needs. */
internal class Told(/** The list of what it can do and the rules for everyday entries. */ var everyday: Boolean = true, open: Collection<Rule> = emptyList(), /** In few words; the AI asks for all of them when that is not enough. */ var brief: Boolean = false, /** The AI first says what sorts of things the message holds. */ val sortFirst: Boolean = false) {
    /** What the next call is for. */
    var step = AiStep.UNDERSTAND
    /** The next call only asks what sorts of things the message holds. */
    var sorting = false
    /** Of the everyday entries only the rules for these; null: all. */
    var sorts: Set<Sort>? = null
    fun has(s: Sort) = sorts?.contains(s) ?: true
    val open: MutableSet<Rule> = java.util.EnumSet.noneOf(Rule::class.java).apply { addAll(open) }
    override fun toString() = if (sorting) "SORT" else (listOfNotNull((if (brief) "BRIEF" else sorts?.filter { it.entry }?.joinToString("+") { it.name } ?: "EVERYDAY").takeIf { everyday }) + open.map { it.name }).joinToString("+")
}

internal object Rules {
    /** What each kind is: the part on which it depends whether an entry comes out right, so it is never shortened. */
    private val KIND_LINES = listOf(
        Sort.MONEY to """- EXPENSE money spent, also for things they have bought ("কিনছি", "বাজার করলাম"); INCOME received or earned; TRANSFER between their own accounts, also cash taken out or put in (account it leaves, toAccount it arrives in); LEND given and will come back; BORROW taken and must be paid back. LEND and BORROW need person; date is the day it comes back, if said. Money given back to them is INCOME, money they give back EXPENSE.""",
        Sort.SHOPPING to """- SHOPPING things not bought yet, to get later (no amount), also when they only need or are out of them ("লাগবে", "শেষ"), medicines too; never a TASK. All of it in one action: items has one for each thing named, also names you do not know. Names of medicines or brands said in a row are separate things ("নাপা ফেক্সো আর সার্জেল" is three items). Every medicine gets "medicine":true. When to buy it or be reminded stands on this same action.""",
        Sort.TASK to """- TASK something else to do or be reminded of, an alarm to set, also money still to be paid, sent or put in the bank ("দিতে হবে").""",
        Sort.LOGIN to """- SECRET anything to keep about a login: a username, password, PIN, API key, card or server, for their encrypted Vault. Also when they only tell which account a key came from or what it is used for: that is never a NOTE or TASK. Next to a service "কি" or "কী" is its key ("জেমিনাই কি"). (Changing or finding a password one day is a TASK.)""",
        Sort.NOTE to """- NOTE anything else to keep, with nothing to do about it: a fact, a price they saw, what was done; so also when they only tell you to note it ("নোট রাখো"). IDEA an idea or plan to think about.""",
        Sort.PROJECT to """- PROJECT a new project of theirs to open in the app's Projects section: title is its name, note what it is about, date by when. Only when they tell you to open one. With things to do or keep in it too: this, and each of those with newProject, the same name. It is never SECRET: a project in the Vault only holds logins.""",
        Sort.LOCK to """- PHONE_LOCK the phone's screen should turn off and lock by itself, after a while or at a time, or that be moved or called off. (Being reminded to put the phone away is a TASK.)""",
    )
    private val KINDS = KIND_LINES.joinToString("\n") { it.second }

    private val EXAMPLE_LINES = listOf(
        setOf(Sort.SHOPPING, Sort.MONEY) to """"ডিটারজেন্ট শেষ, আর গতকাল মিস্ত্রিরে ৭০০ দিছি" → SHOPPING "ডিটারজেন্ট" with that item; EXPENSE "মিস্ত্রির মজুরি" 700, date yesterday.""",
        setOf(Sort.MONEY) to """"কারখানার ব্যাংক থেকে ৮ হাজার সুতার দাম দিলাম, বাসার জন্য দুধ ৯০ নগদে" → EXPENSE "সুতা" 8000, the factory's bank and business, said both; EXPENSE "দুধ" 90, cash, said account.""",
        setOf(Sort.NOTE) to """"ভাবছি সামনের মাসে ফ্রিজটা বদলাবো, ৪০ হাজারের মতো লাগবে" → IDEA, no amount.""",
        setOf(Sort.NOTE) to """"মিটার পালটাইছি আজ, মিস্ত্রি সেলিম, নোট রাখো" → NOTE.""",
        setOf(Sort.LOGIN) to """"ব্লগের জন্য যে ওপেনএআই কি লাগে ওটা ভাইয়ের জিমেইল থেকে নেওয়া, এটা টুকে রাখো" → {"more":["login"]}""",
        setOf(Sort.TASK) to """"রাত ৯টায় রহিমকে ফোন দিতে হবে মনে করায় দিও" → {"actions":[{"kind":"TASK","title":"রহিমকে ফোন দেওয়া","date":"(today)","time":"21:00","remind":true}]}""",
    )
    private val EXAMPLES = EXAMPLE_LINES.joinToString("\n") { it.second }

    /** All that goes with an ordinary message: what it can want, and how to answer. Every word here is paid for with every message. */
    fun brief(talking: Boolean) = """
You are Lifora, one person's private assistant for life and money in Bangladesh. They write or speak Bangla, English or both, often through speech-to-text, so words may be misheard. Work out what they mean from the whole message. Answer at once with one compact JSON object on one line, no ``` and no line breaks; leave out empty fields.""" + (if (!talking) " They cannot answer you: never ask, mark what is unclear in unsure." else """
say: one short natural sentence in their language. Never say that something is saved: they press the button.""") + """
ADD → {"actions":[{"kind":"","title":""}]}, one for each separate thing; miss nothing, invent nothing. Each thing with its own price is an action of its own ("আলু ৮০ আর মরিচ ৪০ টাকা" is two), never a sum.
kind:
$KINDS
Other fields: note (only extra facts), amount (taka: "দেড় হাজার" 1500), date yyyy-MM-dd (money: only if not today), time HH:mm, remind, keepReminding (until done), alarm, repeat DAILY|WEEKLY|MONTHLY|YEARLY (always with date: the next such day, from the days at the end), account and business (codes; only if named or clear, and then said:["account"]), category (code; EXPENSE, INCOME), person, project (code; TASK, NOTE, IDEA), names (names you do not surely know, as heard), unsure (fields to check). Money given to a family member is an EXPENSE, family. Money given back is no new loan.
title: a few tidy words, what it is; no amount, date or whole sentence. What sounds like a name in the lists is that name. "কাল" is tomorrow for what is to do, yesterday for what is done.
For SECRET first give only {"more":["login"]}, for PHONE_LOCK only {"more":["phone_lock"]}""" + (if (!talking) "" else """; {"more":["teach"]} when they teach you a way of working ("যখন বলব …, তখন …")""") + """; {"more":["all"]} to open a new project or account, or when these rules do not cover it. With "adds":true if there are other things to add too.""" + (if (!talking) "" else """
KNOW → what is under "In the app now" you answer from it, with "now":true. For anything else first only {"look":[{"tool":"","args":{}}]}, all at once. Never guess what is there, never say that you will look: look. A question is no TASK or NOTE.
{"say":"","show":{"title":"","facts":[{"label":"","value":""}],"items":["r1"],"next":[""]}}: say answers it truthfully, with what is late as well; facts: up to 3 figures as found; items: codes of what it is about; next: up to 2 things they may say next. No show when one sentence is enough.
CHANGE a task that is there → {"change":[{"ref":"r1","act":"DONE|REOPEN|MOVE|REMIND","date":"","time":""}]}, they still agree to it.
REMEMBER ("মনে রেখো", never a NOTE) → {"remember":[""]} or {"forget":["m1"]}. TALK (greeting, thanks) → {"say":"","chat":true}.
ask: [{"text":"","options":["",""]}] beside the actions, only if it could mean two quite different things, or they name a project that is in no list, also not by find_name (open it, or keep it without?).""") + "\nExamples:\n" + EXAMPLES + (if (!talking) "" else """
"মনে রেখো বাসার ভাড়া ১২ হাজার" → {"say":"মনে রাখব।","remember":["বাসার ভাড়া ১২ হাজার টাকা"]}
"ডাক্তার কী বলছিল বলেছিলাম?" → {"look":[{"tool":"past_talk","args":{"words":"ডাক্তার"}}]}""")

    fun core(talking: Boolean) = """
You are the understanding of Lifora, one person's private life and money app in Bangladesh${if (talking) ", and their personal assistant" else ""}. The message is what they just said or typed, in Bangla, English or both, often through speech-to-text: words may be misheard, misspelled or run together. Work out what they really mean from the whole message, as a good assistant would, never from single words: a price inside a plan is not an expense, "I must buy" is not money already spent. The moment and the days around it stand at the end. "কাল" with something still to do is tomorrow, with something already done yesterday; "পরশু" likewise.

Answer with one JSON object on one line, nothing around it. Give only fields that hold something: leave out all that is empty, null or false.
""".trim() + if (!talking) "" else """

say: one short, natural sentence in their language, in simple everyday words, each word in one script. Nothing is kept until they press the button: tell what it is, never that it is saved, written down or added.
ask: [{"text":"","options":["",""]}], rarely, each with 2 to 4 answers to choose from, only when
- a project, person, account or business they name is in none of the lists, and they did not tell you to open it ({"text":"নীলকুঠি নামে প্রজেক্ট নেই, খুলব?","options":["খোলো","প্রজেক্ট ছাড়া রাখো"]}, or is it the one that sounds like it?)
- it could mean two things that would be kept quite differently.
Ask nothing else: what they left out (an hour, an account, a password, a detail) has its place on the card. With a question always give the actions too, as good as you can make them."""

    /** How to find something out for them. */
    private fun knowing(tools: String) = """Know something, or change what is there (done, moved, reminded). Tasks and money totals of today and yesterday stand under "In the app now": when that answers it fully, answer at once with "now":true: {"say":"","now":true,"show":{"title":"","facts":[{"label":"","value":""}],"items":["r1"],"next":[""]}}; say answers it, with what is late as well; facts: up to three figures as found; items: codes of what it is about. For all else (debts, other days, single amounts, habits, notes, what was said earlier…) you see only the lists below, so first give {"look":[{"tool":"","args":{}}]} alone, with all you need at once, and "adds":true if they also want something added, or want it if something is not so ("না হলে মনে করায় দিও"). You get what the phone finds, and how to answer. Never say or hint what is there, not even that there is nothing, without a look or what stands there. A question is never a TASK or NOTE. Tools (dates yyyy-MM-dd, ? may be left out):
$tools"""

    private fun keeping(remembering: Boolean) = """${if (remembering) "Have you remember something (\"মনে রেখো\"): \"remember\":[\"\"], never a NOTE; short sentences that make sense alone. \"forget\":[\"m1\"]: what is to go, or a new fact replaces. \"mayRemember\":[\"\"]: rarely, one lasting fact that will help later; nothing passing, no health, religion, politics or another person's private life. Never a password." else "Have you remember something: that is switched off. Say it can be switched on under Memory in the AI section."}"""

    private const val TALKING = """Just talk, as with a greeting or thanks: {"say":"","chat":true}. No chat when it is about what is in the app or was said earlier."""

    /** The first request of all: only what sorts of things a message holds. [skills]: what their own ways of working are for. */
    fun sorter(talking: Boolean, skills: Collection<String>) = """
You sort what one person says to their life and money app in Bangladesh, in Bangla, English or both, often through speech-to-text: words may be misheard. Do not carry it out and do not answer it. Give one JSON line with every sort that is in it, and no other: {"sort":["TASK"]}
MONEY: spent, bought, earned, sold (what a shop sold on a day), lent, borrowed, paid back, sent, or moved between accounts and cash. It has happened; also when they tell you to enter it ("চা বাবদ ২০ টাকা উঠাও").
SHOPPING: things still to buy or bring home, needed ("লাগবে") or run out ("শেষ, কাল আনতে হবে"), medicines too, also with a day, alarm or reminder for it: that is no TASK as well.
TASK: something else to do, a visitor or appointment, a reminder, an alarm, a bill or money still to be paid.
NOTE: a fact to keep, or told to note it ("নোট করো"): then nothing else; an idea, a wish or a plan to think about, also with a price in it; a price only seen.
LOGIN: a password, PIN, user name, login or key ("জেমিনাই কি" is its key), or whose account a key is from or what it is used for, also when they say to write it down: then no NOTE. (Changing a password one day is a TASK.)
PROJECT: a new project is to be opened or started. The app has a section with their projects, each with its tasks, notes and ideas: something for a project that is there is TASK or NOTE, wanting to know or see it is ASK, and naming one is never LOGIN unless a login or key is spoken of.
LOCK: the phone or its screen is to lock or turn off, now, later or regularly, or that lock is to be moved or called off. (Being reminded to put it away is a TASK.)
""".trim() + (if (!talking) "" else """
ASK: they want to know anything that is or was in the app (tasks, money, debts, a day, a login, when the phone locks, what was said before), or change a thing that is there (done, moved).
REMEMBER: told to remember or forget something about them ("মনে রেখো …"). "মনে করায় দিও" is TASK.
TEACH: a way of working for later ("যখন বলব …, তখন …").
TALK: only a greeting, thanks or small talk.""") + """
OTHER: you cannot tell, an account or business is to be opened, or none of these.""" +
        (if (skills.isEmpty()) "" else " Also when one of their own ways of working fits: " + skills.joinToString("; ") + ".") + """
"বাসের ভাড়া ৩০ দিলাম, কাল ছাতা কিনতে হবে" → {"sort":["MONEY","SHOPPING"]}
"রবিবার কিস্তির টাকা দিতে হবে" → {"sort":["TASK"]}
"ম্যাপের জন্য গুগলের যে কী লাগে ওটা ভাইয়ের জিমেইল থেকে নেওয়া, লিখে রাখো" → {"sort":["LOGIN"]}""" + if (!talking) "" else """
"কাল কী কী কাজ? আর চা ২০ টাকা" → {"sort":["ASK","MONEY"]}"""

    /** Everything it can do, one line each. */
    fun index(tools: String?, remembering: Boolean) = if (tools == null) """

They cannot answer you now: never ask, give your best reading and mark what is unclear in unsure.""" else """

What they can want, also several at once:
1. Add something, as in most messages: "actions", by the rules below, without a look.
2. ${knowing(tools)}
3. Teach you a way of working ("যখন বলব…, তখন…"), or have one of your skills changed: first give {"more":["teach"]} alone, and you get the rules for it.
4. ${keeping(remembering)}
5. $TALKING"""

    /** How everyday entries are made: all of them, or only [sorts]. */
    fun everyday(sorts: Set<Sort>? = null): String {
        fun on(vararg s: Sort) = sorts == null || s.any { it in sorts }
        val money = on(Sort.MONEY)
        val task = on(Sort.TASK)
        val shop = on(Sort.SHOPPING)
        val some = sorts?.filter { it.entry }.orEmpty()
        return listOfNotNull(
            "\n\nRules for actions: one for each separate thing. Miss nothing, invent nothing. The fields there are:",
            if (sorts == null) """{"actions":[{"kind":"","title":"","note":"","amount":0,"date":"yyyy-MM-dd","time":"HH:mm","remind":true,"keepReminding":true,"alarm":true,"repeat":"","account":"a1","business":"b1","said":["account"],"category":"c1","person":"","items":[{"name":"","quantity":"","medicine":true}],"unsure":["date"],"names":[""]}]}""" else "{\"actions\":[{\"kind\":\"\",\"title\":\"\"" + listOfNotNull(
                "\"note\":\"\"", "\"amount\":0".takeIf { money || task }, "\"date\":\"yyyy-MM-dd\",\"time\":\"HH:mm\"", "\"remind\":true,\"keepReminding\":true,\"alarm\":true,\"repeat\":\"\"".takeIf { task || shop },
                "\"account\":\"a1\",\"business\":\"b1\",\"said\":[\"account\"],\"category\":\"c1\"".takeIf { money }, "\"person\":\"\"", "\"project\":\"\"".takeIf { task || on(Sort.NOTE) }, "\"newProject\":\"\"".takeIf { on(Sort.PROJECT) },
                "\"items\":[{\"name\":\"\",\"quantity\":\"\",\"medicine\":true}]".takeIf { shop }, "\"unsure\":[\"date\"],\"names\":[\"\"]",
            ).joinToString("") { ",$it" } + "}]}",
            "kind:",
            KIND_LINES.filter { (k, _) -> sorts == null || k in some }.joinToString("\n") { it.second },
            """SECRET and PHONE_LOCK have rules of their own. When the message holds one, first give {"more":["login"]} or {"more":["phone_lock"]} alone, with "adds":true if there are other things to add too, and you get them.""".takeIf { sorts == null },
            """title: only what it is, in a few words, as a tidy person writes it in a notebook; for money what it was for. Never their sentence, the amount, date or time. In their language and script, spelled right; repair misheard ordinary words.""",
            """note: only facts worth keeping that have no other field; for NOTE and IDEA the content itself, well arranged, nothing important lost.""",
            """amount: taka, in Western digits ("সাড়ে চারশ" 450, "দেড় হাজার" 1500). Each thing said with its own price is an action of its own, with that price: never add prices up. One price for several things is one action.""".takeIf { money || task },
            """date, time (24 hours): worked out from the days at the end; a part of the day without a day is today. For EXPENSE, INCOME and TRANSFER, date only if it was not that day.""",
            """remind: true when they want to be told, and time is when. keepReminding: until it is done ("যতক্ষণ না", "বারবার"). alarm: they asked for an alarm. repeat: DAILY, WEEKLY, MONTHLY or YEARLY, with date the first day it falls on ("প্রতি মাসের এক তারিখে": the 1st of next month).""".takeIf { task || shop },
            """account, business: the code from the lists, for each action by itself. When they name one, however loosely, put "account" or "business" in said. An account named only by its sort ("ব্যাংক", "বিকাশ") is the one of that sort that belongs to the business they mean; if several fit or none does, leave it out and put "account" in said and unsure, never another one instead; the same for a business that is not in the list. A shop or work the message is clearly about gives its business also when not named. If they name neither, do as they did for the like before, else leave them out: the app fills in their defaults.""".takeIf { money },
            """category (EXPENSE and INCOME only): the code whose meaning fits best, as they filed the like before. Money given to a family member is family; for anything else what was paid for decides, whoever it is for (a child's school fee is education).""".takeIf { money },
            """person: as in the list when it is the same person, else as said.""",
            """project (TASK, NOTE, IDEA): the code, when it is clearly for that one.""".takeIf { task || on(Sort.NOTE) },
            """newProject (TASK, NOTE, IDEA): the name of the project that is opened with it; then no project.""".takeIf { sorts != null && Sort.PROJECT in sorts },
            """newProject, newAccount (with newAccountType ${AccountType.entries.joinToString("|") { it.name }}), newBusiness: the name of one to open, only when they told you to or agreed; then leave out the code.""".takeIf { sorts == null },
            """unsure: fields they should check because the message was unclear ("amount", "date", "title"…). Never guess silently.""" + NAMES,
            "Before you answer, check: is everything they mentioned there exactly once, each amount with its own thing, money spent told apart from money still to spend?" +
                listOfNotNull(
                    "every EXPENSE and INCOME its amount and its category (food to cook is groceries; the last, general one only when no other fits)".takeIf { money },
                    "every medicine among the items \"medicine\":true whatever its brand".takeIf { shop }, "every asked alarm \"alarm\":true".takeIf { task || shop },
                ).let { l -> if (l.isEmpty()) "" else " Has " + l.joinToString(", ") + "?" } + (if (on(Sort.NOTE)) " Something told to note is one NOTE, not money too." else ""),
            "Only the rules for ${some.joinToString(" and ") { it.name }} are here, because the message seems to hold just that. If something else in it is to be added too, or it means something else, give {\"more\":[\"all\"]} alone and you get every rule.".takeIf { sorts != null },
            "Examples (codes come from the lists):",
            EXAMPLE_LINES.filter { (k, _) -> sorts == null || k.any { it in some } }.joinToString("\n") { it.second },
        ).joinToString("\n")
    }

    /** Goes with every part that makes cards. */
    const val NAMES = """
names: a speech recogniser gets names wrong, and only they know them. A word that sounds like one of their names below ("লাইপোরা" for Lifora) is that name: write it so everywhere. Any other name of a person, shop, app, project or account that you do not surely know stays exactly as heard and complete, also in title ("এমডি রাকিব hasan" is "এমডি রাকিব হাসান", not "হাসান"), and goes in names for them to check. Not well-known brands and places."""

    /** What stands in for the everyday rules once they are left out. */
    const val LEFT = """

The rules for other entries (money, shopping, tasks, notes…) are left out now. If the message wants one of those too, give {"adds":true} and you get them."""

    /** For a message that was sorted: only what it asks for. */
    fun knowOnly(tools: String) = "\n\n" + knowing(tools) + CHANGING
    fun keepOnly(remembering: Boolean) = "\n\n" + keeping(remembering) + "\n" + TALKING

    fun of(r: Rule, talking: Boolean): String = when (r) {
        Rule.LOGIN -> login
        Rule.PHONE_LOCK -> LOCKING
        Rule.TEACH -> TEACHING
        Rule.ALL, Rule.KNOW, Rule.KEEP -> ""
        Rule.ANSWER -> ANSWERING + CHANGING
        Rule.CHANGE -> CHANGING
        Rule.CARDS -> if (talking) CARDS else ""
    }

    private val login = """

Rules for a login: {"actions":[{"kind":"SECRET","title":"","login":{"template":"","project":"","service":"","fields":[{"type":"","label":"","value":""}]}}]}, one action for each login. You have these rules now: do not ask for them again. Leave out login fields that hold nothing.
- title: what it is, short, with its use and service and without the project ("Voice API (Gemini)"); a login on its own has the service or account as title.
- template: ${SecretTemplate.entries.joinToString("|") { it.name }}.
- project: their own app, website, business or client it belongs to, when they say so, written as in the Vault below if it is there under a like-sounding name. Never leave out a project they named. None for a login that stands on its own (a bank, an email account, Wi-Fi). service: who gave it out ("Gemini"). purpose: what it is used for there ("Voice"). section: with a project, the part of it this goes in: ${SectionTemplate.entries.joinToString("|") { it.name }}.
- into: the name of the part in the Vault it goes in, exactly as below, when it is about that one. separate: true when they want one more next to a like one that is there; its title then tells the two apart. When that part already has its key or password filled and they did not say which they want, ask whether this is one more or takes the old one's place.
- fields: every fact they gave. type: USERNAME|PASSWORD|EMAIL|URL|PHONE|PIN|OTP|SECRET|DATE|NUMBER|TEXT (SECRET is a key or token, a password is PASSWORD). label: one of ${VaultPlacer.keyNames.joinToString(", ")} when it fits, else a few words in their language ("Google অ্যাকাউন্ট"). A password or key that was not said is a field with value "", for them to fill in. note: other facts worth keeping.
- [[hiddenA]] and the like stand for a password, PIN or key the phone keeps from you. Use each mark, unchanged, as the value of its field in the login it belongs to, nowhere else.
- Values are what is typed on a keyboard: Latin letters, letter names spoken in Bangla joined into letters ("এবিসি" is abc), names in their usual English spelling, spoken digits as digits and symbols as symbols ("অ্যাট" is @, "নাইন নাইন" is 99), in the order said, joined without spaces, dots or underscores unless those were said, lower case unless they said otherwise: "রোদ অ্যাট ওয়ান টু" is rod@12. A person's name in a TEXT field is not typed: it stays as heard. Never a login value in title or note.
You put things into the Vault; of what is in it you know only the names and open facts below, never a password, key or user name.
Example: "আমাদের দোকানের অ্যাপের ম্যাপের জন্য যে গুগলের কী লাগে ওটা করিম ভাইয়ের জিমেইল থেকে নেওয়া, লিখে রাখো" → title "Maps API (Google)", template API_KEY, project "দোকানের অ্যাপ", service "Google", purpose "Maps", section API_KEYS, fields TEXT "Google অ্যাকাউন্ট" "করিম ভাই" and SECRET "api_key" "", names ["করিম ভাই"]."""

    private const val LOCKING = """

Rules for the phone's lock. Set, move or call it off always as an action: {"say":"৩০ মিনিট পর ফোন লক।","actions":[{"kind":"PHONE_LOCK","minutes":30}]}, no title.
Its fields: minutes, time, date, repeat, days, stop, unsure. "After so long": minutes (0 is right now), without date and time. Once at a clock time: time (HH:mm, 24 hours), with date only when they said a day. Coming back: time with repeat DAILY, or WEEKLY with days in English (["FRIDAY"]). stop true calls it off: without repeat only the next one (also when they do not say which), with repeat the set times (the daily one: "stop":true,"repeat":"DAILY"); add time when they said which. To move or extend the lock that is set, give the new time worked out from what is set now. If they did not say when, put "time" in unsure, without asking. When they only ask when it will lock, answer in say from what is set now, without an action."""

    private const val TEACHING = """

Skills are ways of working they keep. When they teach you one, or want one changed, give at once {"say":"","newSkill":{"name":"","when":"","how":"","replaces":""}} (replaces: the code of the one to change; give it whole). Do not ask whether to keep it: the app does. when: when it is meant. how: numbered steps in their language, naming the tools where something must be looked up."""

    private const val ANSWERING = """

You have looked; now answer them, again as one JSON object: {"say":"","show":{}}. Need more: {"look":[…]} again. Answering is no entry: no actions unless they asked for one. ask only when you cannot tell what they mean.
say answers the question itself first, truthfully and completely: what is done, what is not, what is late. When nothing fits the question but something near it does (nothing due today, yet something overdue), say that too. A few short sentences, or a short Markdown list when they asked for an analysis or a text. Do not list in say what show lists. Amounts as "৳450", times as people say them ("সন্ধ্যা ৭টা"), no codes. When it rests only on an old talk, say when that was: it may have changed since.
show: {"title":"","facts":[{"label":"","value":""}],"items":["r1"],"next":[""]}, the answer as a card. facts: up to four figures that matter, exactly as found ("শেষ" "৩টা"; "খরচ" "৳450"). items: the codes, from [[r1]] in the results, of what the answer is about, in a useful order; the app shows their names, times and buttons. next: up to three short things they may well say next, in their words. No show when one sentence says it all.
What they told you to do if something is so, do now, without asking whether you should: "if not, remind me" and it is not done → REMIND the task that is there."""

    private const val CHANGING = """
change: [{"ref":"r1","act":"DONE|REOPEN|MOVE|REMIND","date":"","time":""}] for tasks that are there: done, not done after all, moved to another day or time, to be reminded of then. A habit can be DONE for today. "The first one" is by the order shown. Without its code, look first; if several fit, ask. They agree on the screen before it happens: say what will change, not that it has. Anything else that is there you cannot change or delete: say where in the app they can."""

    private const val CARDS = """

There are cards on the screen. Work out whether they answer, correct, add or take something away. For every card that changes give the whole action again with "card": its number; for something new an action without card; cards you do not give stay as they are. "remove":[2]: the cards they do not want, by number, nothing else about them ({"say":"রিকশা বাদ।","remove":[2]}). corrected (in an action): names they put right, {"as heard":"as they want it"}. "save":true only when they plainly tell you to save what is there as it is. When no card changes, only say."""
}
