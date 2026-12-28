package com.lifora.feature.inbox

import com.lifora.core.ai.Understanding
import com.lifora.core.ai.KeptLine
import com.lifora.core.ai.KeptTalk
import com.lifora.core.ai.TalkMessage
import com.lifora.core.model.smart.AiAsk
import com.lifora.core.model.smart.AiSkillDraft
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.model.smart.withName
import javax.inject.Inject
import javax.inject.Singleton

/** One message of the talk. What the user typed is kept without its passwords. */
data class TalkLine(
    val id: Int, val mine: Boolean, val text: String, val at: Long = System.currentTimeMillis(),
    /** The answer card under it, or something that was done. */
    val shown: com.lifora.core.ai.Shown? = null, val event: com.lifora.core.ai.TalkEvent? = null, val items: List<String> = emptyList(),
    /** About a login: not kept in the history. */
    val private: Boolean = false,
)

/** The talk with Lifora on the capture screen: what was said, the cards that came of it, and what it still asks. */
data class Talk(val lines: List<TalkLine> = emptyList(), val cards: List<Understood> = emptyList(), val asks: List<AiAsk> = emptyList(), val next: Int = 0,
    /** Under this id it is kept. */
    val thread: String = com.lifora.core.ai.TalkStore.newId(),
    /** Changes, a fact to remember and a skill that wait for the user's yes. */
    val changes: List<com.lifora.core.ai.Change> = emptyList(), val offer: String? = null, val skill: AiSkillDraft? = null, val skillOffered: Boolean = false,
) {
    val started: Boolean get() = lines.isNotEmpty()

    /** The user's own words, for the Inbox. */
    val words: String get() = lines.filter { it.mine }.joinToString("\n") { it.text }

    fun said(text: String) = copy(lines = lines + TalkLine(next, true, text, private = "•••" in text || cards.any { it.p.kind == SmartKind.SECRET }), asks = emptyList(), offer = null, next = next + 1)

    /** Something was done. */
    fun did(event: com.lifora.core.ai.TalkEvent, items: List<String>, private: Boolean = false) = copy(lines = lines + TalkLine(next, false, "", event = event, items = items, private = private), next = next + 1)

    /** The items of the last answer cards, which "the first one" may mean. */
    val seen: List<com.lifora.core.ai.Found> get() = lines.mapNotNull { it.shown }.takeLast(2).flatMap { it.items }.distinctBy { it.type to it.id }

    private fun waiting(): List<String> = changes.map { c -> "change: ${c.act} ${c.item.label}" + listOfNotNull(c.date, c.time).joinToString("") { " $it" } } +
        listOfNotNull(skill?.let { "newSkill: name \"${it.name}\", when \"${it.whenTo}\", how \"${it.how}\"" })

    /** The answer put in: changed cards in their places, new ones after them. */
    fun heard(h: Understanding.Heard): Talk {
        var n = next
        val changed = h.cards.mapNotNull { (id, p) -> id?.let { it to p } }.toMap()
        val kept = cards.filter { it.id !in h.removed }.map { c -> changed[c.id]?.let { c.copy(p = it) } ?: c }
        val new = h.cards.filter { it.first == null }.map { (_, p) -> Understood(n++, p) }
        val login = (kept + new).any { it.p.kind == SmartKind.SECRET }
        val said = if (h.say.isBlank() && h.shown == null) emptyList() else listOf(TalkLine(n++, false, h.say, shown = h.shown, private = login))
        // What was said about a login is not kept, only that there was one.
        val mine = if (!login) lines else lines.map { l -> if (l.mine && l.id == lines.last { it.mine }.id) l.copy(private = true) else l }
        // A question that is no longer open stays in the talk, so that a short answer to it still makes sense.
        return copy(
            lines = mine + said, cards = kept + new, asks = h.ask, next = n,
            changes = h.changes.ifEmpty { if (h.looked || h.shown != null) emptyList() else changes }, offer = h.mayRemember.firstOrNull(),
            skill = h.skill ?: skill, skillOffered = if (h.skill != null) h.offered else skillOffered,
        )
    }

    /** For the AI: the questions are part of what was said. */
    fun forAi(before: List<String>) = Understanding.Talk(
        lines.map { l -> Understanding.Talk.Line(l.mine, listOf(l.text, l.event?.let { "(${it.name.lowercase()}: ${l.items.joinToString("; ")})" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" "), l.at) },
        cards.map { it.id to it.p }, before, seen, waiting(), thread,
    )

    /** For the history. */
    fun messages() = lines.map { TalkMessage(it.mine, it.text, it.at, KeptLine(it.shown, it.event, it.items), it.private) }

    companion object {
        /** A talk out of the history. */
        fun of(k: KeptTalk): Talk {
            var n = 0
            val lines = k.lines.map { TalkLine(n++, it.mine, it.text, it.at, it.kept.shown, it.kept.event, it.kept.items) }
            return Talk(lines, k.cards.map { Understood(n++, it) }, next = n, thread = k.id)
        }
    }

    /** The user changed a card by hand; a name they put right there is put right on the others too. */
    fun change(id: Int, p: SmartProposal): Talk {
        val before = cards.firstOrNull { it.id == id }?.p?.namesSaid.orEmpty()
        val said = p.namesSaid.filter { (heard, right) -> before[heard] != right }
        return copy(cards = cards.map { c -> if (c.id == id) c.copy(p = p) else c.copy(p = said.entries.fold(c.p) { q, (heard, right) -> if (heard in q.names) q.withName(heard, right) else q }) })
    }
}

/**
 * What the next talk should know at once: one that was closed too early can go on, and what was just saved is known in it
 * ("another idea for the same project"). In memory only; the history is in [com.lifora.core.ai.TalkStore].
 */
@Singleton
class TalkMemory @Inject constructor() {
    private var open: Pair<Long, Talk>? = null
    private val saved = ArrayDeque<Pair<Long, String>>()

    private fun fresh(at: Long) = System.currentTimeMillis() - at < 30 * 60_000

    @Synchronized
    fun leave(t: Talk) { if (t.started) open = if (t.cards.isNotEmpty() && t.cards.none { it.p.kind == SmartKind.SECRET }) System.currentTimeMillis() to t else null }

    @Synchronized
    fun left(): Talk? = open?.takeIf { fresh(it.first) }?.second

    @Synchronized
    fun take(): Talk? = left().also { open = null }

    /** The open talk, if it is the one kept under [thread]: it may have more in it than the history. */
    @Synchronized
    fun take(thread: String): Talk? = left()?.takeIf { it.thread == thread }?.also { open = null }

    @Synchronized
    fun saved(cards: List<SmartProposal>, projects: Map<String, String>) {
        open = null
        cards.forEach { p ->
            val place = p.secret?.project?.takeIf { p.kind == SmartKind.SECRET } ?: p.newProject ?: p.projectId?.let { projects[it] }
            saved += System.currentTimeMillis() to listOfNotNull(p.kind.name, "\"${p.line()}\"", place?.ifBlank { null }?.let { "project \"$it\"" }).joinToString(", ")
        }
        while (saved.size > 8) saved.removeFirst()
    }

    /** It was taken back: the next talk must not build on it. */
    @Synchronized
    fun undone(p: SmartProposal) { saved.removeAll { "\"${p.line()}\"" in it.second } }

    @Synchronized
    fun justSaved(): List<String> = saved.filter { fresh(it.first) }.map { it.second }
}
