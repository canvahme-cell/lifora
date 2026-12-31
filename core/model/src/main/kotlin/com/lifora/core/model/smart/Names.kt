package com.lifora.core.model.smart

/**
 * People's names in loan sentences: "আঃ হাকিম কে ১২০ টাকা ধার দিয়েছি", "রহিমকে", "করিমের কাছ থেকে", "Md Hakim".
 * Also matches a name to saved people across spellings (হাকিম = Hakim, আঃ হাকিম = হাকিম).
 */
object Names {
    private const val BN = "[\\u0980-\\u09E5\\u09F0-\\u09FF]"
    private val TOKEN = Regex("$BN+\\.?")
    private val HONORIFICS = setOf("আঃ", "আব্দুল", "আবদুল", "মোঃ", "মো.", "মো", "মোছাঃ", "মোসাঃ", "জনাব", "শ্রী", "ডাঃ", "ডা.", "হাজী", "md", "md.", "mr", "mr.", "mrs", "mrs.", "mst", "mst.")
    private val STOP = setOf(
        "আজ", "কাল", "গতকাল", "আগামীকাল", "পরশু", "আমি", "আমার", "আমরা", "আমাদের", "তুমি", "আপনি", "এবং", "আর", "ও", "শুধু",
        "আবার", "মাত্র", "টাকা", "ধার", "দিলাম", "নিলাম", "দিয়েছি", "নিয়েছি", "প্রায়", "সকালে", "বিকালে", "রাতে", "এই", "সেই",
        "কাছ", "কাছে", "থেকে", "এর", "হিসেবে", "জন্য", "দিয়ে", "করে",
    )
    /** Words that can stand before "কে" / "থেকে" but are not people. */
    private val NOT_NAMES = setOf("আমা", "আমি", "তোমা", "তা", "আপনা", "দোকান", "অফিস", "বাসা", "ব্যাংক", "মা", "বাবা", "থে", "এখান", "ওখান", "এ", "কা", "যা", "ও", "সে", "ওদের", "তাদের", "লো", "ব্যাং", "পকেট", "বিকাশ", "নগদ", "রকেট")

    fun isHonorific(t: String) = t.lowercase() in HONORIFICS

    /** The person in a Bangla sentence, or null. Tries "…র কাছ থেকে", then "…কে", then "… থেকে". */
    fun bangla(text: String): String? {
        Regex("(?:কাছ|কাছে)(?!$BN)").findAll(text).forEach { m -> before(text, m.range.first, possessive = true)?.let { return it } }
        Regex("কে(?!$BN)").findAll(text).forEach { m -> before(text, m.range.first, possessive = false)?.let { return it } }
        Regex("থেকে(?!$BN)").findAll(text).forEach { m -> before(text, m.range.first, possessive = false)?.let { return it } }
        return null
    }

    private fun before(text: String, end: Int, possessive: Boolean): String? {
        val head = text.substring(0, end)
        // Only the words right before the marker, on the same line and after the last comma / full stop.
        val clause = head.substringAfterLast('\n').split(',', '।', ';', '!', '?').last()
        var tokens = TOKEN.findAll(clause).map { it.value }.toList()
        if (tokens.isEmpty()) return null
        // "জাফর এর কাছে": the separate "এর" is the possessive, the name stays as written.
        val separateEr = possessive && tokens.last() == "এর"
        if (separateEr) tokens = tokens.dropLast(1)
        if (tokens.isEmpty()) return null
        tokens = tokens.takeLast(3)
        val lastStop = tokens.indexOfLast { it in STOP }
        tokens = tokens.drop(lastStop + 1)
        if (tokens.isEmpty()) return null
        if (possessive && !separateEr) {
            val last = tokens.last()
            tokens = when {
                last.endsWith("ের") && last.length > 3 -> tokens.dropLast(1) + last.dropLast(2)
                last.endsWith("র") && last.length > 2 -> tokens.dropLast(1) + last.dropLast(1)
                else -> tokens
            }
        }
        if (tokens.isEmpty()) return null
        val name = tokens.joinToString(" ")
        val core = tokens.filterNot { isHonorific(it) }
        if (core.isEmpty() || core.last() in NOT_NAMES || core.all { it in NOT_NAMES } || core.last().length < 2) return null
        return name
    }

    /** A rough sound skeleton (consonants only) for matching Bangla and English spellings of the same name. */
    fun skeleton(name: String): String {
        val words = name.lowercase().split(Regex("[\\s.]+")).filter { it.isNotEmpty() && !isHonorific(it) }
        val latin = words.joinToString("") { w -> w.map { c -> BN_LATIN[c] ?: c.toString() }.joinToString("") }
        return latin.filter { it in "bcdfghjklmnpqrstvwxyz" }
            .replace("sh", "s").replace("kh", "k").replace("gh", "g").replace("ph", "f").replace("th", "t").replace("dh", "d").replace("bh", "b").replace("ch", "c")
            .replace("z", "j").replace("v", "b").replace("w", "")
            .replace(Regex("(.)\\1+"), "$1")
    }

    /** Same person? Exact (without titles), one name inside the other, or the same sound skeleton. */
    fun same(a: String, b: String): Boolean {
        fun plain(s: String) = s.lowercase().split(Regex("[\\s.]+")).filter { it.isNotEmpty() && !isHonorific(it) }.joinToString(" ")
        val pa = plain(a)
        val pb = plain(b)
        if (pa.isEmpty() || pb.isEmpty()) return false
        if (pa == pb) return true
        if (pa.split(' ').any { it.length >= 3 && it in pb.split(' ') }) return true
        val sa = skeleton(a)
        val sb = skeleton(b)
        return sa.length >= 2 && sa == sb
    }

