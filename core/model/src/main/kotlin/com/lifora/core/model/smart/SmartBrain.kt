package com.lifora.core.model.smart

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.exp
import kotlin.math.ln

/**
 * A small text classifier that learns on the phone (multinomial naive Bayes over words and character pieces, so Bangla,
 * English and Banglish all work without a dictionary). Nothing leaves the phone.
 */
@Serializable
class Classifier(
    private val docs: MutableMap<String, Int> = HashMap(),
    private val tokens: MutableMap<String, MutableMap<String, Double>> = HashMap(),
    private val totals: MutableMap<String, Double> = HashMap(),
) {
    val examples: Int get() = docs.values.sum()

    fun count(label: String): Int = docs[label] ?: 0

    fun learn(text: String, label: String, weight: Double = 1.0) {
        docs[label] = (docs[label] ?: 0) + 1
        val m = tokens.getOrPut(label) { HashMap() }
        features(text).forEach { f -> m[f] = (m[f] ?: 0.0) + weight; totals[label] = (totals[label] ?: 0.0) + weight }
    }

    /** Labels with probabilities, best first. Empty until something is learned. */
    fun predict(text: String): List<Pair<String, Double>> {
        if (docs.isEmpty()) return emptyList()
        val feats = features(text)
        val vocab = tokens.values.flatMap { it.keys }.toSet().size.coerceAtLeast(1)
        val n = docs.values.sum().toDouble()
        val logs = docs.keys.associateWith { label ->
            val m = tokens[label].orEmpty()
            val total = totals[label] ?: 0.0
            ln((docs[label] ?: 0) / n) + feats.sumOf { f -> ln(((m[f] ?: 0.0) + 1.0) / (total + vocab)) }
        }
        val max = logs.values.max()
        val expd = logs.mapValues { exp(it.value - max) }
        val sum = expd.values.sum()
        return expd.map { it.key to it.value / sum }.sortedByDescending { it.second }
    }

    companion object {
        fun features(text: String): List<String> {
            val t = SmartRules.latinDigits(text).lowercase().replace(Regex("""\d+([.,]\d+)?"""), " # ")
            val words = t.split(Regex("""[\s,.;:!?()"'।/\-]+""")).filter { it.isNotBlank() }
            val out = ArrayList<String>()
            words.forEach { w ->
                out += "w:$w"
                val p = "<$w>"
                if (p.length > 4) for (i in 0..p.length - 3) out += "c:" + p.substring(i, i + 3)
            }
            words.zipWithNext().forEach { (a, b) -> out += "b:$a $b" }
            return out
        }
    }
}

