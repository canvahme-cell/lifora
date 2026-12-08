package com.lifora.core.model.smart

import java.text.Normalizer

/**
 * Spoken Bangla numbers as digits, so what the microphone heard reads like what the user would type:
 * "সাড়ে তিনশো টাকা" → "৩৫০ টাকা", "দুই হাজার পাঁচশো" → "২৫০০", "কাল সকাল নয়টায়" → "কাল সকাল ৯টায়".
 *
 * Careful on purpose: a lone small number is changed only before a unit ("দুই কেজি" → "২ কেজি"), so ordinary words
 * ("এক বন্ধু বলল", "একটা কথা") stay as they were said.
 */
object SpokenNumbers {
    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)

    // 0–99: Bangla has a separate word for each. Spelling variants the recognizer uses are listed too.
    private val BASE: Map<String, Int> = buildMap {
        val names = listOf(
            "শূন্য", "এক", "দুই", "তিন", "চার", "পাঁচ", "ছয়", "সাত", "আট", "নয়",
            "দশ", "এগারো", "বারো", "তেরো", "চৌদ্দ", "পনেরো", "ষোলো", "সতেরো", "আঠারো", "উনিশ",
            "বিশ", "একুশ", "বাইশ", "তেইশ", "চব্বিশ", "পঁচিশ", "ছাব্বিশ", "সাতাশ", "আটাশ", "উনত্রিশ",
            "ত্রিশ", "একত্রিশ", "বত্রিশ", "তেত্রিশ", "চৌত্রিশ", "পঁয়ত্রিশ", "ছত্রিশ", "সাঁইত্রিশ", "আটত্রিশ", "উনচল্লিশ",
            "চল্লিশ", "একচল্লিশ", "বিয়াল্লিশ", "তেতাল্লিশ", "চুয়াল্লিশ", "পঁয়তাল্লিশ", "ছেচল্লিশ", "সাতচল্লিশ", "আটচল্লিশ", "উনপঞ্চাশ",
            "পঞ্চাশ", "একান্ন", "বাহান্ন", "তিপ্পান্ন", "চুয়ান্ন", "পঞ্চান্ন", "ছাপ্পান্ন", "সাতান্ন", "আটান্ন", "উনষাট",
            "ষাট", "একষট্টি", "বাষট্টি", "তেষট্টি", "চৌষট্টি", "পঁয়ষট্টি", "ছেষট্টি", "সাতষট্টি", "আটষট্টি", "উনসত্তর",
            "সত্তর", "একাত্তর", "বাহাত্তর", "তিয়াত্তর", "চুয়াত্তর", "পঁচাত্তর", "ছিয়াত্তর", "সাতাত্তর", "আটাত্তর", "উনআশি",
            "আশি", "একাশি", "বিরাশি", "তিরাশি", "চুরাশি", "পঁচাশি", "ছিয়াশি", "সাতাশি", "অষ্টাশি", "উননব্বই",
            "নব্বই", "একানব্বই", "বিরানব্বই", "তিরানব্বই", "চুরানব্বই", "পঁচানব্বই", "ছিয়ানব্বই", "সাতানব্বই", "আটানব্বই", "নিরানব্বই",
        )
        names.forEachIndexed { i, n -> put(nfc(n), i) }
        listOf(
            "দু" to 2, "ছ" to 6, "ছয়" to 6, "নয়" to 9, "এগার" to 11, "তের" to 13, "পনের" to 15, "ষোল" to 16,
            "ষোলো" to 16, "সতের" to 17, "আঠার" to 18, "কুড়ি" to 20, "কুড়ি" to 20, "তিরিশ" to 30, "বায়ান্ন" to 52, "উনাশি" to 79,
        ).forEach { (n, v) -> put(nfc(n), v) }
    }

    private val SCALE: Map<String, Long> = mapOf("হাজার" to 1_000L, "লাখ" to 100_000L, "লক্ষ" to 100_000L, "কোটি" to 10_000_000L)
        .mapKeys { nfc(it.key) }
    /** Words for a fraction said before a number: সাড়ে (+½), দেড় (1½), আড়াই (2½), পৌনে (−¼), সোয়া (+¼). */
    private val HALF = nfc("সাড়ে")
    private val QUARTER_LESS = nfc("পৌনে")
    private val QUARTER_MORE = nfc("সোয়া")
    private val ONE_AND_HALF = nfc("দেড়")
    private val TWO_AND_HALF = nfc("আড়াই")
    /** "তিনশো", "তিনশ", "পাঁচশত", "একশো": a number with "hundred" joined to it. */
    private val HUNDRED_SUFFIXES = listOf("শত", "শো", "শ").map(::nfc)
    /** Words after which a lone small number is a quantity ("দুই কেজি"). */
    private val UNITS = setOf(
        "টাকা", "কেজি", "গ্রাম", "লিটার", "পিস", "হালি", "ডজন", "প্যাকেট", "বোতল", "মিনিট", "ঘণ্টা", "ঘন্টা", "দিন", "সপ্তাহ", "মাস", "বছর",
        "বার", "জন", "কাপ", "গ্লাস", "কার্টন", "বস্তা", "মণ", "ফুট", "মিটার", "তারিখ",
    ).map(::nfc).toSet()
    /** Times of day: "সকাল নয়টা" → "সকাল ৯টা". */
    private val TIME_WORDS = setOf("সকাল", "দুপুর", "বিকাল", "বিকেল", "সন্ধ্যা", "রাত", "ভোর").map(::nfc).toSet()
    /** Clock suffixes joined to a number: "নয়টায়", "চারটার", "পাঁচটা". */
    private val CLOCK_SUFFIXES = listOf("টায়", "টার", "টা").map(::nfc)

    private val BN_DIGITS = "০১২৩৪৫৬৭৮৯"

    private fun digits(n: Long, bangla: Boolean): String = n.toString().let { s -> if (bangla) s.map { BN_DIGITS[it - '0'] }.joinToString("") else s }

    /** A single word worth this much as a number part: a 0–99 word, or one with শো (hundred) joined to it. */
    private fun wordValue(w: String): Long? {
        BASE[w]?.let { return it.toLong() }
        for (suf in HUNDRED_SUFFIXES) {
            if (w.length > suf.length && w.endsWith(suf)) {
                val head = w.dropLast(suf.length)
                if (head == ONE_AND_HALF) return 150
                if (head == TWO_AND_HALF) return 250
                BASE[head]?.let { if (it in 1..99) return it * 100L }
            }
        }
        return null
    }

    private data class Parsed(val value: Long, val words: Int, val hasScale: Boolean)

    /**
     * Reads a number from [words] starting at [start]: "দুই হাজার পাঁচশো পঞ্চাশ" (2550), "সাড়ে তিন হাজার" (3500),
     * "দেড় লাখ" (150000). Null when no number starts there.
     */
    private fun parse(words: List<String>, start: Int): Parsed? {
        var i = start
        var total = 0L
        var current = 0L
        var used = 0
        var hasScale = false
        // A fraction word applies to the next number with a scale ("সাড়ে তিন হাজার" = 3½ × 1000).
        var fraction: String? = null
        var fractionAt = -1
        var totalBefore = 0L
        while (i < words.size) {
            val w = words[i]
            when {
                (w == HALF || w == QUARTER_LESS || w == QUARTER_MORE) && fraction == null && current == 0L -> { fraction = w; fractionAt = i; totalBefore = total; i++; used++ }
                (w == ONE_AND_HALF || w == TWO_AND_HALF) && current == 0L && i + 1 < words.size && SCALE[words[i + 1]] != null -> {
                    val scale = SCALE.getValue(words[i + 1])
                    total += if (w == ONE_AND_HALF) scale * 3 / 2 else scale * 5 / 2
                    hasScale = true
                    i += 2; used += 2
                }
                wordValue(w) != null -> {
                    val v = wordValue(w)!!
                    // Two plain numbers in a row ("দুই তিন দিন") are two numbers, not one.
                    if (current != 0L && (current % 100 != 0L || v >= 100)) break
                    if (v >= 100 && fraction != null) {
                        current += applyFraction(v, 100, fraction); fraction = null
                    } else {
                        current += v
                    }
                    if (v >= 100) hasScale = true
                    i++; used++
                }
                SCALE[w] != null && (current > 0L) -> {
                    val scale = SCALE.getValue(w)
                    total += if (fraction != null) applyFraction(current, scale, fraction).also { fraction = null } else current * scale
                    current = 0
                    hasScale = true
                    i++; used++
                }
                else -> break
            }
        }
        // A fraction word with no scale after it ("সাড়ে চারটা", "সাড়ে চার কেজি") is left as a word, with what follows it.
        if (fraction != null) return if (fractionAt == start || totalBefore == 0L) null else Parsed(totalBefore, fractionAt - start, true)
        if (used == 0) return null
        return Parsed(total + current, used, hasScale)
    }

    /** "সাড়ে তিন" × scale → 3.5 × scale; [n] may already include the hundreds (তিনশো = 300 → 350). */
    private fun applyFraction(n: Long, scale: Long, fraction: String): Long {
        val base = if (scale == 100L) n else n * scale
        val unit = if (scale == 100L) 100L else scale
        return when (fraction) {
            HALF -> base + unit / 2
            QUARTER_MORE -> base + unit / 4
            QUARTER_LESS -> base - unit / 4
            else -> base
        }
    }

    /**
     * The text with spoken numbers written as digits ([banglaDigits]: ০–৯, else 0–9). Leaves anything it is not sure of;
     * the words it does not change are kept exactly as they were (same letters, same spacing).
     */
    fun normalize(text: String, banglaDigits: Boolean = true): String {
        if (text.isBlank()) return text
        val tokens = Regex("""[\p{L}\p{M}]+|[^\p{L}\p{M}]+""").findAll(text).map { it.value }.toList()
        // Where each word is among the tokens, and its comparable (NFC) form.
        val at = tokens.indices.filter { tokens[it].first().isLetter() }
        val words = at.map { nfc(tokens[it]) }
        // A number is read only across plain spaces, never across a comma or full stop.
        val joined = BooleanArray(words.size) { w -> w + 1 < words.size && (at[w] + 1 until at[w + 1]).all { tokens[it].isBlank() } }
        val out = StringBuilder()
        var t = 0
        var w = 0
        while (t < tokens.size) {
            if (w >= at.size || t < at[w]) { out.append(tokens[t]); t++; continue }
            val tok = tokens[t]
            val time = clock(words[w], words.getOrNull(w - 1))
            if (time != null) {
                out.append(digits(time.first, banglaDigits)).append(likeOriginal(tok, time.second))
                t++; w++
                continue
            }
            var end = w
            while (end < words.lastIndex && joined[end]) end++
            val p = parse(words.subList(w, end + 1), 0)
            val next = words.getOrNull(w + (p?.words ?: 0))
            val sure = p != null && p.value > 0 && (p.hasScale || p.value >= 10 || p.words > 1 || (next != null && next in UNITS))
            if (p != null && sure) {
                out.append(digits(p.value, banglaDigits))
                val last = at[w + p.words - 1]
                t = last + 1
                w += p.words
            } else {
                out.append(tok); t++; w++
            }
        }
        return out.toString()
    }

    /** [s] (NFC, with separate dots) written like [original]: joined য়/ড়/ঢ় when the original used them. */
    private fun likeOriginal(original: String, s: String): String =
        if (original.any { it == '\u09DC' || it == '\u09DD' || it == '\u09DF' }) {
            s.replace("\u09AF\u09BC", "\u09DF").replace("\u09A1\u09BC", "\u09DC").replace("\u09A2\u09BC", "\u09DD")
        } else s

    /** "নয়টায়" → (9, "টায়"); "নয়টা" only after a time of day ("সকাল নয়টা"). One to twelve. */
    private fun clock(word: String, before: String?): Pair<Long, String>? {
        for (suf in CLOCK_SUFFIXES) {
            if (word.length > suf.length && word.endsWith(suf)) {
                val n = BASE[word.dropLast(suf.length)] ?: continue
                if (n !in 1..12) return null
                val timeBefore = before != null && (before in TIME_WORDS || before == HALF || before == QUARTER_LESS || before == QUARTER_MORE)
                return if (suf == CLOCK_SUFFIXES[0] || timeBefore) n.toLong() to suf else null
            }
        }
        return null
    }
}