    /**
     * Whether [a] and [b] can be the same name heard differently: 4 the same letters, 3 the same sound, 2 nearly (a
     * speech recogniser mixes up p/f, b/v, s/ch), 1 only a word in common, 0 no.
     */
    fun closeness(a: String, b: String): Int {
        fun plain(s: String) = s.trim().lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
        val x = plain(a)
        val y = plain(b)
        if (x.isEmpty() || y.isEmpty()) return 0
        if (x.joinToString("") == y.joinToString("")) return 4
        val sa = skeleton(a)
        val sb = skeleton(b)
        if (sa.length >= 2 && sa == sb) return 3
        fun soft(s: String) = s.replace('f', 'p').replace('q', 'k').replace('c', 's').replace(Regex("(.)\\1+"), "$1")
        if (soft(sa).length >= 3 && soft(sa) == soft(sb)) return 2
        val short = if (x.size <= y.size) x else y
        val long = if (x.size <= y.size) y else x
        return if (short.any { w -> w.length >= 3 && long.any { v -> v == w || (skeleton(w).length >= 3 && soft(skeleton(v)) == soft(skeleton(w))) } }) 1 else 0
    }

    /**
     * How [word] may sound, more loosely than [skeleton] and the same for Bangla and English spelling ("জেমিনাই" and
     * Gemini, "ক্যানভা" and Canva). Only for finding what might be meant: different names can share a sound.
     */
    fun sounds(word: String): Set<String> {
        val w = word.lowercase().filter { it.isLetterOrDigit() || it in BN_LATIN }
        // English letters that are said in more than one way.
        val ways = buildSet {
            val hard = w.replace(Regex("c(?=[eiy])"), "s").replace(Regex("c(?!h)"), "k")
            add(hard)
            add(hard.replace(Regex("g(?=[eiy])"), "j"))
        }
        return ways.mapNotNull { way ->
            val latin = way.replace("\u09CD\u09AF", "").map { c -> BN_LATIN[c] ?: c.toString() }.joinToString("")
                .replace("ph", "p").replace("sh", "s").replace("ch", "s").replace(Regex("(?<=[bcdgjkt])h"), "").replace(Regex("ngg?"), "n").replace("ee", "i").replace("oo", "u")
                .map { SOFT[it] ?: it }.joinToString("").replace(Regex("(.)\\1+"), "$1")
            val bones = latin.filter { it !in "aeiouy" }.replace(Regex("(.)\\1+"), "$1")
            // So short a word needs its clear vowels too: "নাম" is not "নাইম".
            if (bones.length >= 3) bones else latin.map { if (it == 'e' || it == 'y') 'i' else it }.filter { it != 'a' && it != 'o' }.joinToString("").replace(Regex("(.)\\1+"), "$1").takeIf { it.length >= 2 }?.let { "$it~" }
        }.toSet()
    }

    /** Whether [a] and [b] are one name, written once in Bangla and once in English letters ("নাইম" and Nayeem). */
    fun spelledOtherwise(a: String, b: String): Boolean {
        fun bangla(s: String) = s.any { it in '\u0980'..'\u09FF' }
        // "মিনা" is not Amin.
        fun open(s: String) = s.trim().lowercase().firstOrNull()?.let { (BN_LATIN[it] ?: it.toString()).first() in "aeiou" }
        return bangla(a) != bangla(b) && open(a) == open(b) && sounds(a.filterNot(Char::isWhitespace)).any { it in sounds(b.filterNot(Char::isWhitespace)) }
    }

    private val SOFT = mapOf('f' to 'p', 'v' to 'b', 'w' to 'u', 'z' to 's', 'j' to 's', 'q' to 'k', 'x' to 's')

    private val BN_LATIN: Map<Char, String> = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng", 'চ' to "ch", 'ছ' to "ch", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n", 'ট' to "t", 'ঠ' to "th",
        'ড' to "d", 'ঢ' to "dh", 'ণ' to "n", 'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n", 'প' to "p", 'ফ' to "ph",
        'ব' to "b", 'ভ' to "bh", 'ম' to "m", 'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh", 'স' to "s", 'হ' to "h",
        '\u09DC' to "r", '\u09DD' to "r", '\u09DF' to "y", '\u09BC' to "", 'ৎ' to "t", 'ং' to "ng", 'ঁ' to "",
        'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "i", 'উ' to "u", 'ঊ' to "u", 'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
        'া' to "a", 'ি' to "i", 'ী' to "i", 'ু' to "u", 'ূ' to "u", 'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou", '্' to "", 'ঃ' to "",
    )

    /** Whether [said] has the name [name], by its sound ("লাইফোরার" is Lifora). Loose words in common are not enough. */
    fun saidIn(said: String, name: String): Boolean {
        if (skeleton(name).length < 3) return false
        val words = said.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
        val n = name.trim().split(Regex("\\s+")).size
        // Speech may also write one name as two words ("লাইফ ওরা").
        return (words.windowed(n) + words.windowed(n + 1)).any { closeness(it.joinToString(" "), name) >= 2 }
    }
}
