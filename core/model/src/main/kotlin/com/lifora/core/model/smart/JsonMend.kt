package com.lifora.core.model.smart

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads JSON in which the AI made a slip of the pen: a quote or a bracket left out or given twice, a backslash before a
 * letter that needs none, a quote inside a sentence. What it wrote is all there, so nobody needs to be asked again.
 * A reply that was cut off is not mended: part of what they said would be lost without a word.
 */
internal object JsonMend {
    private class CutOff : Exception()

    /** The object that starts at the first brace of [text]; null when it cannot be told what was meant. */
    fun read(text: String): JsonObject? = runCatching {
        val r = Reader(text, text.indexOf('{').also { if (it < 0) return null })
        val first = r.obj(root = true)
        // Several objects one after the other are one answer, as long as they do not say the same thing twice.
        generateSequence { r.next('{')?.let { r.obj(root = true) } }.fold(first) { all, o -> if (all.keys.any { it in o }) return null else JsonObject(all + o) }
    }.getOrNull()

    private class Reader(val s: String, var i: Int) {
        private var open = 0

        /** The end was reached with something still open. One bracket after a finished part is a slip; anything else was cut off. */
        private fun <T> unclosed(it: T): T = if (++open > 1 || s.trimEnd().last() !in "}]") throw CutOff() else it

        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun after(from: Int) = s.drop(from).trimStart()

        /** Goes to the next [c], when there is one. */
        fun next(c: Char): Char? = s.indexOf(c, i).takeIf { it >= 0 }?.let { i = it; c }

        fun obj(root: Boolean = false): JsonObject {
            i++
            val o = LinkedHashMap<String, JsonElement>()
            while (true) {
                skip()
                if (i >= s.length) return unclosed(JsonObject(o))
                when (s[i]) {
                    ',' -> { i++; if (after(i).isEmpty()) throw CutOff() }
                    '}' -> {
                        i++
                        // Closed too early: more of the same object follows.
                        if (!root || !MORE.containsMatchIn(s.substring(i, minOf(s.length, i + 60)))) return JsonObject(o)
                    }
                    // The list around this object ends here, so its own brace was left out; at the root it is one too many.
                    ']' -> if (root) i++ else return JsonObject(o)
                    '`' -> return JsonObject(o)
                    else -> {
                        val key = key()
                        o[key] = value(inObject = true)
                    }
                }
            }
        }

        private fun list(): JsonArray {
            i++
            val l = ArrayList<JsonElement>()
            while (true) {
                skip()
                if (i >= s.length) return unclosed(JsonArray(l))
                when (s[i]) {
                    ',' -> { i++; if (after(i).isEmpty()) throw CutOff() }
                    ']' -> { i++; return JsonArray(l) }
                    // One brace too many between two things, or the end of the list was left out.
                    '}' -> if (after(i + 1).let { it.startsWith("]") || it.startsWith(",") && it.drop(1).trimStart().startsWith("{") }) i++ else return JsonArray(l)
                    else -> l += value(inObject = false)
                }
            }
        }

        /** A name with both its quotes, one of them, or none. */
        private fun key(): String {
            val m = KEY.matchAt(s, i) ?: throw CutOff()
            i = m.range.last + 1
            return m.groupValues[1]
        }

        private fun value(inObject: Boolean): JsonElement {
            skip()
            if (i >= s.length) throw CutOff()
            return when (s[i]) {
                '{' -> obj()
                '[' -> list()
                '"' -> JsonPrimitive(string(inObject))
                else -> bare(inObject)
            }
        }

        private fun string(inObject: Boolean): String {
            i++
            val b = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                if (c == '"') {
                    if (ends(inObject)) return whole(b)
                    // Its own quote was left out, and this one opens the next name.
                    if (inObject && b.trimEnd().endsWith(',') && KEY.matchAt(s, i - 1) != null) { i--; return whole(b.trimEnd().dropLast(1)) }
                    b.append(c)
                } else if (c != '\\') b.append(c) else {
                    when (val e = s.getOrNull(i++) ?: throw CutOff()) {
                        'n' -> b.append('\n')
                        't' -> b.append('\t')
                        'r', 'b', 'f' -> Unit
                        'u' -> s.substring(i, minOf(s.length, i + 4)).takeIf { it.length == 4 }?.toIntOrNull(16)?.let { b.append(it.toChar()); i += 4 } ?: b.append(e)
                        else -> b.append(e)
                    }
                }
            }
            throw CutOff()
        }

        /** A text that took in what comes after it says nothing certain. */
        private fun whole(text: CharSequence): String = if (SWALLOWED.containsMatchIn(text)) throw CutOff() else text.toString()

        /** Whether the quote just read ends the text, or only stands in the sentence. */
        private fun ends(inObject: Boolean): Boolean {
            val rest = after(i)
            return when (rest.firstOrNull()) {
                null, '}', ']' -> true
                ',' -> if (inObject) MORE.containsMatchIn(rest.take(60)) || rest.drop(1).trimStart().firstOrNull() in setOf('}', ']') else rest.drop(1).trimStart().firstOrNull() in setOf('"', '{', '[', '}', ']')
                // The comma was left out.
                '"' -> inObject && KEY.matchAt(rest, 0) != null
                else -> false
            }
        }

        /** A number, true, false, null, or a word without quotes. */
        private fun bare(inObject: Boolean): JsonElement {
            // In an object a comma between digits belongs to the number: 1,250.
            (if (inObject) GROUPED.matchAt(s, i) else null)?.let { i = it.range.last + 1; return JsonPrimitive(BanglaLatin.digitsToAscii(it.value).replace(",", "").toDouble()) }
            val end = (i until s.length).firstOrNull { s[it] in ",}]\n" } ?: throw CutOff()
            val word = s.substring(i, end).trim().trim('"').trim()
            i = end
            return when (word) {
                "", "null" -> JsonNull
                "true", "false" -> JsonPrimitive(word == "true")
                else -> BanglaLatin.digitsToAscii(word).let { n -> n.toLongOrNull()?.let(::JsonPrimitive) ?: n.toDoubleOrNull()?.let(::JsonPrimitive) } ?: JsonPrimitive(word)
            }
        }
    }

    private val KEY = Regex("[\"']?([A-Za-z][A-Za-z_]*)[\"']?\\s*:")
    private val MORE = Regex("^\\s*,\\s*[\"']?[A-Za-z][A-Za-z_]*[\"']?\\s*:")
    private val SWALLOWED = Regex("[A-Za-z]\"?\\s*:\\s*[\\[{\"0-9]|[}\\]]\\s*,\\s*[\"{]")
    private val GROUPED = Regex("[0-9০-৯]{1,3}(,[0-9০-৯]{2,3})+(\\.[0-9০-৯]+)?(?=\\s*[,}\\]\\n])")
}
