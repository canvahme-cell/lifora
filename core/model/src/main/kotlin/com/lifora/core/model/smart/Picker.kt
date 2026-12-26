package com.lifora.core.model.smart

import com.lifora.core.model.records.Concepts

/**
 * Finds, on the phone, which of the user's own names and earlier entries a message is about, so that only those go to
 * the AI and not every list in full. It decides nothing: it lets through rather too many than too few, and the AI can
 * ask for the rest.
 */
object Picker {
    private val APART = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    /** Endings of Bangla words ("সুমনকে", "দোকানের"), longest first. */
    private val ENDS = listOf("গুলোর", "গুলো", "গুলি", "দের", "য়ের", "তে", "কে", "রে", "ের", "টা", "টি", "য়", "র", "ে")

    fun words(text: String): List<String> = text.lowercase().split(APART).filter { it.isNotEmpty() }

    /** [word] without its ending, when enough of it is left. */
    fun stem(word: String): String = ENDS.firstOrNull { word.endsWith(it) && word.length - it.length >= 3 }?.let { word.removeSuffix(it) } ?: word

    /** Up to [most] of [list] whose [name], or a word of it, sounds like something in [text]; the surest first. */
    fun <T> named(list: List<T>, text: String, most: Int, name: (T) -> String): List<T> {
        val w = words(text)
        // One word said as two ("নীল কুঠি") or two as one is still the same name.
        val said = (w + w.zipWithNext { a, b -> a + b } + w.windowed(3).map { it.joinToString("") }).flatMap { listOf(it, stem(it)) }.filter { it.length >= 2 }.toSet()
        val sounds = said.flatMap(Names::sounds).toSet()
        fun sure(n: String): Int = when {
            n in said || stem(n) in said -> 3
            Names.sounds(n).any { it in sounds } -> 2
            else -> 0
        }
        return list.map { x ->
            val parts = words(name(x))
            val whole = sure(parts.joinToString(""))
            val some = if (parts.size < 2) 0 else parts.filter { it.length >= 3 && !Names.isHonorific(it) }.sumOf(::sure)
            x to if (whole > 0) 100 + whole else some
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(most).map { it.first }
    }

    /** At most [total] of [list] (newest first): up to [similar] that are about the same things as [text], best first, then the newest. */
    fun <T> closest(list: List<T>, text: String, similar: Int, total: Int, words: (T) -> String): List<T> = (alike(list, text, similar, words) + list).distinct().take(total)

    /** Up to [most] of [list] that share a word with [text], or a word that means the same; best first. */
    fun <T> alike(list: List<T>, text: String, most: Int, words: (T) -> String): List<T> {
        fun stems(s: String) = words(s).filter { it.length >= 3 && it.any(Char::isLetter) }.map(::stem).toSet()
        val said = stems(text)
        val meant = said.flatMap(Concepts::expand).map(::stem).toSet() - said
        return list.map { x -> x to stems(words(x)).sumOf { w -> if (w in said) 2 else if (w in meant) 1 else 0 } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(most).map { it.first }
    }
}