/** One suggestion for a captured note. Nothing is saved until the user accepts it. */
data class SmartProposal(
    val kind: SmartKind,
    val confidence: Double,
    val title: String,
    val body: String,
    val amountMinor: Long? = null,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val categoryKey: String? = null,
    val categoryId: String? = null,
    val accountType: String? = null,
    /** Business unit chosen in the confirm dialog (else the account's default). */
    val businessUnitId: String? = null,
    val incoming: Boolean? = null,
    /** For loans: who (read from the text). */
    val person: String? = null,
    /** Account chosen by a rule. */
    val accountId: String? = null,
    /** Why the account and the business are what they are; null until [MoneyPlace] has looked at them. */
    val accountFrom: PlaceFrom? = null,
    val businessFrom: PlaceFrom? = null,
    /** For [SmartKind.TRANSFER]: where the money arrives. */
    val toAccountId: String? = null,
    /** Which of "account" and "business" the user named themself, by the AI's reading. */
    val said: List<String> = emptyList(),
    /** The user's rule that decided this, if any. */
    val rule: SmartRule? = null,
    /** For [SmartKind.SECRET]: the parsed login to stage into the Vault. Never saved as a plain record. */
    val secret: SecretDraft? = null,
    /** Chosen by the AI: ring at the time, ring until done, DAILY / WEEKLY / MONTHLY / YEARLY, and what to buy. */
    val remind: Boolean = false,
    val keepReminding: Boolean = false,
    val repeat: String? = null,
    val items: List<BuyItem> = emptyList(),
    /** For [SmartKind.PHONE_LOCK]: when to lock, or what to call off. */
    val lock: LockAsk? = null,
    /** Ring as a full alarm rather than a notification. */
    val alarm: Boolean = false,
    /** Fields the AI was not certain of ("amount", "date"…), for the user to look at. */
    val unsure: List<String> = emptyList(),
    /** Names the AI did not know, as heard, for the user to confirm or put right. */
    val names: List<String> = emptyList(),
    /** What the user said about such names (as heard → as written), remembered when the card is saved. */
    val namesSaid: Map<String, String> = emptyMap(),
    /** The project a task, note or idea belongs to. */
    val projectId: String? = null,
    /** Things that are not there yet and are opened when this is saved, because the user wants them. */
    val newProject: String? = null,
    val newAccount: String? = null,
    /** [com.lifora.core.model.finance.AccountType] name for [newAccount]. */
    val newAccountType: String? = null,
    val newBusiness: String? = null,
    /** Nobody has decided what this is yet (the AI does; the phone does not guess). */
    val undecided: Boolean = false,
    val reasons: List<Reason> = emptyList(),
    val alternatives: List<SmartKind> = emptyList(),
) {
    val isMoney: Boolean get() = kind.isMoney
    val fromAi: Boolean get() = reasons.any { it.code == ReasonCode.AI }

    /** What must still be filled in before it can be saved: "amount", "person", "items", "account", "toAccount", "business", "login" or "title". */
    val missing: String?
        get() = when {
            kind == SmartKind.SECRET -> "login".takeIf { secret?.hasFacts != true } ?: "title".takeIf { title.isBlank() }
            kind == SmartKind.PHONE_LOCK -> if (lock == null) "time" else lock.missing()
            kind.isMoney && (amountMinor ?: 0) <= 0 -> "amount"
            isMoney && accountId == null && newAccount == null && ("account" in unsure || kind == SmartKind.TRANSFER) -> "account"
            isMoney && kind != SmartKind.TRANSFER && businessUnitId == null && newBusiness == null && businessFrom == null && "business" in unsure && "business" in said -> "business"
            // A new account can only be one side of it.
            kind == SmartKind.TRANSFER && toAccountId == null && (newAccount == null || accountId == null) -> "toAccount"
            (kind == SmartKind.LEND || kind == SmartKind.BORROW) && person.isNullOrBlank() -> "person"
            kind == SmartKind.SHOPPING && items.none { it.name.isNotBlank() } -> "items"
            title.isBlank() -> "title"
            else -> null
        }

    /** One clean line for a list or the Inbox. Never holds a login's values. */
    fun line(): String {
        val money = amountMinor?.let { "৳" + java.math.BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() }
        val things = items.joinToString(", ") { (it.name + " " + it.quantity).trim() }
        return listOfNotNull(title.trim(), things, person, money, listOfNotNull(date, time).joinToString(" ")).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    }
    /** Sure enough to be added together with others. Never the phone's lock: "in 10 minutes" is only right when it is said. */
    val confident: Boolean get() = confidence >= 0.75 && kind != SmartKind.PHONE_LOCK
}

/** The user's own rule: text containing [phrase] is always [kind] (with category / account), optionally added without asking. */
@Serializable
data class SmartRule(
    val id: String,
    val phrase: String,
    val kind: SmartKind,
    val categoryId: String? = null,
    val accountId: String? = null,
    val autoAdd: Boolean = false,
) {
    fun matches(text: String) = phrase.isNotBlank() && phrase.trim().lowercase() in text.lowercase()
}

/** "You filed this the same way 5 times: make it a rule?" */
data class RuleSuggestion(val phrase: String, val kind: SmartKind, val categoryId: String?)

/** The proposal with the name that was [heard] written as [right], everywhere it stands (never in a password). */
fun SmartProposal.withName(heard: String, right: String): SmartProposal {
    fun f(s: String) = if (heard.isBlank()) s else s.replace(heard, right)
    return copy(
        title = f(title), body = f(body), person = person?.let(::f), items = items.map { it.copy(name = f(it.name)) }, names = names - heard, namesSaid = namesSaid + (heard to right),
        secret = secret?.let { d ->
            d.copy(
                title = f(d.title), project = f(d.project), service = f(d.service), purpose = f(d.purpose), note = f(d.note),
                fields = d.fields.map { if (it.type.hidden) it else it.copy(value = f(it.value)) },
            )
        },
    )
}

/** What the user changed on a card the AI had filled in; shown to it later so the same mistake is not made again. */
@Serializable
data class Correction(
    val title: String, val kind: SmartKind, val categoryId: String? = null,
    val newTitle: String, val newKind: SmartKind, val newCategoryId: String? = null,
)

