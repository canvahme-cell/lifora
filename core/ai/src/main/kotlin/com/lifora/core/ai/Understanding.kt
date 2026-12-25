package com.lifora.core.ai

import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate
import com.lifora.core.model.secrets.VaultOutline
import com.lifora.core.model.secrets.VaultPlacer
import com.lifora.core.model.smart.AiAsk
import com.lifora.core.model.smart.AiReading
import com.lifora.core.model.smart.BanglaLatin
import com.lifora.core.model.smart.MoneyPlace
import com.lifora.core.model.smart.SecretDetect
import com.lifora.core.model.smart.SecretFieldDraft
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
    private val records: com.lifora.core.data.records.RecordRepository,
    private val secrets: com.lifora.core.data.secrets.SecretsRepository,
    private val tools: AssistantTools,
    private val agent: AgentRepository,
    private val items: FoundItems,
    private val store: TalkStore,
) {
    /** A talk as it stands: what was said (with its secrets taken out), and the cards on the screen as the user left them. */
    data class Talk(val lines: List<Line> = emptyList(), val cards: List<Pair<Int, SmartProposal>> = emptyList(), /** Saved a moment ago. */ val before: List<String> = emptyList(),
        /** What the last answers showed, in that order, so that "the first one" means something. */
        val seen: List<Found> = emptyList(),
        /** What waits for their yes, in words. */ val waiting: List<String> = emptyList(),
        /** The id it is kept under. */ val id: String = "",
    ) {
        data class Line(val mine: Boolean, val text: String, val at: Long? = null)
    }

    /** What the AI answers in a talk. A card with an id takes the place of that one; the others stay as they are. */
    data class Heard(val say: String = "", val ask: List<AiAsk> = emptyList(), val cards: List<Pair<Int?, SmartProposal>> = emptyList(), val removed: Set<Int> = emptySet(), val save: Boolean = false,
        /** The answer to a question, from what the phone found. */
        val shown: Shown? = null,
        val changes: List<Change> = emptyList(),
        /** Told to keep; worth asking about; ids of what to forget. */
        val remember: List<String> = emptyList(), val mayRemember: List<String> = emptyList(), val forget: List<String> = emptyList(),
        /** A skill to look at and keep, with the id of the one it replaces. [offered]: the user did not ask for it. */
        val skill: com.lifora.core.model.smart.AiSkillDraft? = null, val offered: Boolean = false,
        val looked: Boolean = false,
    )

    /** Which rules go along: long ones are only sent when they are needed. The talk with the AI ([hear]) changes it on the way. */
    internal class Told(var adding: Boolean = true, var logins: Boolean = true) {
        companion object {
            // These only choose what is sent first; what the message means the AI decides, and it can ask for the rest.
            private val LOGIN = Regex("ভল্ট|পাসওয়ার্ড|পাসওয়ার্ড|লগইন|লগ ইন|এপিআই|ইউজার|vault|password|login|log in|api|user ?name", RegexOption.IGNORE_CASE)
            /** May belong to a login; also said about money, so it does not make a question something to add. */
            private val NEAR = Regex("একাউন্ট|অ্যাকাউন্ট|একাউন্ট|সার্ভার|ওয়াইফাই|ওয়াইফাই|টোকেন|পিন|জেমিনাই|জেমিনি|জিমেইল|account|server|wi-?fi|token|\\bpin\\b|gemini|gmail", RegexOption.IGNORE_CASE)
            private val ASKS = Regex("\\?|(^|[\\s,।])(কি|কী|কত|কতো|কবে|কখন|কোথায়|কোথায়|কে|কার|কাকে|কোন|কোনটা|কোনো|কেন|কেমন|what|when|how|which|who|where|why)(?=$|[\\s,।?])", RegexOption.IGNORE_CASE)

            /**
             * The rules for logins go along when it seems to be about one. A question without a number in it starts without
             * the rules for adding.
             */
            fun of(text: String, talk: Talk?) = Told(
                adding = talk == null || talk.cards.isNotEmpty() || !ASKS.containsMatchIn(text) || LOGIN.containsMatchIn(text) || SpokenNumbers.normalize(text, banglaDigits = false).any { it.isDigit() },
                logins = LOGIN.containsMatchIn(text) || NEAR.containsMatchIn(text) || SecretDetect.mask(text).hidden.isNotEmpty() || SecretDetect.detect(text) != null || talk?.cards.orEmpty().any { it.second.kind == SmartKind.SECRET },
            )
        }
    }

    /** What the phone does for the AI while it works out an answer. */
    internal interface Hands {
        /** What was found, with [[type:id]] before each item. */
        suspend fun look(l: com.lifora.core.model.smart.AiLook): String
        /** How the skill with this code goes. */
        suspend fun skill(code: String): String?
        /** Why a change cannot be made. */
        suspend fun problem(f: Found, act: com.lifora.core.model.smart.AiChange.Act): String?
    }

    /** The last readings, so the same words are not sent (and paid for) twice. In memory only; never holds a login. */
    private val recent = object : LinkedHashMap<String, Heard>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Heard>?) = size > 40
    }

    private fun cached(said: String, at: Long?): Heard? = synchronized(recent) { recent[key(said, at)] }

    private fun key(said: String, at: Long?) = day(at).toString() + "|" + said.trim()
    private fun day(at: Long?) = (at?.let { Instant.ofEpochMilli(it) } ?: Instant.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    /** What the user meant by [said], said at [at] (now when null): one card per thing. Throws [AiException]. */
    suspend fun read(said: String, at: Long? = null): List<SmartProposal> = listen(said, at, null).cards.map { it.second }

    /** The user says something in a [talk]: the first words, or an answer or a correction to what is on the screen. */
    suspend fun talk(said: String, talk: Talk, /** Requests of other talks. */ earlier: List<String> = emptyList(), /** To follow this one. */ skillId: String? = null): Heard = listen(said, null, talk, earlier, skillId)

    private suspend fun listen(said: String, at: Long?, talk: Talk?, earlier: List<String> = emptyList(), skillId: String? = null): Heard {
        val text = said.trim()
        smart.loadRules()
        // Filled in anew each time: the defaults may have changed since the words were read.
        val place = smart.moneyPlace()
        fun Heard.placed() = copy(cards = cards.map { (id, p) -> id to if (id == null) place.fill(p, text) else place.again(p) })
        val first = talk == null || (talk.lines.isEmpty() && talk.cards.isEmpty() && talk.before.isEmpty())
        val mark = if (talk == null) "" else "talk|"
        if (first && skillId == null) cached(mark + text, at)?.let { return it.placed() }
        val cat = finance.catalog.first()
        val lists = Lists.of(cat, records.observeKind(com.lifora.core.model.records.RecordKind.PROJECT).first().filter { it.status != "DONE" && it.status != "ARCHIVED" }.map { it.id to it.title })
        val moment = LocalDateTime.ofInstant(at?.let { Instant.ofEpochMilli(it) } ?: Instant.now(), ZoneId.systemDefault())
        val vault = secrets.outline()
        val known = (smart.knownNames() + vault?.names.orEmpty()).distinct()
        val fixes = smart.nameFixes()
        val remembering = agent.remembers.first()
        val memories = agent.known().let { l -> closest(l, text, 20, 40) { it.text } }.mapIndexed { i, m -> "m${i + 1}" to m }.toMap()
        val skills = if (talk == null) emptyMap() else agent.usable().mapIndexed { i, s -> "s${i + 1}" to s }.toMap()
        // The same sort of request again and again: worth a skill, if the user has not said no to it.
        val alike = if (talk == null) emptyList() else similar(earlier, text).takeIf { l -> l.size >= 2 && similar(agent.skillsDeclined(), text).isEmpty() }.orEmpty()
        val told = Told.of(text, talk)
        val habits = habits(lists, text)
        val rules = smart.rules.value.map { rule(it, lists) }
        val defaults = defaults(place, lists)
        val corrections = corrections(lists, text)
        val locks = smart.lockState()
        val waiting = secrets.namesWaiting()
        fun system() = prompt(moment, lists, habits, rules, defaults, corrections, locks, known, fixes.filter { (h, r) -> h != r }.map { (h, r) -> "$h = $r" }.takeLast(60), vault, talk != null, waiting,
            memories = memories.mapValues { it.value.text }, skills = skills.mapValues { it.value.name + ": " + it.value.whenTo }, tools = if (talk == null) null else tools.guide + "\n" + PastTalk.GUIDE, alike = alike, remembering = remembering, told = told)
        var looked = false
        val used = LinkedHashSet<String>()
        val hands = object : Hands {
            override suspend fun look(l: com.lifora.core.model.smart.AiLook): String { looked = true; return if (l.tool.trim() == PastTalk.TOOL) past(talk ?: Talk(), l.args) else tools.run(l.tool.trim(), l.args.toString()) }
            override suspend fun skill(code: String): String? = skills[code]?.let { s -> looked = true; if (used.add(s.id)) agent.used(s.id); "${s.name}\n${s.how}" }
            override suspend fun problem(f: Found, act: com.lifora.core.model.smart.AiChange.Act) = items.problem(f, act)
        }
        // Answers from what was looked up go to the models the user chose for the assistant.
        suspend fun complete(prompt: String, careful: Boolean): String {
            val system = system()
            return if (!looked) assistant.complete(system.text, prompt, careful = careful || !first, same = system.same) else try {
                assistant.complete(system.text, prompt, AiTask.ASSISTANT, careful = true, same = system.same)
            } catch (e: AiException) {
                if (e.kind != AiException.Kind.NO_KEY) throw e
                assistant.complete(system.text, prompt, careful = true, same = system.same)
            }
        }

        val result = hear(text, lists, moment.toLocalDate(), talk ?: Talk(), vault, talk != null, if (talk == null) null else hands, skills.entries.firstOrNull { it.value.id == skillId }?.key, told) { prompt, careful -> complete(prompt, careful) }
            // A name the user has already confirmed is not asked about again.
            .let { h -> h.copy(cards = h.cards.map { (id, p) -> id to p.copy(names = p.names.filter { n -> known.none { com.lifora.core.model.smart.Names.closeness(it, n) == 4 } }, secret = p.secret?.let { VaultPlacer.complete(it) }) }) }
        // An order to the lock depends on the moment and on what is set, so it is read anew each time.
        val declined = if (result.mayRemember.isEmpty()) emptySet() else agent.declined()
        val out = result.copy(
            remember = if (remembering) result.remember else emptyList(),
            forget = result.forget.mapNotNull { memories[it.trim()]?.id },
            mayRemember = result.mayRemember.filter { m -> remembering && m.trim() !in declined && memories.values.none { it.text.equals(m.trim(), ignoreCase = true) } }.take(1),
            skill = result.skill?.let { s -> s.copy(replaces = s.replaces?.let { skills[it.trim()]?.id }) }, offered = result.skill != null && alike.isNotEmpty(),
        )
        if (first && skillId == null && out.cards.isNotEmpty() && out.copy(say = "", ask = emptyList(), cards = emptyList()) == Heard() && result.cards.none { (_, p) -> p.kind == SmartKind.SECRET || p.kind == SmartKind.PHONE_LOCK } && SecretDetect.mask(text).hidden.isEmpty()) synchronized(recent) { recent[key(mark + text, at)] = result }
        return out.placed()
    }

    /** Earlier words of [talk] and of the other talks that are kept, as the AI asked for them. */
    private suspend fun past(talk: Talk, args: kotlinx.serialization.json.JsonObject): String {
        fun arg(k: String) = (args[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim().orEmpty()
        fun day(k: String) = runCatching { java.time.LocalDate.parse(arg(k)) }.getOrNull()
        val zone = ZoneId.systemDefault()
        val from = day("from")
        val to = day("to")
        return PastTalk.find(talk.lines, arg("words").takeIf { it != "null" }.orEmpty(), from, to, zone) {
            store.past(from?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: 0, to?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MAX_VALUE, talk.id)
        }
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
    internal class Lists(val accounts: Map<String, Named>, val businesses: Map<String, Named>, val categories: Map<String, Named>, val people: List<String>, val projects: Map<String, Named> = emptyMap()) {
        class Named(val id: String, val name: String, val info: String = "")

        private val codes = (accounts + businesses + categories + projects).entries.associate { it.value.id to it.key }
        fun code(id: String?): String? = id?.let { codes[it] }

        /** The other way round: ids as the AI knows them. */
        fun coded(a: com.lifora.core.model.smart.AiAction) = a.copy(account = code(a.account), toAccount = code(a.toAccount), business = code(a.business), category = code(a.category), project = code(a.project))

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
                projectId = find(projects, p.projectId, "project"),
                accountId = find(accounts, p.accountId, "account"),
                toAccountId = find(accounts, p.toAccountId, "toAccount"),
                businessUnitId = find(businesses, p.businessUnitId, "business"),
                categoryId = find(categories.filterValues { it.info.isBlank() || it.info == p.kind.name.lowercase() }, p.categoryId, "category"),
                unsure = unsure.distinct(),
            )
        }

        companion object {
            fun of(cat: FinanceCatalog, projects: List<Pair<String, String>> = emptyList()): Lists {
                fun <T> coded(prefix: String, list: List<T>, make: (T) -> Named) = list.mapIndexed { i, x -> "$prefix${i + 1}" to make(x) }.toMap()
                return Lists(
                    accounts = coded("a", cat.accounts.map { it.account }.filter { !it.archived }) { a ->
                        Named(a.id, a.name ?: a.systemKey ?: a.type.name, listOfNotNull(a.type.name, a.defaultBusinessUnitId?.let { cat.businessById[it] }?.let { "for " + (it.name ?: it.systemKey) }).joinToString(", "))
                    },
                    businesses = coded("b", cat.businessUnits.filter { !it.archived }) { b -> Named(b.id, b.name ?: b.systemKey ?: "Personal") },
                    categories = coded("c", cat.categories.filter { !it.archived }) { c -> Named(c.id, c.name ?: c.systemKey ?: "?", if (c.kind == CategoryKind.INCOME) "income" else "expense") },
                    people = cat.people.map { it.name }.filter { it.isNotBlank() }.take(80),
                    projects = coded("p", projects.filter { it.second.isNotBlank() }.take(80)) { (id, title) -> Named(id, title) },
                )
            }
        }
    }

    companion object {
        /** How a talk goes. */
        private const val TALK = """Beside "actions" the object may have "say":"", "ask":[{"text":"","options":["",""]}], and in a talk that goes on "remove":[] and "save":false.
This is a talk. You are a calm, able assistant who works things out, shows them as cards, and asks when something matters.
say: one short, natural sentence in their language about what you found or changed, such as where it will go. Simple everyday words, every word in one script. Do not read the card out. Nothing is saved until they press the button, so never say it "is saved" or "has been added"; say what is ready ("কার্ডটা তৈরি, দেখে নিন").
When they ask whether something is there (in the Vault, a project, an account, a person), look in the lists below and answer plainly in say, with what you found: "হ্যাঁ, ভল্টে LifOra আছে। ভেতরে Voice API আর Database অংশ আছে।" Then put the card right to match it, if it is about the same thing.
ask: only what you cannot settle yourself and that matters. At most two questions, each short, with 2 to 4 options in the words they would answer with."""

        /** How a talk goes when there are cards in it. */
        private const val CARDS = """With a question, always give the cards too, as good as you can make them. Ask
- when a project, person, account or business they name is in none of the lists: whether to open it under that name, or whether it is one of the like-sounding ones that are there (name those). Do not ask when they already told you to open it.
- when the Vault already has a part of the same service and use with its key or password filled: whether this is one more or takes the old one's place.
- when two readings would be kept quite differently and nothing tells which.
Before you ask, think whether the lists, the talk or common sense already answer it. Never ask where a key should be kept, for a link, a panel, an address or other extras they did not mention. Ask nothing about an everyday entry that is clear, nothing twice, nothing about how a name is written (names does that) and nothing about a password or key that was not said (the card has a place for it).
When the talk goes on, the message has what was said before and the cards on the screen. Work out whether they answer, correct, add something or take something away. For every card that changes, give the whole action again with "card" as its number; for something new give an action without card; cards you do not give stay as they are. remove: the numbers of cards they do not want. corrected (in an action): names they put right, {"as heard":"as they want it"}. save: true only when they plainly tell you to save what is on the screen as it is. When they only ask or say something that changes no card, answer in say with "actions":[].
Examples: "দোকান অ্যাপের জন্য রাকিবের একাউন্ট থেকে গুগলের আরেকটা কী নেওয়া হয়েছে", and the Vault has "দোকান" with part "Maps API (Google)" (provider = Google; filled: api_key) → say "ভল্টে দোকান পেয়েছি। কার্ডটা তৈরি, কী-টা বসিয়ে দিন।", ask "এখানে আগে থেকেই একটা Google কী আছে। নতুনটা কোথায় রাখব?" options "আলাদা করে", "আগেরটার বদলে". Then "আলাদা করে" → say "ঠিক আছে, আলাদা অংশে রাখছি।" and the whole action with its card number and separate true.
"চা ২০ টাকা" → say "চায়ের খরচ, ২০ টাকা।", no question."""

        /** Asks the AI through [ask] and checks its answer; one more try with more thought when its form is wrong. */
        internal suspend fun interpret(said: String, lists: Lists, today: java.time.LocalDate, ask: suspend (prompt: String, careful: Boolean) -> String): List<SmartProposal> =
            hear(said, lists, today, ask = ask).cards.map { it.second }

        /** The same in a [talk]: the AI gets what was said before and the cards as they are now, with their secrets masked. */
        internal suspend fun hear(
            said: String, lists: Lists, today: java.time.LocalDate, talk: Talk = Talk(), vault: VaultOutline? = null, talking: Boolean = false,
            hands: Hands? = null, /** Code of a skill to follow. */ follow: String? = null, /** The rules that [ask] sends. */ told: Told = Told(),
            ask: suspend (prompt: String, careful: Boolean) -> String,
        ): Heard {
            val held = LinkedHashMap<String, SecretFieldDraft>()
            val onScreen = talk.cards.map { (id, p) ->
                val d = p.secret?.takeIf { p.kind == SmartKind.SECRET }
                val veiled = d?.copy(
                    note = SecretDetect.veil(d.note),
                    fields = d.fields.map { f -> if (f.value.isBlank() || !(f.type.hidden || SecretDetect.looksLikeKey(f.value))) f else SecretDetect.mark(held.size).let { m -> held[m] = f; f.copy(value = m) } },
                )
                AiReading.write(lists.coded(AiReading.of(p.copy(secret = veiled), id)))
            }
            // Passwords and keys stay on the phone: the AI gets a mark in their place and says where each one belongs.
            val new = SecretDetect.mask(said, held.size)
            val masked = SecretDetect.Masked(new.text, held + new.hidden)
            val text = masked.text
            // What an amount may come from: these words, what is on the cards, and what was said before.
            val known = (listOf(text) + talk.cards.mapNotNull { (_, p) -> p.amountMinor?.let { BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() } } + talk.lines.filter { it.mine }.map { it.text }).joinToString("\n")
            val named = vault?.namedIn(text) ?: vault?.namedIn(talk.lines.filter { it.mine }.joinToString("\n") { it.text })
            fun lost(r: AiReading?) = new.hidden.keys - r?.actions.orEmpty().filter { it.smartKind == SmartKind.SECRET }.flatMap { a -> a.login?.fields.orEmpty().flatMap { masked.marksIn(it.value) } }.toSet()
            val found = named?.let { "\n\n(The phone looked in the Vault. This is there: ${VaultOutline(listOf(it)).lines().single()})" }.orEmpty()
            // What the phone looked up, with short codes in place of the long ids.
            val codes = LinkedHashMap<String, Found>()
            fun code(f: Found): String = codes.entries.firstOrNull { it.value.type == f.type && it.value.id == f.id }?.key ?: "r${codes.size + 1}".also { codes[it] = f }
            talk.seen.forEach { code(it) }
            val findings = StringBuilder()
            var looks = 0
            suspend fun wrong(r: AiReading?) = r?.problems(known, today, talking, findings.toString())?.plus(ungrounded(r, findings.toString(), known, looks > 0))
                ?.plus((r.show?.items.orEmpty() + r.change.map { it.ref }).map { it.trim().trim('[', ']') }.filter { it !in codes }.distinct().map { "There is no item $it. Use only codes the phone gave you." })
                ?.plus(r.change.mapNotNull { c -> val f = codes[c.ref.trim().trim('[', ']')]; val act = c.kind; if (f == null || act == null) null else hands?.problem(f, act)?.let { "${c.ref}: $it" } })
                ?.plus(lost(r).map { "$it must be the value of a field in the login of a SECRET action." })
                ?.plus(r.actions.mapIndexedNotNull { i, a -> "The message names \"${named?.title}\", a project in the Vault, but the login of action ${i + 1} has no project. If it belongs to that project, give it.".takeIf { named != null && a.smartKind == SmartKind.SECRET && a.login?.project.isNullOrBlank() } })
                ?.plus(r.actions.mapNotNull { a -> a.card?.takeIf { c -> talk.cards.none { it.first == c } }?.let { "There is no card $it. Leave card out for something new." } })
            // Spoken numbers are also given as digits, so a price is read and not worked out.
            val digits = SpokenNumbers.normalize(text, banglaDigits = false)
            val letters = if (SecretDetect.detect(text) == null) "" else BanglaLatin.saidLetters(text).joinToString(", ") { (said, typed) -> "$said = $typed" }
            val before = if (talk.lines.isEmpty() && talk.cards.isEmpty() && talk.before.isEmpty() && talk.seen.isEmpty() && talk.waiting.isEmpty()) "" else buildString {
                if (talk.before.isNotEmpty()) append("Saved a moment ago (only so that you know what they refer to):\n").append(talk.before.joinToString("\n") { "- $it" }).append("\n\n")
                if (talk.lines.isNotEmpty()) {
                    val more = talk.lines.size - PastTalk.SENT
                    append(if (more > 0) "The last lines of the talk ($more earlier ones are not here):\n" else "The talk so far:\n")
                    append(talk.lines.takeLast(PastTalk.SENT).joinToString("\n") { (if (it.mine) "They: " else "You: ") + it.text.take(600) }).append("\n\n")
                }
                if (onScreen.isNotEmpty()) append("The cards on the screen now, with their own changes in them:\n").append(onScreen.joinToString("\n")).append("\n\n")
                if (talk.seen.isNotEmpty()) append("What you showed them, in this order:\n").append(talk.seen.joinToString("\n") { "[[${code(it)}]] ${it.label}" }).append("\n\n")
                if (talk.waiting.isNotEmpty()) append("Waiting for their yes (give it again, changed, if they correct it; \"save\":true when they agree):\n").append(talk.waiting.joinToString("\n") { "- $it" }).append("\n\n")
                append("Now they say:\n")
            }
            val message = before + text + found + (if (digits == text) "" else "\n\n(The same with its numbers as digits: $digits)") + (if (letters.isEmpty()) "" else "\n\n(Letters said one by one: $letters. A name or number said right after them belongs to the same value: \"এম কে হাসান\" is mkhasan)")
            suspend fun open(skill: String) = hands?.skill(skill)?.let { findings.append("\n\nThe skill $skill, which you follow now:\n").append(it) }
            fun withFindings(end: String) = message + (if (findings.isEmpty()) "" else "\n\n---\nThe phone looked for you:$findings\n\n$end")
            if (follow != null) open(follow)
            val opened = mutableSetOf(follow)
            var reply = ask(withFindings(GO_ON), false)
            var reading = AiReading.parse(reply)
            var doubted = false
            var fixed = false
            var adds = talk.cards.isNotEmpty()
            while (true) {
                val r = reading
                if (r != null && (r.adds || r.actions.isNotEmpty())) adds = true
                val skill = r?.skill?.trim()?.takeIf { it.isNotEmpty() && it !in opened }
                if (hands != null && r != null && (r.look.isNotEmpty() || skill != null) && looks <= LOOKS) {
                    looks++
                    if (skill != null) { opened += skill; if (open(skill) == null) findings.append("\n\nThere is no skill $skill.") }
                    r.look.take(6).forEach { l ->
                        val result = runCatching { hands.look(l) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else "This could not be looked up." }
                        findings.append("\n\n${l.tool} ${l.args}:\n").append(ITEM.replace(result.take(12_000)) { m -> "[[${code(Found(m.groupValues[1], m.groupValues[2], label(m.groupValues[1], m.groupValues[3])))}]]${m.groupValues[3]}" })
                    }
                    // From here on it answers: the rules for adding only go along when something is added too.
                    told.adding = adds
                    reply = ask(withFindings(if (looks > LOOKS) "You cannot look up more. Answer now, and say so if something is missing." else GO_ON), false)
                    reading = AiReading.parse(reply)
                    continue
                }
                // It turns out to need rules that were left out: once more, with them.
                val secret = r?.actions.orEmpty().any { it.smartKind == SmartKind.SECRET }
                if (adds && !told.adding || secret && !told.logins) {
                    told.adding = true
                    if (secret) told.logins = true
                    reply = ask(withFindings(GO_ON), false)
                    reading = AiReading.parse(reply)
                    continue
                }
                // An answer about their data without having looked is a guess.
                if (hands != null && r != null && r.onlyTalks && looks == 0 && named == null && !doubted) {
                    doubted = true
                    told.adding = adds
                    reply = ask("$message\n\n---\nYour earlier answer:\n$reply\n\nYou have looked nothing up. If this answer says anything about what is in the app (tasks, money, a day, what was or was not done…) or about something said earlier that you do not have, or they asked for it, give a look now. If it does not, give the same answer again.", true)
                    AiReading.parse(reply)?.let { reading = it }
                    continue
                }
                val problems = wrong(r) ?: listOf("It was not one valid JSON object in the asked form.")
                if (problems.isEmpty() || fixed) break
                fixed = true
                // Told exactly what was wrong.
                reply = ask("${withFindings("")}\n\n---\nYour earlier answer:\n$reply\n\nProblems with it:\n- ${problems.joinToString("\n- ")}\nGive the corrected JSON object only.", true)
                // A correction that cannot be read (cut off, say) does not take away the answer there was.
                AiReading.parse(reply)?.let { reading = it }
            }
            val good = reading?.takeIf { r -> (r.actions.isNotEmpty() || (talking && r.answers)) && r.actions.all { it.smartKind != null } }
                ?: throw AiException(AiException.Kind.SERVER, "The AI's answer could not be read")
            val left = lost(good).mapNotNull { masked.hidden[it]?.value }.toSet()
            val cards = good.checked(known, findings.toString()).actions.map { a ->
                val p = lists.resolve(unmask(a, masked).toProposal())
                val c = a.card?.let { n -> talk.cards.firstOrNull { it.first == n } }
                if (c == null) null to p else c.first to merge(c.second, p, a.corrected.mapValues { masked.blank(it.value) })
            } +
                // A password the AI left out is still kept for the Vault, as the phone read it.
                SecretDetect.detectAll(said).filter { d -> d.fields.any { it.type.hidden && it.value in left } }.map { d ->
                    SmartProposal(SmartKind.SECRET, 0.5, d.title, "", secret = d, unsure = listOf("title"), reasons = listOf(com.lifora.core.model.smart.Reason(com.lifora.core.model.smart.ReasonCode.AI)))
                }.map { null to it }
            val removed = good.remove.filter { n -> talk.cards.any { it.first == n } && cards.none { it.first == n } }.toSet()
            return Heard(
                say = masked.blank(CODE.replace(good.say, "").trim()),
                shown = good.show?.let { v ->
                    Shown(
                        masked.blank(v.title.trim()),
                        // A figure that the phone did not find is not shown as one.
                        v.facts.filter { f -> f.value.isNotBlank() && f.label.isNotBlank() && looks > 0 && loose(f.value, findings.toString() + known).isEmpty() }.take(6),
                        v.items.mapNotNull { codes[it.trim().trim('[', ']')] }.distinct().take(40), v.next.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(3),
                    )
                }?.takeIf { it != Shown() },
                changes = good.change.mapNotNull { c -> codes[c.ref.trim().trim('[', ']')]?.let { f -> c.kind?.takeIf { hands?.problem(f, it) == null }?.let { act -> Change(f, act, c.day?.toString(), c.clock?.toString()) } } }
                    .filter { it.act == com.lifora.core.model.smart.AiChange.Act.DONE || it.act == com.lifora.core.model.smart.AiChange.Act.REOPEN || it.date != null || it.time != null },
                // Nothing that was hidden from the AI may end up in what is kept in the clear.
                remember = good.remember.filter { masked.marksIn(it).isEmpty() }.map { it.trim() }.filter { it.isNotEmpty() }.take(5),
                mayRemember = good.mayRemember.filter { masked.marksIn(it).isEmpty() }.map { it.trim() }.filter { it.isNotEmpty() },
                forget = good.forget, skill = good.newSkill?.takeIf { it.complete && masked.marksIn(it.how + it.name + it.whenTo).isEmpty() }, looked = looks > 0,
                // A question without answers to choose from, beside a card that already shows what is missing, only gets in the way.
                ask = good.ask.filter { it.options.size >= 2 || cards.isEmpty() && talk.cards.isEmpty() }.take(2).map { q -> AiAsk(masked.blank(q.text.trim()), q.options.map { masked.blank(it.trim()) }.filter { it.isNotEmpty() }.distinct().take(5)) },
                cards = cards.distinctBy { it.first ?: it }, removed = removed,
                // Only cards that they have seen exactly like this are saved by a word.
                save = good.save && cards.isEmpty() && removed.isEmpty() && good.ask.isEmpty() && good.change.isEmpty() && good.newSkill == null && (talk.cards.isNotEmpty() || talk.waiting.isNotEmpty()),
            )
        }

        /** How often the AI may look things up for one answer. */
        private const val LOOKS = 4
        private const val GO_ON = "Look up more only if you need it to answer; otherwise answer them now."
        private val ITEM = Regex("\\[\\[([a-z_]+):([^\\]\\s]+)]]([^\\n]*)")
        private val CODE = Regex("\\s*\\[\\[?r\\d+]?]")

        /** What an item is called: its name, and for money the amount too. */
        private fun label(type: String, rest: String): String = rest.trim().split(" · ").take(if (type == com.lifora.core.model.records.EntityTypes.TXN) 2 else 1).joinToString(" · ").take(120)

        /** Numbers in [text] that stand nowhere in [found]. An hour after noon may be written either way. */
        private fun loose(text: String, found: String): List<BigDecimal> {
            val there = AiReading.numbers(found)
            return AiReading.numbers(text).filter { n -> there.none { it.compareTo(n) == 0 || (n < BigDecimal(13) && it.compareTo(n + BigDecimal(12)) == 0) } }
        }

        private fun ungrounded(r: AiReading, found: String, said: String, looked: Boolean): List<String> {
            if (!looked) return if (r.show?.facts.isNullOrEmpty()) emptyList() else listOf("show has figures, but you looked nothing up.")
            val all = found + "\n" + said
            return (r.show?.facts.orEmpty().filter { loose(it.value, all).isNotEmpty() }.map { "The figure \"${it.label}: ${it.value}\" is not in what the phone found. Use the figures as they were found." }) +
                loose(Regex("(?m)^\\s*[0-9০-৯]+[.)]\\s").replace(CODE.replace(r.say, ""), ""), all).takeIf { it.isNotEmpty() }?.let { "These numbers in say are not in what the phone found: ${it.joinToString { n -> n.toPlainString() }}. Correct them, or keep one only if you worked it out from found figures and are sure." }.let(::listOfNotNull)
        }

        /** Those of [list] that ask much the same as [text]. */
        internal fun similar(list: List<String>, text: String): List<String> {
            fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{M}]+")).filter { it.length >= 3 }.toSet()
            val said = words(text)
            if (said.size < 2) return emptyList()
            return list.filter { l -> words(l).let { w -> w.isNotEmpty() && w.count { it in said } * 2 >= minOf(w.size, said.size).coerceAtLeast(3) } }.distinct().take(6)
        }

        private const val ASSIST = """You are also their personal assistant: beside adding things you find things out, change what is there, remember, and learn. The object may also have "look":[], "skill":null, "show":null, "change":[], "remember":[], "mayRemember":[], "forget":[], "newSkill":null. Work out what they want: to add something (actions), to know something, to change something that is there, or to teach you something; one message can want several.
look: of their data you see only the lists below. Whenever the answer depends on anything else in the app (tasks, money, dues, a day, prayers, habits, notes, a person…), first give only {"look":[{"tool":"","args":{}}]} with everything you need at once, and "adds":true beside it when they also want something added, or want it if something is not so ("না হলে মনে করায় দিও"). It is always this JSON, never a tool call in another form. The phone looks and gives you the results; then you answer. Never state or hint what is there, not even that there is nothing, without having looked. Tools:
@TOOLS@
Of the talk you get only the last lines. When they mean something said before those ("যেটা বললাম", "আগের আইডিয়াটা", "গত সপ্তাহে কী বলেছিলে"), look with past_talk, once, with telling words or a time. What is saved in the app (tasks, money, notes, a day) you look up with the other tools, not in old talks. When an answer rests only on an old talk, say that it was said then, and when: it may have changed since.
A question is never an entry: do not make a TASK or NOTE out of it. What they told you to do, do at once, without asking whether you should: if they said "if not, remind me" and it is not done, move or remind the task that is there (change), or give a new one (actions).
After looking, say answers the question itself first, truthfully and completely: what is done, what is not, what is late. When nothing fits the question but something near it does (nothing due today, yet something overdue), say that too. It may be a few short sentences, or a short Markdown list when they asked for an analysis or a text. Do not list in say what show lists. Amounts as "৳450", times as people say them ("সন্ধ্যা ৭টা"). No codes in say.
show: {"title":"","facts":[{"label":"","value":""}],"items":["r1"],"next":[""]}, the answer as a card. facts: up to four figures that matter, exactly as found ("শেষ" "৩টা"; "খরচ" "৳450"). items: the codes, from [[r1]] in the results, of the things the answer is about, in a useful order, each one once; the app shows their names, times and buttons. next: up to three short things they may well say next, in their words. Leave show out when one sentence says it all.
change: [{"ref":"r1","act":"DONE|REOPEN|MOVE|REMIND","date":null,"time":null}] for tasks that are there: done, not done after all, moved to another day or time, or to be reminded of then. A habit can be DONE for today. "The first one" and the like is by the order shown. If you do not have its code, look first; if several fit, ask. They agree on the screen before it happens, so say what will change, not that it has. Something else that is there you cannot change or delete: say where in the app they can.
remember: facts about them that they told you to remember ("এটা মনে রেখো"), each one short sentence that still makes sense alone. It is kept at once. mayRemember: at most one lasting fact that would clearly help later and that they did not ask you to keep; they are asked. Rarely, never about a passing thing, never about health, religion, politics or another person's private life. forget: codes (m1) of what they told you to forget, or that a new fact replaces. Never a password or key in any of them.
Skills are ways of working they keep; each has a name and when it is meant. When one fits, first give {"skill":"s1"}, with look if you already know what you need; you then get how it goes, and follow it within these rules. They are listed below.
newSkill: {"name":"","when":"","how":"","replaces":null} when they teach you a way of working ("যখন বলব দোকান বন্ধ, তখন…") or want one changed (replaces is its code; give it whole). how: numbered steps in their language, naming the tools where something must be looked up. They look at it before it is kept."""

        /** [new] is card [old] after the talk went on: what the AI cannot know, or left out without a reason, stays. */
        private fun merge(old: SmartProposal, new: SmartProposal, corrected: Map<String, String>): SmartProposal {
            val account = new.accountId ?: old.accountId.takeIf { new.newAccount == null && "account" !in new.unsure }
            val business = new.businessUnitId ?: old.businessUnitId.takeIf { new.newBusiness == null && "business" !in new.unsure }
            val said = old.namesSaid + corrected.filter { (heard, right) -> heard in old.names && right.isNotBlank() }
            var secret = new.secret
            val had = old.secret
            if (new.kind == SmartKind.SECRET && had != null) {
                if (secret == null) secret = had
                // A value the user gave is only gone when another one took its place.
                had.fields.filter { it.type.hidden && it.value.isNotBlank() }.forEach { f ->
                    val s = secret!!
                    if (s.fields.none { it.value == f.value || (it.label == f.label && it.value.isNotBlank()) }) {
                        secret = s.copy(fields = if (s.fields.any { it.label == f.label }) s.fields.map { if (it.label == f.label) f else it } else s.fields + f)
                    }
                }
            }
            return new.copy(
                accountId = account, accountFrom = if (account == old.accountId) old.accountFrom else com.lifora.core.model.smart.PlaceFrom.SAID,
                businessUnitId = business, businessFrom = if (business == old.businessUnitId) old.businessFrom.takeIf { new.newBusiness == null } else com.lifora.core.model.smart.PlaceFrom.SAID,
                namesSaid = said, names = new.names.filter { n -> n !in said && n !in said.values }, secret = secret, rule = old.rule,
            )
        }

        /** The marks turned back into what they stand for, but only as a value of a login; anywhere else they stay unreadable. */
        private fun unmask(a: com.lifora.core.model.smart.AiAction, m: SecretDetect.Masked): com.lifora.core.model.smart.AiAction {
            if (m.hidden.isEmpty()) return a
            val secret = a.smartKind == SmartKind.SECRET
            return a.copy(
                title = m.blank(a.title), note = m.blank(a.note), person = a.person?.let(m::blank), items = a.items.map { it.copy(name = m.blank(it.name), quantity = m.blank(it.quantity)) },
                names = a.names.filter { m.marksIn(it).isEmpty() },
                login = a.login?.let { l ->
                    l.copy(
                        project = m.blank(l.project), service = m.blank(l.service), purpose = m.blank(l.purpose), note = m.blank(l.note),
                        fields = l.fields.map { f ->
                            val type = m.marksIn(f.value).firstNotNullOfOrNull { m.hidden[it]?.type }
                            if (type == null) f
                            else if (!secret) f.copy(value = m.blank(f.value))
                            else f.copy(value = m.restore(f.value), type = f.type.takeIf { t -> com.lifora.core.model.secrets.FieldType.entries.any { it.name == t.trim().uppercase() && it.hidden } } ?: type.name)
                        },
                    )
                },
            )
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

        /** What the AI is told, from what never changes to what changes each time. */
        internal class Brief(lasting: List<String>, today: String) {
            val text = lasting.joinToString("") + today
            /** Where the parts end that are the same next time. */
            val same = lasting.runningFold(0) { n, p -> n + p.length }.drop(1)
        }

        /** Everything the AI is told. The user's words are the message itself. */
        internal fun prompt(now: LocalDateTime, lists: Lists, habits: List<String>, rules: List<String>, defaults: List<String> = emptyList(), corrections: List<String> = emptyList(), locks: String = "none", names: List<String> = emptyList(), fixes: List<String> = emptyList(), vault: VaultOutline? = null, talking: Boolean = false, vaultWaiting: Boolean = false,
            memories: Map<String, String> = emptyMap(), skills: Map<String, String> = emptyMap(), /** The tools in words; null when it may look nothing up. */ tools: String? = null, alike: List<String> = emptyList(), remembering: Boolean = true, told: Told = Told()): Brief {
            fun Map<String, Lists.Named>.lines() = if (isEmpty()) "(none)" else entries.joinToString("; ") { (code, n) -> "$code = ${n.name}" + if (n.info.isBlank()) "" else " (${n.info})" }
            // The first three are always the same, so that they need not be paid in full each time: nothing of the user's or of the moment in them.
            val core = """
You are the understanding of Lifora, one person's private life and money app in Bangladesh. The message is what they just said or typed, in Bangla, English or both, often through speech-to-text, so words may be misheard, misspelled or run together. Work out what they really mean, the way a good personal assistant would, and arrange it. Judge by the meaning of the whole message, never by single words: a price inside a plan is not an expense, and "I must buy" is not money already spent.

When it was said, and the days around it, stand at the very end. "কাল" with something still to do is tomorrow, with something already done it is yesterday; "পরশু" likewise.

Answer with one JSON object only, no other text. "actions" in it is for what they want to add, and for cards on the screen that change.
""".trim() + (if (talking) "\n\n" + TALK else "") + (if (tools == null) "" else "\n\n" + ASSIST.replace("@TOOLS@", tools))
            val entries = """

The rules for actions. The form:
{"actions":[{"kind":"","title":"","note":"","amount":null,"date":null,"time":null,"remind":false,"keepReminding":false,"alarm":false,"repeat":null,"account":null,"toAccount":null,"business":null,"said":[],"category":null,"person":null,"items":[],"login":null,"minutes":null,"days":[],"stop":false,"project":null,"newProject":null,"newAccount":null,"newAccountType":null,"newBusiness":null,"unsure":[],"names":[]}]}
${if (talking) CARDS else "They cannot answer you now: never ask, give your best reading and mark what is unclear in unsure."}
Leave out fields that do not apply. One action for each separate thing they want; things that belong together stay one action. Miss nothing and invent nothing.

kind, one of:
- EXPENSE money spent; INCOME money received or earned; TRANSFER money moved between their own accounts, cash taken out or put in included (account is where it leaves, toAccount where it arrives); LEND money given that will come back; BORROW money taken that must be paid back (LEND and BORROW need person). Money someone gives back to them is INCOME, money they give back is EXPENSE.
- SHOPPING things to get later, also when they only say they need, want or are out of something that is bought ("লাগবে", "শেষ হয়ে গেছে"), medicines and ointments included. It is not a TASK. Put each in items as {"name":"","quantity":"","medicine":true or false}. Every thing they named gets its own item, also a name you do not recognise (brand names said in a row are separate: "নাপা সেকলো" are two medicines, two items). If they said when, or want reminding, set date/time/remind on this same action.
- TASK something else to do or be reminded of, a payment that is still to be made included. NOTE something to keep. IDEA an idea or a plan to think about.
- SECRET something for their encrypted Vault: a username, password, PIN, API key, token, card, server, signing key or other login. Also when they only tell facts to keep about one (whose key it is, which account it came from, what it is used for) and the value itself is not said. You put things into the Vault; of what is in it you know the names and open facts listed below, never a password, key or user name. Changing or finding a password some time later is a TASK.
- PHONE_LOCK the phone itself should turn its screen off and lock, after a while or at a time, or such a lock should be called off or moved ("আধা ঘণ্টা পর ফোন লক হয়ে যাবে", "রাত ১১টার পর যেন আর ফোন চালাতে না পারি"). Only when the phone is to do it by itself: being reminded to put the phone away is a TASK, a phone's password is a SECRET.

title: only the essence, in a few words, as a tidy person would write it in a notebook. Never the user's sentence, never words said to the app ("add", "write down", "remind me"), never the amount, date or time (they have their own fields). For money it is what it was for: the thing, not the story. Write it in the user's language and script (Bangla speech in Bangla letters, never Bangla in Latin letters) with correct spelling; repair misheard ordinary words from context, medicines and well-known brands in their usual spelling. Names are different, see names.
note: extra facts worth keeping that no other field holds; otherwise empty. For NOTE and IDEA it holds the content itself, cleaned up and well arranged, with nothing important lost.
amount: a number in taka, in Western digits ("সাড়ে চারশ" is 450, "দেড় হাজার" is 1500). Several prices for one purchase are added up; separate purchases are separate actions.
date: yyyy-MM-dd, time: HH:mm in 24 hours, worked out from the moment given at the end. For money, the date only if it was not that day; for LEND and BORROW it is the day it is to come back, when they said one ("আগামী মাসের দশ তারিখে দিবে"). "সকাল", "রাত ৮টা" and so on belong to the day meant.
remind: they want to be told at that time. keepReminding: until it is done ("যতক্ষণ না…", "বারবার"). alarm: they asked for an alarm rather than a plain reminder. repeat: DAILY, WEEKLY, MONTHLY or YEARLY when it comes back; date is then the first day it falls on, and is never left out when they named it: "প্রতি মাসের এক তারিখে" is the 1st of next month.
account, business: the code from the lists below, for each action by itself. When they name one ("ব্যাংক থেকে", "দোকানের হিসাবে"), however loosely or misspelled, use it and put "account" or "business" in said. An account named only by its sort ("ব্যাংক", "বিকাশ") is the one of that sort that belongs to the business they mean; if several still fit, or nothing in the lists fits, leave it null and put "account" in both said and unsure: never take another one instead. The same for a business they name that is not in the list ("business" in said and unsure). A place, shop or work the message is clearly about gives its business even when not named. When they name neither, use what they did for the same sort of thing before, else null: the app then fills in their defaults.
category: the code that fits the meaning best, using how they filed similar things before. It is only for EXPENSE and INCOME, and must be of that sort; money for or to a family member is family.
person: the name as in the list below when it is the same person, otherwise as said.
project (TASK, NOTE, IDEA): the code of the project it is for, when they say so or it is clearly about it.
newProject, newAccount (with newAccountType ${com.lifora.core.model.finance.AccountType.entries.joinToString("|") { it.name }}), newBusiness: the name of one to open, only when they told you to open or add it, or agreed to it. It is opened when they save. Then leave project, account or business null.
names: a speech recogniser often gets names wrong, and only the user can know them. A word that sounds like one of their names below ("লাইপোরা" for Lifora) is that name: write it as in the list, everywhere. Every other name of a person, shop, app, project or account that you do not surely know stays exactly as heard, word for word and complete, also in title: never put a different word, a shorter form or a translation in its place, and list it in names so they can check it. A name runs over all its words, also what comes before it ("এমডি", "মোঃ", "Md") and a part that was written half in Latin letters: "এমডি রাকিব hasan" is "এমডি রাকিব হাসান", not "হাসান". Do not list well-known brands and places.
login (SECRET only): the values themselves and where they belong. It has rules of its own; when they do not stand below, give the SECRET with its title only, and the phone gives you the rules.
minutes, days, stop (PHONE_LOCK only; its title may be empty): for "after so long" give minutes (0 is right now), without date and time. For one lock at a clock time give time, with date only when a day was said. For a lock that comes back give time with repeat DAILY, or WEEKLY with days in English (["FRIDAY"]). stop true calls a lock off: without repeat only the next one, with repeat the set times are switched off; add time when they said which. To move or extend the lock that is set, give the new time worked out from the list below. If they did not say when, put "time" in unsure.
said: which of "account" and "business" the user themself named; otherwise empty.
unsure: names of the fields (such as "amount", "person", "date", "title") the user should check because the message was unclear. Do not guess silently.

Before answering, check quietly: is every thing they mentioned there exactly once, does each amount belong to the thing it was said with, is money already spent told apart from money still to be spent, and would each title make sense to them a year from now?

Examples of the judgement wanted (kinds and fields only; codes come from the lists):
- "ডিটারজেন্ট শেষ, আর গতকাল মিস্ত্রিরে ৭০০ দিছি" → SHOPPING "ডিটারজেন্ট" with that item; EXPENSE "মিস্ত্রির মজুরি" 700, date yesterday.
- "কারখানার ব্যাংক থেকে ৮ হাজার সুতার দাম দিলাম, বাসার জন্য দুধ ৯০ নগদে" → EXPENSE "সুতা" 8000, the factory's bank and business, said both; EXPENSE "দুধ" 90, cash, said account.
- "ভাবছি সামনের মাসে ফ্রিজটা বদলাবো, ৪০ হাজারের মতো লাগবে" → IDEA, no amount spent.
""".trimEnd()
            val logins = """

The rules for a SECRET.
login (SECRET only): {"template":"${SecretTemplate.entries.joinToString("|") { it.name }}","project":"","service":"","purpose":"","section":null,"into":"","separate":false,"note":"","fields":[{"type":"USERNAME|PASSWORD|EMAIL|URL|PHONE|PIN|OTP|SECRET|DATE|NUMBER|TEXT","label":"","value":""}]}.
- template: what sort of login it is. project: their own app, website, business or client that it belongs to, when they say so, written exactly as in the Vault below when it is there under a like-sounding name; empty for a login that stands on its own, such as a bank, an email account or Wi-Fi. Never leave out a project they named, and never only put it in title. service: who gave it out ("Gemini", "Supabase"). purpose: what it is used for there ("Voice"). section: when there is a project, the part of it this goes in: ${SectionTemplate.entries.joinToString("|") { it.name }}. into: the name of the part in the Vault it goes in, exactly as below, when it is about that one. separate: true when they want one more next to a like one that is there; its title then tells the two apart. note: other facts worth keeping, cleaned up.
- title: what it is, short, with its use and service and without the project ("Voice API (Gemini)"); a login on its own has the service or account as title.
- fields: every fact they gave, each with a label: one of ${VaultPlacer.keyNames.joinToString(", ")} when it fits, else a few words in their language ("Google অ্যাকাউন্ট"). A password or key that was not said is a field with an empty value, so that they can fill it in. DATE is yyyy-MM-dd.
- [[hiddenA]] and the like stand for a password, PIN or key that the phone keeps from you. Use each mark, unchanged, as the value of its field in the login it belongs to, and nowhere else. Several logins in one message are several actions.
- Values are what would be typed on a keyboard: Latin letters, letter names spoken in Bangla joined into letters ("এবিসি" is abc), names in their usual English spelling, spoken digits as digits and symbols as symbols ("অ্যাট" is @, "নাইন নাইন" is 99), all of it in the order said, joined without spaces, dots or underscores unless those were said. Lower case unless they said otherwise. Example: "রোদ অ্যাট ওয়ান টু" is rod@12. A person's name in a TEXT field is not typed: it stays as heard. Never put a login value in title or note.
Example: "আমাদের দোকানের অ্যাপের ম্যাপের জন্য যে গুগলের কী লাগে ওটা করিম ভাইয়ের জিমেইল থেকে নেওয়া, লিখে রাখো" → SECRET "Maps API (Google)", template API_KEY, project "দোকানের অ্যাপ", service "Google", purpose "Maps", section API_KEYS, fields TEXT "Google অ্যাকাউন্ট" "করিম ভাই" and SECRET "api_key" "", names ["করিম ভাই"].
""".trimEnd()
            val left = "\n\nThe rules for actions are left out now. If they want something added (also when that depends on what you find, as in 'if not, remind me'), or a card changed, give {\"adds\":true}, with look beside it if you must look first, and you get them."
            // The user's own; changes only now and then.
            val theirs = """

Accounts: ${lists.accounts.lines()}
Businesses: ${lists.businesses.lines()}
${if (told.adding) "Categories: ${lists.categories.lines()}\n" else ""}People: ${lists.people.joinToString(", ").ifEmpty { "(none)" }}
Projects: ${lists.projects.lines()}
What is in the Vault (names and open facts; filled places hold something you may not see): ${vault?.lines()?.joinToString("\n") { "- $it" }?.let { if (it.isEmpty()) "(empty)" else "\n" + it } ?: if (vaultWaiting) "(not read yet. The app shows them a button to let you see the names. Do not say you cannot see it, and do not guess what is there)" else "(they keep this from you, so do not ask or say anything about what is there)"}
Names they use: ${names.joinToString(", ").ifEmpty { "(none)" }}
""".trimEnd() +
                (if (rules.isEmpty() || !told.adding) "" else "\n\nThe user's own standing rules, which come first:\n" + rules.joinToString("\n") { "- $it" }) +
                (if (fixes.isEmpty()) "" else "\n\nNames as they were misheard before = as they are written:\n" + fixes.joinToString("\n") { "- $it" }) +
                (if (defaults.isEmpty() || !told.adding) "" else "\n\nTheir defaults, filled in by the app when you leave account or business null:\n" + defaults.joinToString("\n") { "- $it" }) +
                (if (tools == null) "" else "\n\nTheir skills:\n" + skills.entries.joinToString("\n") { (c, t) -> "$c = $t" }.ifEmpty { "(none)" }) +
                (if (tools == null || remembering) "" else "\n\nTheir memory for you is switched off: give no remember and no mayRemember. If they ask you to remember something, say it can be switched on under Memory in the AI section.")
            // Chosen for these words, or true only now.
            val today =
                (if (corrections.isEmpty() || !told.adding) "" else "\n\nThey corrected your earlier answers (what you gave → what they wanted). Learn what they mean and do not repeat such mistakes:\n" + corrections.joinToString("\n") { "- $it" }) +
                (if (habits.isEmpty() || !told.adding) "" else "\n\nHow they filed earlier entries (also a sign of how they like titles written):\n" + habits.joinToString("\n") { "- $it" }) +
                (if (memories.isEmpty()) "" else "\n\nWhat you remember about them, because they said so (use it when it helps, without reciting it):\n" + memories.entries.joinToString("\n") { (c, t) -> "$c = $t" }) +
                (if (alike.isEmpty()) "" else "\n\nThey asked much the same before:\n" + alike.joinToString("\n") { "- ${it.take(200)}" } + "\nIf this is a way of working that comes back and none of the skills covers it, finish what they ask now and also give a newSkill for it; they decide whether to keep it.") +
                "\n\nPhone locks set now: $locks\n\nIt was said on ${now.format(DateTimeFormatter.ofPattern("EEEE yyyy-MM-dd HH:mm", Locale.US))}. Days: ${days(now)}."
            return Brief(listOfNotNull(core, entries.takeIf { told.adding }, logins.takeIf { told.adding && told.logins }, (if (told.adding) "" else left) + theirs), today)
        }
    }
}
