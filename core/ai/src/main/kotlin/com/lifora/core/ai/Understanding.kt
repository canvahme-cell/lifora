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
import com.lifora.core.model.smart.Names
import com.lifora.core.model.smart.Picker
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
        val memories = agent.known().let { l -> Picker.closest(l, text, 6, 8) { it.text } }.mapIndexed { i, m -> "m${i + 1}" to m }.toMap()
        val skills = if (talk == null) emptyMap() else agent.usable().mapIndexed { i, s -> "s${i + 1}" to s }.toMap()
        // The same sort of request again and again: worth a skill, if the user has not said no to it.
        val alike = if (talk == null) emptyList() else similar(earlier, text).takeIf { l -> l.size >= 2 && similar(agent.skillsDeclined(), text).isEmpty() }.orEmpty()
        val told = Told(sortFirst = true, open = if (alike.isEmpty()) emptyList() else listOf(Rule.TEACH))
        val habits = habits(lists, text)
        val rules = smart.rules.value.map { rule(it, lists) }
        val defaults = defaults(place, lists)
        val corrections = corrections(lists, text)
        val locks = smart.lockState()
        // Of the names that were misheard before, those that sound like something said now.
        val misheard = near(fixes.filter { (h, r) -> h != r }, (talk?.lines.orEmpty().filter { it.mine }.map { it.text } + text).joinToString(" ")).map { (h, r) -> "$h = $r" }
        // What their long lists are searched for: these words, the last ones before them, and what is on the cards.
        val about = (talk?.lines.orEmpty().filter { it.mine }.takeLast(4).map { it.text } + talk?.cards.orEmpty().map { it.second.title } + text).joinToString(" ")
        val waiting = secrets.namesWaiting()
        fun system() = prompt(moment, lists, habits, rules, defaults, corrections, locks, known, misheard, vault, talk != null, waiting,
            memories = memories.mapValues { it.value.text }, skills = skills.mapValues { it.value.name + ": " + it.value.whenTo }, tools = if (talk == null) null else TOOLS, alike = alike, remembering = remembering, told = told, about = about)
        // For the usage page: all requests of this message together.
        val turn = com.lifora.core.common.Ids.newId()
        val usedFor = if (talk == null) AiTask.INBOX else AiTask.ASSISTANT
        var looked = false
        val used = LinkedHashSet<String>()
        val hands = object : Hands {
            override suspend fun look(l: com.lifora.core.model.smart.AiLook): String {
                if (l.tool.trim() in OWN) return lists.find(l, known, skills.mapValues { it.value.name + ": " + it.value.whenTo })
                looked = true
                return when (val t = l.tool.trim()) { PastTalk.TOOL -> past(talk ?: Talk(), l.args); "list_vault" -> vaultLines(vault, waiting); else -> tools.run(t, l.args.toString()) }
            }
            override suspend fun skill(code: String): String? = skills[code]?.let { s -> looked = true; if (used.add(s.id)) agent.used(s.id); "${s.name}\n${s.how}" }
            override suspend fun problem(f: Found, act: com.lifora.core.model.smart.AiChange.Act) = items.problem(f, act)
        }
        // Answers from what was looked up go to the models the user chose for the assistant.
        suspend fun complete(prompt: String, careful: Boolean): String {
            val system = system()
            val part = AiPart(turn, usedFor, told.step, AiShare.weigh(system.by, prompt))
            return if (!looked) assistant.complete(system.text, prompt, careful = careful, same = system.same, part = part) else try {
                assistant.complete(system.text, prompt, AiTask.ASSISTANT, careful = careful, same = system.same, part = part)
            } catch (e: AiException) {
                if (e.kind != AiException.Kind.NO_KEY) throw e
                assistant.complete(system.text, prompt, careful = careful, same = system.same, part = part)
            }
        }

        val result = hear(text, lists, moment.toLocalDate(), talk ?: Talk(), vault, talk != null, if (talk == null) null else hands, skills.entries.firstOrNull { it.value.id == skillId }?.key, told, glance = if (talk == null) "" else runCatching { tools.glance() }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else "" }) { prompt, careful -> complete(prompt, careful) }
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
    private suspend fun corrections(l: Lists, text: String): List<String> = Picker.closest(smart.corrections().asReversed(), text, 3, 4) { it.title + " " + it.newTitle }.map { c ->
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
        Picker.closest(past, text, 4, 6) { it.description }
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

        /** What the AI looks up in their own lists ([OWN]): [known] are all names they use, [skills] their skills by code. */
        fun find(l: com.lifora.core.model.smart.AiLook, known: List<String>, skills: Map<String, String>): String {
            if (l.tool.trim() == "list_skills") return skills.entries.joinToString("\n") { (c, t) -> "$c = $t" }.ifEmpty { "They have no skills." }
            val asked = l.args.values.joinToString(" ") { (it as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty() }
            val p = Picker.named(projects.entries.toList(), asked, 10) { it.value.name }.map { "${it.key} = ${it.value.name} (project)" }
            val who = Picker.named(people, asked, 10) { it }.map { "$it (person)" }
            val rest = Picker.named(known.filter { k -> k !in people && projects.values.none { it.name == k } }, asked, 10) { it }
            // Perhaps they call it by something else than its name.
            return (p + who + rest).joinToString("\n").ifEmpty { "Nothing of theirs is called like that." + if (projects.isEmpty()) "" else " All their projects: " + projects.entries.joinToString("; ") { "${it.key} = ${it.value.name}" } }
        }

        /** Turns the codes in [p] into real ids. A code (or name) that does not exist is dropped and marked for the user. */
        fun resolve(p: SmartProposal): SmartProposal {
            val unsure = p.unsure.toMutableList()
            fun find(list: Map<String, Named>, said: String?, field: String): String? {
                val q = said?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                val hit = list[q.lowercase()] ?: list.values.firstOrNull { it.id == q || it.name.equals(q, ignoreCase = true) }
                    // One that was not in the list it got is given by name, in any spelling.
                    ?: list.values.filter { com.lifora.core.model.smart.Names.closeness(it.name, q) >= 3 }.singleOrNull()
                if (hit == null) unsure += field
                return hit?.id
            }
            // Someone they have, whom the AI wrote in the other letters.
            val who = p.person?.let { said -> if (people.any { Names.same(it, said) }) said else people.filter { Names.spelledOtherwise(it, said) }.singleOrNull() ?: said }
            return p.copy(
                person = who,
                // The Vault knows projects by name, not by the code of the list.
                secret = p.secret?.let { d -> d.project?.trim()?.lowercase()?.let { projects[it] }?.let { d.copy(project = it.name) } ?: d },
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
        /** Asks the AI through [ask] and checks its answer; one more try with more thought when its form is wrong. */
        internal suspend fun interpret(said: String, lists: Lists, today: java.time.LocalDate, ask: suspend (prompt: String, careful: Boolean) -> String): List<SmartProposal> =
            hear(said, lists, today, ask = ask).cards.map { it.second }

        /** The same in a [talk]: the AI gets what was said before and the cards as they are now, with their secrets masked. */
        internal suspend fun hear(
            said: String, lists: Lists, today: java.time.LocalDate, talk: Talk = Talk(), vault: VaultOutline? = null, talking: Boolean = false,
            hands: Hands? = null, /** Code of a skill to follow. */ follow: String? = null, /** The rules that [ask] sends. */ told: Told = Told(),
            /** How today and yesterday stand, so that a question about them needs no look. */ glance: String = "",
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
            // What is on the screen, and a password (which can only go in a login), need their rules at once. For the rest the AI asks.
            if (talk.cards.isNotEmpty()) told.open += Rule.CARDS
            told.open += talk.cards.mapNotNull { (_, p) -> Rule.entries.firstOrNull { it.kind == p.kind } }
            if (new.hidden.isNotEmpty()) told.open += Rule.LOGIN
            if (talk.seen.isNotEmpty() || talk.waiting.isNotEmpty()) told.open += Rule.CHANGE
            if (talk.waiting.any { "newSkill" in it }) told.open += Rule.TEACH
            val text = masked.text
            // What an amount may come from: these words, what is on the cards, and what was said before.
            val known = (listOf(text) + talk.cards.mapNotNull { (_, p) -> p.amountMinor?.let { BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() } } + talk.lines.filter { it.mine }.map { it.text }).joinToString("\n")
            val named = vault?.namedIn(text) ?: vault?.namedIn(talk.lines.filter { it.mine }.joinToString("\n") { it.text })
            fun lost(r: AiReading?) = new.hidden.keys - r?.actions.orEmpty().filter { it.smartKind == SmartKind.SECRET }.flatMap { a -> a.login?.fields.orEmpty().flatMap { masked.marksIn(it.value) } }.toSet()
            // Only about a login: told every time, it made a project they merely named look like something of the Vault.
            fun found() = if (Rule.LOGIN !in told.open) "" else named?.let { "\n\n(The phone looked in the Vault. This is there: ${VaultOutline(listOf(it)).lines().single()})" }.orEmpty()
            val theirs = lists.projects.entries.filter { com.lifora.core.model.smart.Names.saidIn(text, it.value.name) }.take(3)
            val projects = if (theirs.isEmpty()) "" else "\n\n(In their Projects section: ${theirs.joinToString("; ") { "${it.key} = ${it.value.name}" }})"
            // What the phone looked up, with short codes in place of the long ids.
            val codes = LinkedHashMap<String, Found>()
            fun code(f: Found): String = codes.entries.firstOrNull { it.value.type == f.type && it.value.id == f.id }?.key ?: "r${codes.size + 1}".also { codes[it] = f }
            talk.seen.forEach { code(it) }
            fun marked(s: String) = ITEM.replace(s) { m -> "[[${code(Found(m.groupValues[1], m.groupValues[2], label(m.groupValues[1], m.groupValues[3])))}]]${m.groupValues[3]}" }
            val given = marked(glance)
            val findings = StringBuilder()
            // It says so itself, or it points at something that came along.
            val there = codes.keys.filter { "[[$it]]" in given }.toSet()
            fun fromNow(r: AiReading) = given.isNotEmpty() && (r.now || r.show?.items.orEmpty().any { it.trim().trim('[', ']') in there })
            var looks = 0
            // Looks into their own lists, which are no answer to anything yet.
            var own = 0
            // The rules it asked for itself.
            val wanted = mutableSetOf<Rule>()
            suspend fun wrong(r: AiReading?) = r?.problems(known, today, talking, findings.toString())?.plus(ungrounded(r, given + findings, known, looks > 0 || fromNow(r)))
                ?.plus(r.change.map { it.ref.trim().trim('[', ']') }.filter { it !in codes }.distinct().map { "There is no item $it. Use only codes the phone gave you." })
                ?.plus(r.change.mapNotNull { c -> val f = codes[c.ref.trim().trim('[', ']')]; val act = c.kind; if (f == null || act == null) null else hands?.problem(f, act)?.let { "${c.ref}: $it" } })
                ?.plus(if (talk.cards.isEmpty()) AiReading.missed(text, r.actions).map { "The message has the amount $it, which is in no action. If something was missed, add it; if not, give the same answer again." } else emptyList())
                ?.plus(if (Rule.TEACH in wanted && looks == 0 && r.newSkill == null && r.actions.isEmpty()) listOf("They teach you a way of working: give it as newSkill, a field beside say.") else emptyList())
                ?.plus(if (!r.answers && r.actions.isEmpty() && r.more.any { Rule.of(it) in told.open }) listOf("You have the rules for ${r.more.joinToString()} already. Use them and answer now.") else emptyList())
                // What it meant to set stands in a field of its own making, or nowhere.
                ?.plus(if (r.actions.isEmpty() && r.stray.isNotEmpty()) listOf("There is no field ${r.stray.joinToString { "\"$it\"" }}. What they want added, set or called off is an action: {\"actions\":[{\"kind\":…}]}.") else emptyList())
                ?.plus(if (r.actions.isEmpty() && r.stray.isEmpty() && looks == 0 && r.onlyTalks) told.open.filter { it.kind != null && it in wanted }.map { "You asked for the rules of ${it.kind}, but give no such action. If they want one kept, set, moved or called off, give it now; if they only ask something, give the same answer again." } else emptyList())
                // A question comes beside the card, not in its place.
                ?.plus(if (r.ask.isNotEmpty() && r.actions.isEmpty() && looks == 0 && Rule.TEACH !in told.open && talk.cards.isEmpty() && talk.seen.isEmpty()) listOf("You ask, but give no actions. If they want something added, give it too, as good as you can make it; ask only if it still matters.") else emptyList())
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
                    append(talk.lines.takeLast(PastTalk.SENT).joinToString("\n") { (if (it.mine) "They: " else "You: ") + it.text.take(if (it.mine) 400 else 200) }).append("\n\n")
                }
                if (onScreen.isNotEmpty()) append("The cards on the screen now, with their own changes in them:\n").append(onScreen.joinToString("\n")).append("\n\n")
                if (talk.seen.isNotEmpty()) append("What you showed them, in this order:\n").append(talk.seen.joinToString("\n") { "[[${code(it)}]] ${it.label}" }).append("\n\n")
                if (talk.waiting.isNotEmpty()) append("Waiting for their yes (give it again, changed, if they correct it; \"save\":true when they agree):\n").append(talk.waiting.joinToString("\n") { "- $it" }).append("\n\n")
                append("Now they say:\n")
            }
            fun message() = before + text + projects + found() + (if (digits == BanglaLatin.digitsToAscii(text)) "" else "\n\n(The same with its numbers as digits: $digits)") + (if (letters.isEmpty()) "" else "\n\n(Letters said one by one: $letters. A name or number said right after them belongs to the same value: \"এম কে হাসান\" is mkhasan)")
            suspend fun open(skill: String) = hands?.skill(skill)?.let { findings.append("\n\nThe skill $skill, which you follow now:\n").append(it) }
            fun withFindings(end: String) = (if (given.isEmpty() || told.sorts != null && Rule.KNOW !in told.open) "" else "${AiShare.APP_NOW}$given${AiShare.THEY_SAY}") + message() + (if (findings.isEmpty()) "" else "\n\n---\nThe phone looked for you:$findings\n\n$end")
            if (follow != null) open(follow)
            val opened = mutableSetOf(follow)
            // First the AI sorts it, in a very small request; what is about the cards or things on the screen needs all of it anyway.
            if (told.sortFirst && follow == null && talk.cards.isEmpty() && talk.seen.isEmpty() && talk.waiting.isEmpty()) {
                told.sorting = true
                told.step = AiStep.SORT
                val sorts = Sort.read(ask(message(), false))?.filter { talking || it.entry || it.rule?.kind != null }?.toSet()?.takeIf { it.isNotEmpty() }
                told.sorting = false
                told.step = AiStep.UNDERSTAND
                if (sorts != null) {
                    told.sorts = sorts
                    told.everyday = sorts.any { it.entry }
                    told.open += sorts.mapNotNull { it.rule }
                }
            }
            /** The rest of the rules after all. */
            fun all() { told.sorts = null; told.everyday = true; told.brief = false }
            var reply = ask(withFindings(GO_ON), false)
            var reading = AiReading.parse(reply, talking)
            var doubted = false
            var fixed = 0
            var adds = talk.cards.isNotEmpty() || told.sorts?.any { it.entry } == true
            // What it gave to remember or forget before it had the rest it needed.
            val early = ArrayList<AiReading>()
            suspend fun again(end: String = GO_ON, careful: Boolean = false) {
                // The short rules say how to answer, too.
                told.everyday = adds || told.brief && told.open.none { it.code != null }
                told.step = if (looks > 0) AiStep.ANSWER else AiStep.RULES
                reply = ask(withFindings(end), careful)
                reading = AiReading.parse(reply, talking)
            }
            while (true) {
                val r = reading
                val sorts = r?.actions.orEmpty().mapNotNull { it.smartKind }.toSet()
                if (r != null && (r.adds || sorts.any { k -> Rule.entries.none { it.kind == k } })) adds = true
                // The rules it asks for, or needs for what it gave.
                val missing = r?.more.orEmpty().mapNotNull { Rule.of(it) }.filter { talking || it.kind != null || it == Rule.ALL } + Rule.entries.filter { it.kind in sorts } - told.open
                wanted += r?.more.orEmpty().mapNotNull { Rule.of(it) }
                if (Rule.ALL in missing) { all(); adds = true }
                // Something of a sort whose rules it did not have.
                val beyond = told.sorts?.let { have -> r?.adds == true && have.none { it.entry } || sorts.any { k -> Sort.of(k)?.let { it !in have } == true } } == true
                if (beyond) all()
                val skill = r?.skill?.trim()?.takeIf { it.isNotEmpty() && it !in opened }
                if (hands != null && r != null && (r.look.isNotEmpty() || skill != null) && looks + own <= LOOKS) {
                    val names = skill == null && r.look.all { it.tool.trim() in OWN }
                    // It goes on with what it was at, now that it knows the name.
                    if (names) { own++; adds = adds || told.everyday } else looks++
                    early += r
                    if (skill != null) { opened += skill; if (open(skill) == null) findings.append("\n\nThere is no skill $skill.") }
                    r.look.take(6).forEach { l ->
                        val result = runCatching { hands.look(whole(l, codes)) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else "This could not be looked up." }
                        findings.append("\n\n${l.tool} ${l.args}:\n").append(marked(result.take(12_000)))
                    }
                    told.open += missing
                    if (!names && !told.brief) told.open += Rule.ANSWER
                    again(if (looks + own > LOOKS) "You cannot look up more. Answer now, and say so if something is missing." else GO_ON)
                    continue
                }
                if (r != null && (missing.isNotEmpty() || beyond || adds && !told.everyday)) {
                    early += r
                    told.open += missing
                    again()
                    continue
                }
                // An answer about their data without having looked is a guess, unless it says itself that it is not about that.
                if (hands != null && r != null && r.onlyTalks && r.stray.isEmpty() && told.open.none { it in wanted } && !r.chat && told.sorts?.all { it == Sort.TALK || it == Sort.REMEMBER || it == Sort.LOCK } != true && !fromNow(r) && looks == 0 && (named == null || Rule.LOGIN !in told.open) && !doubted) {
                    doubted = true
                    told.step = AiStep.CHECK
                    reply = ask("${withFindings("")}\n\n---\nYour earlier answer:\n${reply.take(2_500)}\n\nYou have looked nothing up. If this answer says anything about what is in the app (tasks, money, a day, what was or was not done…) or about something said earlier that you do not have, or they asked for it, give a look now. If they told of something to keep, spend, buy or do, give its actions. If neither, give the same answer again with \"chat\":true.", true)
                    AiReading.parse(reply, talking)?.let { reading = it }
                    continue
                }
                val problems = wrong(r) ?: listOf("It was not one valid JSON object in the asked form.")
                // Once is enough for what is only untidy; twice for what could not be used at all.
                if (problems.isEmpty() || fixed >= if (r == null || r.actions.any { it.smartKind == null }) 2 else 1) break
                fixed++
                told.step = AiStep.CHECK
                // Nothing to go on: every rule for entries goes along now. Not when it was answering a question: then only the form was wrong.
                val answering = looks > 0 && !adds && r?.actions.orEmpty().isEmpty()
                if (!answering && (r == null || r.actions.isEmpty() && !r.answers)) all()
                // Told exactly what was wrong.
                reply = ask("${withFindings("")}\n\n---\nYour earlier answer:\n${reply.take(2_500)}\n\nProblems with it:\n- ${problems.joinToString("\n- ")}\nGive the corrected JSON object only.", !answering || fixed > 1)
                // A correction that cannot be read (cut off, say) does not take away the answer there was.
                AiReading.parse(reply, talking)?.let { reading = it }
            }
            val good = reading?.takeIf { r -> (r.actions.isNotEmpty() || (talking && r.answers)) && r.actions.all { it.smartKind != null } }
                ?: throw AiException(AiException.Kind.SERVER, "The AI's answer could not be read")
            fun <T> all(f: (AiReading) -> List<T>) = (early.flatMap(f) + f(good)).distinct()
            val left = lost(good).mapNotNull { masked.hidden[it]?.value }.toSet()
            val cards = good.checked(known, findings.toString()).actions.map { a ->
                val p = lists.resolve(unmask(a, masked).toProposal())
                val c = a.card?.let { n -> talk.cards.firstOrNull { it.first == n } }
                if (c == null) null to p else c.first to merge(c.second, p, a.corrected.mapValues { masked.blank(it.value) })
            // Told to save, it now and then gives the cards again as they are.
            }.let { l -> if (good.save && l.all { (id, p) -> talk.cards.any { (i, c) -> i == id && c.kind == p.kind && c.title == p.title && c.amountMinor == p.amountMinor && c.date == p.date && c.time == p.time } }) emptyList() else l } +
                // A password the AI left out is still kept for the Vault, as the phone read it.
                SecretDetect.detectAll(said).filter { d -> d.fields.any { it.type.hidden && it.value in left } }.map { d ->
                    SmartProposal(SmartKind.SECRET, 0.5, d.title, "", secret = d, unsure = listOf("title"), reasons = listOf(com.lifora.core.model.smart.Reason(com.lifora.core.model.smart.ReasonCode.AI)))
                }.map { null to it }
            val removed = good.remove.filter { n -> talk.cards.any { it.first == n } && cards.none { it.first == n } }.toSet()
            return Heard(
                // Beside a card a sentence that cannot be read is left out: the card says it all.
                say = if (cards.isNotEmpty() && AiReading.broken(good.say)) "" else masked.blank(CODE.replace(good.say, "").trim()),
                shown = good.show?.let { v ->
                    Shown(
                        masked.blank(v.title.trim()),
                        // A figure that the phone did not find is not shown as one.
                        v.facts.filter { f -> f.value.isNotBlank() && f.label.isNotBlank() && (looks > 0 || given.isNotEmpty()) && loose(f.value, given + findings + known).isEmpty() }.take(6),
                        v.items.mapNotNull { codes[it.trim().trim('[', ']')] }.distinct().take(40), v.next.map { it.trim() }.filter { it.isNotEmpty() && !AiReading.broken(it) }.distinct().take(3),
                    )
                }?.takeIf { it != Shown() },
                changes = good.change.mapNotNull { c -> codes[c.ref.trim().trim('[', ']')]?.let { f -> c.kind?.takeIf { hands?.problem(f, it) == null }?.let { act -> Change(f, act, c.day?.toString(), c.clock?.toString()) } } }
                    .filter { it.act == com.lifora.core.model.smart.AiChange.Act.DONE || it.act == com.lifora.core.model.smart.AiChange.Act.REOPEN || it.date != null || it.time != null },
                // Nothing that was hidden from the AI may end up in what is kept in the clear.
                remember = all { it.remember }.filter { masked.marksIn(it).isEmpty() }.map { it.trim() }.filter { it.isNotEmpty() }.take(5),
                mayRemember = all { it.mayRemember }.filter { masked.marksIn(it).isEmpty() }.map { it.trim() }.filter { it.isNotEmpty() },
                forget = all { it.forget }, skill = good.newSkill?.takeIf { it.complete && masked.marksIn(it.how + it.name + it.whenTo).isEmpty() }, looked = looks > 0 || fromNow(good),
                // A question without answers to choose from, beside a card that already shows what is missing, only gets in the way.
                ask = good.ask.filter { q -> (q.options + q.text).none { AiReading.broken(it) } && (q.options.size >= 2 || cards.isEmpty() && talk.cards.isEmpty()) }.take(2).map { q -> AiAsk(masked.blank(q.text.trim()), q.options.map { masked.blank(it.trim()) }.filter { it.isNotEmpty() }.distinct().take(5)) },
                cards = cards.distinctBy { it.first ?: it }, removed = removed,
                // Only cards that they have seen exactly like this are saved by a word.
                save = good.save && cards.isEmpty() && removed.isEmpty() && good.ask.isEmpty() && good.change.isEmpty() && good.newSkill == null && (talk.cards.isNotEmpty() || talk.waiting.isNotEmpty()),
            )
        }

        /** How often the AI may look things up for one answer. */
        private const val LOOKS = 4
        /** Lists up to this long go along whole; of longer ones only what the message may be about. */
        private const val FEW = 6
        /** The AI knows an item by its code only; the phone needs what it stands for. */
        private fun whole(l: com.lifora.core.model.smart.AiLook, codes: Map<String, Found>): com.lifora.core.model.smart.AiLook {
            val f = l.args.values.firstNotNullOfOrNull { v -> codes[(v as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty().trim('[', ']', ' ')] }?.takeIf { l.tool.trim() == "get_item" } ?: return l
            return l.copy(args = kotlinx.serialization.json.JsonObject(mapOf("type" to f.type, "id" to f.id).mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }))
        }

        /** All it can look up. */
        internal const val TOOLS = AssistantTools.INDEX + "\n" + PastTalk.INDEX
        /** What it can look up in the lists that were too long to go along. */
        private val OWN = setOf("find_name", "list_skills")
        private const val SOME = 12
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
            // Figures given without a look are simply not shown.
            if (!looked) return emptyList()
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

        /** The days around [now] by name, so no date has to be worked out. */
        /** The same in few words. */
        private fun near(now: LocalDateTime): String {
            val d = now.toLocalDate()
            fun name(n: Long) = d.plusDays(n).dayOfWeek.name.take(3).lowercase()
            return "yesterday ${d.minusDays(1)}, tomorrow ${name(1)} ${d.plusDays(1)}, পরশু ${name(2)} ${d.plusDays(2)}; " + (3L..7L).joinToString(", ") { "${name(it)} ${d.plusDays(it).toString().drop(5)}" }
        }

        private fun days(now: LocalDateTime): String {
            val d = now.toLocalDate()
            val names = mapOf(-2L to "গত পরশু / day before yesterday", -1L to "গতকাল / yesterday (কাল for what is done)", 0L to "আজ / today", 1L to "কাল, আগামীকাল / tomorrow", 2L to "পরশু / day after tomorrow")
            return (-2L..7L).joinToString("; ") { n ->
                val x = d.plusDays(n)
                val day = x.dayOfWeek.name.lowercase()
                names[n]?.let { "$it = $x ($day)" } ?: "next $day = $x"
            }
        }

        /** What the AI is told, from what never changes to what changes each time. */
        internal class Brief(lasting: List<String>, today: String, /** The same text by what it is, for the usage page. */ val by: Map<AiShare, String>) {
            val text = lasting.joinToString("") + today
            /** Where the parts end that are the same next time. */
            val same = lasting.runningFold(0) { n, p -> n + p.length }.drop(1)
        }

        /** Those of [fixes] (as heard → as written) whose heard form is in [text], or sounds like something in it. */
        internal fun near(fixes: Map<String, String>, text: String): Map<String, String> {
            val words = text.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
            return fixes.filter { (heard, _) ->
                val n = heard.trim().split(Regex("\\s+")).size
                heard in text || (n..n + 1).any { k -> words.windowed(k).any { com.lifora.core.model.smart.Names.closeness(it.joinToString(" "), heard) >= 2 } }
            }.entries.toList().takeLast(20).associate { it.key to it.value }
        }

        /** What the AI may know of the Vault. */
        internal fun vaultLines(vault: VaultOutline?, waiting: Boolean): String = vault?.lines()?.joinToString("\n") { "- $it" }?.ifEmpty { "(empty)" }
            ?: if (waiting) "(not read yet. The app shows them a button to let you see the names. Do not say you cannot see it, and do not guess what is there)" else "(they keep this from you, so do not ask or say anything about what is there)"

        /** Everything the AI is told: the parts that [told] names, with those of the user's lists that they need. The user's words are the message itself. */
        internal fun prompt(now: LocalDateTime, lists: Lists, habits: List<String>, rules: List<String>, defaults: List<String> = emptyList(), corrections: List<String> = emptyList(), locks: String = "none", names: List<String> = emptyList(), fixes: List<String> = emptyList(), vault: VaultOutline? = null, talking: Boolean = false, vaultWaiting: Boolean = false,
            memories: Map<String, String> = emptyMap(), skills: Map<String, String> = emptyMap(), /** What it can look up; null when it may look nothing up. */ tools: String? = null, alike: List<String> = emptyList(), remembering: Boolean = true, told: Told = Told(),
            /** What the message is about, in their words: of long lists only what fits it goes along. Null: everything. */ about: String? = null): Brief {
            fun Map<String, Lists.Named>.lines() = if (isEmpty()) "(none)" else entries.joinToString("; ") { (code, n) -> "$code = ${n.name}" + if (n.info.isBlank()) "" else " (${n.info})" }
            fun list(head: String, l: Collection<String>, line: (String) -> String = { "- $it" }) = if (l.isEmpty()) "" else "\n\n$head\n" + l.joinToString("\n", transform = line)
            if (told.sorting) return Brief(listOf(Rules.sorter(talking, skills.entries.take(FEW).map { it.value.take(70) })), "", mapOf(AiShare.RULES to Rules.sorter(talking, emptyList())))
            val everyday = told.everyday
            // Sorted: how to look or what to remember goes along by itself, and only when it is wanted.
            val apart = !everyday || told.sorts != null
            val know = apart && tools != null && Rule.KNOW in told.open && Rule.ANSWER !in told.open
            val money = everyday && told.has(Sort.MONEY)
            val login = Rule.LOGIN in told.open
            // Always the same words, so that they need not be paid in full each time: nothing of the user's or of the moment in them.
            val brief = told.brief && everyday
            val core = if (brief) Rules.brief(talking) + (if (tools == null) "" else "\nTools (dates yyyy-MM-dd, ? may be left out): ${AssistantTools.SHORT}") else Rules.core(talking) + if (everyday) (if (told.sorts == null) Rules.index(tools, remembering) + Rules.everyday() else Rules.everyday(told.sorts)) else ""
            val parts = told.open.filterNot { brief && (it == Rule.ANSWER || it == Rule.CHANGE) }.joinToString("") { Rules.of(it, talking) } + (if (know) Rules.knowOnly(tools.orEmpty()) else "") + (if (apart && Rule.KEEP in told.open) Rules.keepOnly(remembering) else "") + (if (everyday) "" else (if (login) "\n" + Rules.NAMES else "") +
                (if (tools != null && (Rule.ANSWER in told.open || Rule.TEACH in told.open)) "\n\nWhat can be looked up:\n$tools" else "") + Rules.LEFT)
            // Of a long list only what sounds like something they said; the AI can look for the rest.
            fun <T> some(l: List<T>, name: (T) -> String): List<T>? = if (about == null || l.size <= FEW) null else Picker.named(l, about, SOME, name)
            // The user's own; changes only now and then.
            val income = lists.categories.filterValues { it.info == "income" }
            fun Map<String, Lists.Named>.short() = entries.joinToString(", ") { (code, n) -> "$code ${n.name}" }.ifEmpty { "(none)" }
            val listed = if (!everyday) emptySet() else (lists.people + (lists.accounts + lists.businesses + lists.projects).values.map { it.name }).map { it.trim().lowercase() }.toSet()
            val more = names.filter { it.trim().lowercase() !in listed }
            val somePeople = if (everyday) some(lists.people) { it } else null
            val every = lists.projects.entries.toList()
            // A project may also be meant without its name: the doctor, for "মায়ের চিকিৎসা".
            val someProjects = (if (everyday) some(every) { it.value.name } else null)?.let { (it + Picker.alike(every, about.orEmpty(), SOME / 2) { p -> p.value.name }).distinct().take(SOME) }
            val someNames = if (everyday || login) some(more) { it } else null
            val skilled = tools != null && (everyday && told.sorts == null || Rule.TEACH in told.open)
            // The ones used most stand first; of the others only those that seem to fit.
            val often = if (about == null || skills.size <= FEW) skills else skills.entries.take(if (brief) 2 else SOME / 2).associate { it.key to it.value }
            val fitting = if (often.size == skills.size) emptyMap() else Picker.alike(skills.entries.filter { it.key !in often }, about.orEmpty(), SOME / 2) { it.value }.associate { it.key to it.value }
            val theirs = (if (!everyday) "" else (if (!money) "\n" else """

Accounts: ${lists.accounts.lines()}
Businesses: ${lists.businesses.lines()}
Categories for EXPENSE: ${(lists.categories - income.keys).short()}
Categories for INCOME: ${income.short()}""") + (if (somePeople != null) "" else "\nPeople: ${lists.people.joinToString(", ").ifEmpty { "(none)" }}") + (if (someProjects != null || !told.has(Sort.TASK) && !told.has(Sort.NOTE) && !told.has(Sort.PROJECT)) "" else "\nProjects: ${lists.projects.lines()}")) +
                (if (!everyday && !login || more.isEmpty() || someNames != null) "" else "\n${if (everyday) "More names" else "Names"} they use: ${more.joinToString(", ")}") +
                (if (login) "\n\nWhat is in the Vault (names and open facts; filled places hold something you may not see):\n" + vaultLines(vault, vaultWaiting) else "") +
                (if (everyday) list("The user's own standing rules, which come first:", rules) else "") +
                (if (money) list("Their defaults, filled in by the app when you leave account or business out:", defaults) else "") +
                (if (skilled) list("Their skills: ways of working they keep. When one fits, first give {\"skill\":\"s1\"}, with look if you already know what you need; you then get how it goes, and follow it within these rules.", often.map { (c, t) -> "$c = $t" }) { it } else "")
            // Chosen for these words, or true only now.
            val picked = listOfNotNull(
                somePeople?.let { "People (${it.size} of ${lists.people.size}): ${it.joinToString(", ").ifEmpty { "-" }}" },
                someProjects?.takeIf { told.has(Sort.TASK) || told.has(Sort.NOTE) || told.has(Sort.PROJECT) }?.let { "Projects (${it.size} of ${lists.projects.size}): ${it.joinToString("; ") { (c, n) -> "$c = ${n.name}" }.ifEmpty { "-" }}" },
                someNames?.let { "Names (${it.size} of ${more.size}): ${it.joinToString(", ").ifEmpty { "-" }}" },
            )
            val chosen =
                (if (picked.isEmpty()) "" else "\n\nOf these lists only what may fit what they said is here:\n" + picked.joinToString("\n") + "\n" +
                    (if (tools == null) "A project that is not here: write its name instead of a code." else "Before you ask about a project or person that is not here, or open one, look first: {\"look\":[{\"tool\":\"find_name\",\"args\":{\"name\":\"\"}}]}, with the name as it may be written.")) +
                (if (!skilled || often.size == skills.size) "" else (if (fitting.isEmpty()) "\n\n" else "\n\nMore of their skills: " + fitting.entries.joinToString("; ") { (c, t) -> "$c = $t" } + ". ") + "All ${skills.size} skills: {\"look\":[{\"tool\":\"list_skills\"}]}.")
            val learned =
                (if (everyday || login) list("Names as they were misheard before = as they are written:", fixes) else "") +
                (if (everyday) list("They corrected your earlier answers (what you gave → what they wanted). Learn what they mean and do not repeat such mistakes:", corrections) else "") +
                (if (money) list("How they filed earlier entries (also a sign of how they like titles written):", habits) else "") +
                list("What you remember about them, because they said so (use it when it helps, without reciting it):", memories.map { (c, t) -> "$c = $t" }) { it }
            val today = chosen + learned +
                (if (alike.isEmpty() || Rule.TEACH !in told.open) "" else list("They asked much the same before:", alike.map { it.take(200) }) + "\nIf this is a way of working that comes back and none of the skills covers it, finish what they ask now and also give a newSkill for it; they decide whether to keep it.") +
                (if (Rule.PHONE_LOCK in told.open) "\n\nPhone locks set now: $locks" else "") +
                "\n\nIt was said on ${now.format(DateTimeFormatter.ofPattern("EEEE yyyy-MM-dd HH:mm", Locale.US))}. Days: ${if (brief) near(now) else days(now)}." +
                // Still up after midnight: the new day has only begun.
                (if (now.hour < 4) " It is just past midnight: if they ask how today went, or what was done or was to be done today, they mean the day that just ended, ${now.toLocalDate().minusDays(1)}. Look at that day, and say which day it is." else "")
            return Brief(listOf(core, parts, theirs).filter { it.isNotEmpty() }, today,
                mapOf(AiShare.RULES to core + parts, AiShare.LISTS to theirs + chosen, AiShare.MEMORY to learned, AiShare.NOW to today.substring(chosen.length + learned.length)))
        }
    }
}