@Serializable
data class BrainState(
    val kinds: Classifier = Classifier(),
    val categories: Classifier = Classifier(),
    val seeded: Boolean = false,
    val rules: List<SmartRule> = emptyList(),
    /** phrase → "KIND|categoryId" → times accepted, to suggest rules. */
    val habits: Map<String, Map<String, Int>> = emptyMap(),
    val dismissed: Set<String> = emptySet(),
    /** "yyyyMM|B" (sorted on the phone) / "yyyyMM|A" (by AI) → items filed, for the monthly AI report. */
    val filed: Map<String, Int> = emptyMap(),
    /** Per suggested kind: where the user actually put such notes ("default", "project:<id>:IDEA", "medicine"…). */
    val places: Map<String, Classifier> = emptyMap(),
    /** Where money entries go when the user does not say. */
    val money: MoneyDefaults = MoneyDefaults(),
    /** Category id → "account|business" → times the user moved such an entry there. */
    val moved: Map<String, Map<String, Int>> = emptyMap(),
    /** The latest corrections of the AI, oldest first. */
    val corrections: List<Correction> = emptyList(),
    /** Names as they were heard → as the user writes them (the same when the user said it was right). */
    val names: Map<String, String> = emptyMap(),
)

/** Rules first, then what this phone has learned; the two are blended by how much has been learned so far. */
class SmartBrain(var state: BrainState = BrainState()) {

    fun analyze(text: String, today: LocalDate = LocalDate.now()): SmartProposal {
        // A login / key is caught first and routed to the Vault, so it never becomes a plain note or task.
        SecretDetect.detect(text)?.let { draft ->
            return SmartProposal(
                kind = SmartKind.SECRET, confidence = 0.9, title = draft.title, body = "",
                secret = draft, reasons = listOf(Reason(ReasonCode.SECRET_WORDS)),
            )
        }
        val x = SmartRules.extract(text, today)
        state.rules.firstOrNull { it.matches(text) }?.let { r ->
            val lines = SmartRules.withoutCommand(text).trim().lines().ifEmpty { listOf("") }
            return SmartProposal(
                kind = r.kind, confidence = 1.0, title = lines.first().take(80).trim(), body = lines.drop(1).joinToString("\n").trim(),
                amountMinor = x.amountMinor ?: if (r.kind.isMoney) SmartRules.bareAmount(text) else null,
                date = x.date, time = x.time, categoryKey = x.categoryKey, categoryId = r.categoryId,
                accountId = r.accountId, accountType = x.money?.provider?.name, incoming = x.money?.incoming, person = x.person,
                reasons = listOf(Reason(ReasonCode.RULE, r.phrase)), rule = r,
            )
        }
        val learned = state.kinds.predict(text).toMap()
        val n = state.kinds.examples
        // Trust learning more as examples grow (about half after 40 examples, at most 60%).
        // Clear loan words ("ধার দিলাম") beat older learning: memory trained before loans existed only knows
        // expense/income and would otherwise outvote them.
        val loanWords = x.reasons.any { it.code == ReasonCode.LOAN_WORDS }
        val w = (n / (n + 40.0)).coerceAtMost(if (loanWords) 0.25 else 0.6)
        val scores = SmartKind.entries.associateWith { k -> (1 - w) * (x.cues[k] ?: 0.0) + w * (learned[k.name] ?: 0.0) }
            .let { s -> if (x.money != null) x.cues.mapValues { it.value } + s.filterKeys { it !in x.cues } else s }
        // Money needs an amount; without one, money words alone mean a note or task.
        val ranked = scores.entries.sortedByDescending { it.value }
            .filter { !it.key.isMoney || x.amountMinor != null }
        val best = ranked.firstOrNull()?.takeIf { it.value > 0.05 }?.key ?: SmartKind.NOTE
        val total = ranked.sumOf { it.value }.takeIf { it > 0 } ?: 1.0
        val top = ranked.firstOrNull()?.value ?: 0.0
        val second = ranked.getOrNull(1)?.value ?: 0.0
        var confidence = if (x.money != null || x.reasons.any { it.code == ReasonCode.COMMAND }) 0.97 else ((top / total) * 0.6 + (top - second).coerceAtLeast(0.0) * 0.6 + if (top >= 0.6) 0.15 else 0.0).coerceIn(0.05, 0.95)
        if (best == SmartKind.NOTE && x.cues[SmartKind.NOTE] != null && n < 10) confidence = 0.4

        val reasons = x.reasons.toMutableList()
        if (w > 0.15 && (learned[best.name] ?: 0.0) > 0.6) reasons += Reason(ReasonCode.LEARNED)
        val cat = if (best == SmartKind.EXPENSE || best == SmartKind.INCOME) state.categories.predict(text).firstOrNull()?.takeIf { it.second > 0.55 && state.categories.examples >= 5 } else null
        val lines = SmartRules.withoutCommand(text).trim().lines().ifEmpty { listOf("") }
        val alternatives = (ranked.map { it.key } + listOf(SmartKind.TASK, SmartKind.NOTE, SmartKind.EXPENSE)).distinct()
            .filter { it != best && it != SmartKind.TRANSFER && (!it.isMoney || x.amountMinor != null) }.take(2)
        return SmartProposal(
            kind = best,
            confidence = confidence,
            title = lines.first().take(80).trim(),
            body = if (lines.size > 1) lines.drop(1).joinToString("\n").trim() else "",
            amountMinor = x.amountMinor,
            date = x.date,
            time = x.time,
            categoryKey = x.categoryKey,
            categoryId = cat?.first,
            accountType = x.money?.provider?.name,
            incoming = x.money?.incoming,
            person = x.person,
            reasons = reasons,
            alternatives = alternatives,
        )
    }

