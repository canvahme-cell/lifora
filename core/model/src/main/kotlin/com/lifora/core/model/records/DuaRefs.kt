package com.lifora.core.model.records

import java.net.URLEncoder

/** One reference of a dua, with a page to read it on ([url]). */
data class DuaRef(val label: String, val url: String)

/**
 * Links for a dua's source line ("সহীহ বুখারী ৬৩০৬; সহীহ মুসলিম ২৭০২", "আল-কুরআন ৪৩:১৩-১৪"): each hadith opens on
 * sunnah.com by its collection and number, each ayah on quran.com. Collections sunnah.com does not number the same
 * way (e.g. Tabarani, Nasai's al-Kubra) get no direct link; [searchUrl] finds the text there instead.
 */
object DuaRefs {
    private val COLLECTIONS = listOf(
        "বুখারী" to "bukhari", "বুখারি" to "bukhari",
        "মুসলিম" to "muslim",
        "আবু দাউদ" to "abudawud", "আবূ দাউদ" to "abudawud", "আবু দাঊদ" to "abudawud",
        "তিরমিযী" to "tirmidhi", "তিরমিজি" to "tirmidhi", "তিরমিযি" to "tirmidhi",
        "ইবনে মাজাহ" to "ibnmajah", "ইবনু মাজাহ" to "ibnmajah", "ইবন মাজাহ" to "ibnmajah",
        "আহমাদ" to "ahmad",
        "আদাবুল মুফরাদ" to "adab",
        "রিয়াদুস সালেহীন" to "riyadussalihin",
    )
    // Nasai's "al-Kubra" is numbered differently from the Sunan sunnah.com has, so only the Sunan gets a link.
    private const val NASAI = "নাসাঈ"
    private const val QURAN = "কুরআন"

    private fun latin(s: String) = s.map { c -> if (c in '০'..'৯') '0' + (c - '০') else c }.joinToString("")

    fun parse(source: String): List<DuaRef> {
        val out = mutableListOf<DuaRef>()
        source.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            // Words in brackets are notes ("(সনদ নিয়ে মতভেদ আছে)"), not references.
            val main = part.substringBefore('(').trim()
            val digits = latin(main)
            when {
                QURAN in main -> {
                    Regex("""(\d{1,3}):(\d{1,3})(?:-(\d{1,3}))?""").find(digits)?.let { m ->
                        val (s, a, b) = m.destructured
                        out += DuaRef(main, "https://quran.com/$s/" + if (b.isNotEmpty()) "$a-$b" else a)
                    }
                }
                NASAI in main && "কুবরা" !in main -> number(digits).forEach { n -> out += DuaRef(label(main, n), "https://sunnah.com/nasai:$n") }
                else -> {
                    val slug = COLLECTIONS.firstOrNull { (bn, _) -> bn in main }?.second ?: return@forEach
                    number(digits).forEach { n -> out += DuaRef(label(main, n), "https://sunnah.com/$slug:$n") }
                }
            }
        }
        return out
    }

    /** "3705, 6318" → both numbers. */
    private fun number(s: String): List<String> = Regex("""\d{1,5}""").findAll(s).map { it.value }.toList()

    /** "সহীহ বুখারী ৩৭০৫, ৬৩১৮" → "সহীহ বুখারী ৩৭০৫" for the first number, and so on. */
    private fun label(part: String, n: String): String {
        val name = part.replace(Regex("""[\d০-৯,\s]+$"""), "").trim()
        val bn = n.map { c -> if (c in '0'..'9') '০' + (c - '0') else c }.joinToString("")
        return "$name $bn"
    }

    /** A search on sunnah.com for the dua's own Arabic words (without the vowel marks), to check it by its text. */
    fun searchUrl(arabic: String): String {
        val plain = arabic.replace(Regex("""[ً-ٰٟۖ-ۭـ]"""), "")
            .replace(Regex("""[^ء-ي\s]"""), " ").trim().split(Regex("""\s+""")).take(7).joinToString(" ")
        return "https://sunnah.com/search?q=" + URLEncoder.encode(plain, "UTF-8")
    }
}