/**
 * Learning from the user's own corrections: when the words heard were changed by hand before use ("আলূ" → "আলু"),
 * the same change is made by itself next time. Only clear one-word swaps are learned, never rewrites.
 */
object VoiceLearning {
    private fun words(s: String) = s.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }

    /**
     * The word swaps between what was [heard] and what the user kept ([final]): same number of words, one or two
     * changed, each a real word (not a number). Empty when the text was rewritten.
     */
    fun swaps(heard: String, final: String): List<Pair<String, String>> {
        val a = words(heard)
        val b = words(final)
        if (a.isEmpty() || a.size != b.size) return emptyList()
        val changed = a.indices.filter { a[it] != b[it] }
        if (changed.isEmpty() || changed.size > 2) return emptyList()
        return changed.map { a[it] to b[it] }.filter { (x, y) ->
            x.length >= 2 && y.length >= 2 && x.any(Char::isLetter) && y.any(Char::isLetter) && !x.equals(y, ignoreCase = true)
        }
    }

    /** [text] with each learned whole word replaced. */
    fun apply(text: String, rules: Map<String, String>): String {
        if (rules.isEmpty() || text.isBlank()) return text
        return Regex("""[\p{L}\p{M}\p{N}]+""").replace(text) { m -> rules[m.value] ?: m.value }
    }
}