    /** The user accepted [kind] (and maybe a category) for [text]: learn from it. Corrections count double. */
    fun learn(text: String, kind: SmartKind, categoryId: String? = null, corrected: Boolean = false) {
        // Only the AI hears an order to lock the phone or to open a project; the word memory never guesses one.
        if (kind == SmartKind.PHONE_LOCK || kind == SmartKind.PROJECT) return
        state.kinds.learn(text, kind.name, if (corrected) 2.0 else 1.0)
        if (categoryId != null) state.categories.learn(text, categoryId, if (corrected) 2.0 else 1.0)
        val key = Phrase.phraseOf(text) ?: return
        val k = "${kind.name}|${categoryId.orEmpty()}"
        val m = state.habits[key].orEmpty()
        state = state.copy(habits = (state.habits + (key to (m + (k to (m[k] ?: 0) + 1)))).entries.toList().takeLast(400).associate { it.toPair() })
    }

    /** A rule worth suggesting: the same phrase filed the same way at least [times] times, no rule yet. */
    fun suggestion(times: Int = 5): RuleSuggestion? = state.habits.entries.firstNotNullOfOrNull { (phrase, m) ->
        if (phrase in state.dismissed || state.rules.any { it.phrase.equals(phrase, true) }) return@firstNotNullOfOrNull null
        val (k, n) = m.maxByOrNull { it.value } ?: return@firstNotNullOfOrNull null
        if (n < times || m.values.sum() - n > n / 4) return@firstNotNullOfOrNull null
        val kind = runCatching { SmartKind.valueOf(k.substringBefore('|')) }.getOrNull() ?: return@firstNotNullOfOrNull null
        RuleSuggestion(phrase, kind, k.substringAfter('|').ifEmpty { null })
    }

    /** The user put [text], suggested as [kind], at [place] ([Destination.key]). */
    fun learnPlace(text: String, kind: SmartKind, place: String) {
        val c = state.places[kind.name] ?: Classifier()
        c.learn(text, place, 2.0)
        state = state.copy(places = state.places + (kind.name to c))
    }

    /** Where notes like [text] of [kind] usually go, when the user has a clear habit (else null). */
    fun placeFor(text: String, kind: SmartKind): Destination? {
        val c = state.places[kind.name] ?: return null
        val (label, prob) = c.predict(text).firstOrNull() ?: return null
        if (label == Destination.DEFAULT || prob < 0.6 || c.count(label) < 2) return null
        return Destination.parse(label)
    }

    /** The user said how a name that was [heard] is written. */
    fun learnName(heard: String, right: String) {
        val h = heard.trim()
        val r = right.trim()
        // A name has letters and is short; anything else could be part of a login.
        if (h.isEmpty() || r.isEmpty() || h.length > 60 || r.length > 60 || (h + r).any { it.isDigit() || it in "@/\\=" }) return
        state = state.copy(names = ((state.names - h) + (h to r)).entries.toList().takeLast(200).associate { it.toPair() })
    }

