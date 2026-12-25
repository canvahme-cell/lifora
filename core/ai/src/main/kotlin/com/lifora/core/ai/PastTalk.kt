package com.lifora.core.ai

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What was said earlier. The AI gets only the last few lines of a talk ([SENT]); when it needs more it says once what it is
 * looking for, and the phone looks: first in this talk, then in the older ones. Only the lines that fit go to the AI.
 */
internal object PastTalk {
    /** So many of the last lines go with every message. */
    const val SENT = 4
    const val TOOL = "past_talk"
    const val GUIDE = "- $TOOL(words?, from?, to?): what you and they said earlier, in this talk and in older ones. words: two to five telling words of what you look for, in the language it was said in; from and to (yyyy-mm-dd) when they name a time. With neither you get the lines just before the ones you have."

    private const val BEFORE = 16
    private const val HITS = 8

    /** [here]: this whole talk. [older] gives the other talks between two days, each in the order it was said. */
    suspend fun find(here: List<Understanding.Talk.Line>, words: String, from: LocalDate?, to: LocalDate?, zone: ZoneId = ZoneId.systemDefault(), older: suspend () -> List<List<Understanding.Talk.Line>>): String {
        fun day(l: Understanding.Talk.Line) = l.at?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        fun inTime(l: Understanding.Talk.Line): Boolean = (from == null && to == null) || day(l)?.let { d -> (from == null || d >= from) && (to == null || d <= to) } == true
        val dated = from != null || to != null
        val earlier = here.dropLast(SENT)
        val asked = tokens(words)
        val out = StringBuilder()
        fun put(head: String, lines: List<Understanding.Talk.Line>) {
            if (lines.isNotEmpty()) out.append(head).append(":\n").append(lines.joinToString("\n") { (if (it.mine) "They: " else "You: ") + it.text.replace('\n', ' ').take(400) }).append("\n\n")
        }
        fun putOlder(l: List<List<Understanding.Talk.Line>>) = l.flatMap { t -> t.groupBy { day(it) }.entries }.sortedBy { it.key }.forEach { (d, lines) -> put("In an older talk, $d", lines) }

        if (asked.isEmpty()) {
            put("Earlier in this talk", earlier.filter(::inTime).takeLast(BEFORE))
            if (dated) {
                var room = 24
                // The newest talks first, as far as there is room.
                putOlder(older().map { t -> t.filter { inTime(it) && it.text.isNotBlank() } }.filter { it.isNotEmpty() }.sortedByDescending { it.last().at ?: 0 }.mapNotNull { t -> t.takeLast(room).also { room -= it.size }.takeIf { it.isNotEmpty() } })
            }
            return out.toString().trim().ifEmpty { "Nothing was said before that." }
        }

        val near = pick(listOf(earlier), asked, ::inTime)
        put("Earlier in this talk", near.lines.flatten())
        // Further back only when it is not all here already.
        if (near.best < asked.size) putOlder(pick(older(), asked, ::inTime).lines)
        if (out.isNotEmpty()) return out.toString().trim()
        if (!dated) put("No line has these words. The lines just before the ones you have", earlier.takeLast(BEFORE))
        return out.toString().trim().ifEmpty { "Nothing like that was said in the talks that are kept." }
    }

    private class Picked(val lines: List<List<Understanding.Talk.Line>>, val best: Int)

    /** The lines that fit best, each with what was answered to it (or what it answered). */
    private fun pick(talks: List<List<Understanding.Talk.Line>>, asked: Set<String>, ok: (Understanding.Talk.Line) -> Boolean): Picked {
        class Hit(val talk: Int, val line: Int, val score: Int, val at: Long)
        val hits = talks.flatMapIndexed { t, lines -> lines.mapIndexedNotNull { i, l -> if (!ok(l)) null else score(l.text, asked).takeIf { it > 0 }?.let { Hit(t, i, it, l.at ?: i.toLong()) } } }
            .sortedWith(compareByDescending<Hit> { it.score }.thenByDescending { it.at }).take(HITS)
        val lines = hits.groupBy { it.talk }.map { (t, l) ->
            val all = talks[t]
            l.flatMap { h -> listOf(h.line, if (all[h.line].mine) h.line + 1 else h.line - 1).filter { n -> n == h.line || all.getOrNull(n)?.let { it.mine != all[h.line].mine && it.text.isNotBlank() && ok(it) } == true } }.distinct().sorted().map { all[it] }
        }
        return Picked(lines, hits.maxOfOrNull { it.score } ?: 0)
    }

    private fun tokens(s: String): Set<String> = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.length >= 2 }.toSet()

    /** How many of [asked] stand in [text]; an ending more or less ("দোকানের", "দোকান") is the same word. */
    private fun score(text: String, asked: Set<String>): Int {
        val there = tokens(text)
        return asked.count { a -> there.any { w -> w == a || (minOf(a.length, w.length) >= 3 && (w.startsWith(a) || a.startsWith(w))) } }
    }
}
