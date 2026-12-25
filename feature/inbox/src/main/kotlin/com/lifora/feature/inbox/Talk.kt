package com.lifora.feature.inbox

import com.lifora.core.ai.Understanding
import com.lifora.core.model.smart.AiAsk
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.model.smart.withName
import javax.inject.Inject
import javax.inject.Singleton

/** One message of the talk. What the user typed is kept without its passwords. */
data class TalkLine(val id: Int, val mine: Boolean, val text: String)

/** The talk with Lifora on the capture screen: what was said, the cards that came of it, and what it still asks. */
data class Talk(val lines: List<TalkLine> = emptyList(), val cards: List<Understood> = emptyList(), val asks: List<AiAsk> = emptyList(), val next: Int = 0) {
    val started: Boolean get() = lines.isNotEmpty()

    /** The user's own words, for the Inbox. */
    val words: String get() = lines.filter { it.mine }.joinToString("\n") { it.text }

    fun said(text: String) = copy(lines = lines + TalkLine(next, true, text), asks = emptyList(), next = next + 1)

    /** The answer put in: changed cards in their places, new ones after them. */
    fun heard(h: Understanding.Heard): Talk {
        var n = next
        val changed = h.cards.mapNotNull { (id, p) -> id?.let { it to p } }.toMap()
        val kept = cards.filter { it.id !in h.removed }.map { c -> changed[c.id]?.let { c.copy(p = it) } ?: c }
        val new = h.cards.filter { it.first == null }.map { (_, p) -> Understood(n++, p) }
        val said = if (h.say.isBlank()) emptyList() else listOf(TalkLine(n++, false, h.say))
        // A question that is no longer open stays in the talk, so that a short answer to it still makes sense.
        return copy(lines = lines + said, cards = kept + new, asks = h.ask, next = n)
    }

    /** For the AI: the questions are part of what was said. */
    fun forAi(before: List<String>) = Understanding.Talk(lines.map { Understanding.Talk.Line(it.mine, it.text) }, cards.map { it.id to it.p }, before)

    /** The user changed a card by hand; a name they put right there is put right on the others too. */
    fun change(id: Int, p: SmartProposal): Talk {
        val before = cards.firstOrNull { it.id == id }?.p?.namesSaid.orEmpty()
        val said = p.namesSaid.filter { (heard, right) -> before[heard] != right }
        return copy(cards = cards.map { c -> if (c.id == id) c.copy(p = p) else c.copy(p = said.entries.fold(c.p) { q, (heard, right) -> if (heard in q.names) q.withName(heard, right) else q }) })
    }
}

/**
 * Remembers the talk while the app runs, never on disk: one that was closed too early can go on, and what was just saved is
 * known in the next one ("another idea for the same project"). A talk with a login in it is not kept.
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

    @Synchronized
    fun saved(cards: List<SmartProposal>, projects: Map<String, String>) {
        open = null
        cards.forEach { p ->
            val place = p.secret?.project?.takeIf { p.kind == SmartKind.SECRET } ?: p.newProject ?: p.projectId?.let { projects[it] }
            saved += System.currentTimeMillis() to listOfNotNull(p.kind.name, "\"${p.line()}\"", place?.ifBlank { null }?.let { "project \"$it\"" }).joinToString(", ")
        }
        while (saved.size > 8) saved.removeFirst()
    }

    @Synchronized
    fun justSaved(): List<String> = saved.filter { fresh(it.first) }.map { it.second }
}