    /** The user checked [now] and saved it; [before] is what the AI had made of it. A login is never remembered. */
    fun learnCheck(before: SmartProposal?, now: SmartProposal) {
        if (now.kind == SmartKind.SECRET || before?.kind == SmartKind.SECRET) return
        if (before != null && (before.kind != now.kind || before.title != now.title || before.categoryId != now.categoryId)) {
            val c = Correction(before.title, before.kind, before.categoryId, now.title, now.kind, now.categoryId)
            state = state.copy(corrections = (state.corrections - c + c).takeLast(60))
            // One word written differently that sounds nearly the same is a name (or word) that was misheard.
            val a = before.title.trim().split(Regex("\\s+"))
            val b = now.title.trim().split(Regex("\\s+"))
            val changed = if (a.size == b.size) a.indices.filter { a[it] != b[it] } else emptyList()
            changed.singleOrNull()?.takeIf { Names.closeness(a[it], b[it]) in 2..3 }?.let { learnName(a[it], b[it]) }
        }
        val cat = now.categoryId ?: return
        if ((now.kind != SmartKind.EXPENSE && now.kind != SmartKind.INCOME) || (now.accountFrom != PlaceFrom.PICKED && now.businessFrom != PlaceFrom.PICKED)) return
        val k = now.accountId.orEmpty() + "|" + now.businessUnitId.orEmpty()
        val m = state.moved[cat].orEmpty()
        state = state.copy(moved = state.moved + (cat to (m + (k to (m[k] ?: 0) + 1))))
    }

    /** A category the user keeps moving to the same place ([times] or more) and has no rule for yet. */
    fun placeOffer(times: Int = 3): PlaceOffer? = state.moved.entries.firstNotNullOfOrNull { (cat, m) ->
        val (k, n) = m.maxByOrNull { it.value } ?: return@firstNotNullOfOrNull null
        val place = Place(k.substringBefore('|').ifEmpty { null }, k.substringAfter('|').ifEmpty { null })
        PlaceOffer(cat, place).takeIf { n >= times && place.account != null && state.money.always[cat] != place }
    }

    /** Yes: [o]'s category always goes there. No: not asked again until it was moved as often once more. */
    fun answerOffer(o: PlaceOffer, yes: Boolean) {
        state = state.copy(moved = state.moved - o.categoryId, money = if (yes) state.money.copy(always = state.money.always + (o.categoryId to o.place)) else state.money)
    }

    fun countFiled(month: String, ai: Boolean) {
        val k = "$month|" + if (ai) "A" else "B"
        state = state.copy(filed = (state.filed + (k to (state.filed[k] ?: 0) + 1)).entries.sortedBy { it.key }.takeLast(24).associate { it.toPair() })
    }

    /** Items filed in [month] (yyyyMM): on the phone, and with the AI's help. */
    fun filedIn(month: String): Pair<Int, Int> = (state.filed["$month|B"] ?: 0) to (state.filed["$month|A"] ?: 0)

    fun dismiss(phrase: String) { state = state.copy(dismissed = state.dismissed + phrase) }
    fun saveRule(r: SmartRule) { state = state.copy(rules = state.rules.filter { it.id != r.id } + r) }
    fun deleteRule(id: String) { state = state.copy(rules = state.rules.filter { it.id != id }) }

    object Phrase {
        /** The words that identify a shop, person or thing: amounts, dates and commands removed, first two words kept. */
        fun phraseOf(text: String): String? {
            val words = SmartRules.withoutCommand(SmartRules.latinDigits(text)).lowercase()
                .replace(Regex("""[\d.,৳/:-]+"""), " ").split(Regex("""\s+"""))
                .filter { it.length >= 2 && it !in STOP }
            return words.take(2).joinToString(" ").takeIf { it.length >= 3 }
        }
        private val STOP = setOf("tk", "taka", "টাকা", "টাকার", "bdt", "আজ", "কাল", "today", "the", "for", "at", "in", "and", "দিয়ে", "থেকে", "এর")
    }

    fun seedStarter() {
        StarterData.examples.forEach { (t, k) -> state.kinds.learn(t, k.name, 0.5) }
    }

    fun encode(): String = JSON.encodeToString(BrainState.serializer(), state)

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        fun decode(s: String): SmartBrain = SmartBrain(runCatching { JSON.decodeFromString(BrainState.serializer(), s) }.getOrDefault(BrainState()))
    }
}
