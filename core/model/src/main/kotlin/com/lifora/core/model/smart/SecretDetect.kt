package com.lifora.core.model.smart

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate

/** One parsed field for a [SecretDraft]: its vault field type, a label and the value (already romanised where needed). */
data class SecretFieldDraft(val type: FieldType, val label: String, val value: String)

/**
 * A login / key parsed from a captured line, ready to stage into the Vault editor. Nothing here is ever stored as a
 * plain record — it lives in memory only until the user saves it (encrypted) or discards it.
 */
data class SecretDraft(
    val template: SecretTemplate,
    val title: String,
    val fields: List<SecretFieldDraft>,
    /** True when at least one value was transliterated from Bangla script, so the review should be shown. */
    val transliterated: Boolean = false,
)

/**
 * Finds a credential in a spoken or typed line — "username X and password Y" — purely on the device (no AI, no
 * network), in Bangla or English. Returns null when there is no strong credential signal, so ordinary notes are left
 * alone. Values that must be Latin (username, password, email, url, keys) are transliterated from Bangla script.
 */
object SecretDetect {
    private data class Key(val type: FieldType, val label: String, val words: List<String>)

    // Multi-word spellings collapse to one token first, so a simple token scan can find them.
    private val collapse: List<Pair<String, String>> = listOf(
        "user name" to "username", "login name" to "username", "ইউজার নেম" to "ইউজারনেম", "ইউজার নাম" to "ইউজারনেম", "লগইন নাম" to "ইউজারনেম",
        "api key" to "apikey", "access token" to "token", "secret key" to "apikey", "এপিআই কী" to "apikey", "এপিআই কি" to "apikey",
        "e-mail" to "email", "ই-মেইল" to "ইমেইল", "ই মেইল" to "ইমেইল",
        "pass word" to "password", "পাস ওয়ার্ড" to "পাসওয়ার্ড", "পাসোয়ার্ড" to "পাসওয়ার্ড", "পাসয়ার্ড" to "পাসওয়ার্ড",
        "pin code" to "pin", "পিন কোড" to "pin", "পিন নম্বর" to "pin",
    )

    private val keys: List<Key> = listOf(
        Key(FieldType.USERNAME, "username", listOf("username", "ইউজারনেম", "ইউজার", "user", "login", "লগইন")),
        Key(FieldType.PASSWORD, "password", listOf("password", "pass", "পাসওয়ার্ড", "পাস")),
        Key(FieldType.PIN, "pin", listOf("pin", "পিন")),
        Key(FieldType.EMAIL, "email", listOf("email", "mail", "ইমেইল", "মেইল")),
        Key(FieldType.OTP, "otp", listOf("otp", "2fa")),
        Key(FieldType.SECRET, "key", listOf("apikey", "token", "key", "টোকেন", "কী", "কি")),
        Key(FieldType.URL, "website", listOf("url", "website", "site", "host", "server", "সার্ভার", "ওয়েবসাইট", "হোস্ট", "লিংক", "লিঙ্ক")),
    )

    // Words between a keyword and its value that carry no value themselves.
    private val fillers = setOf(
        "is", "to", "my", "the", "a", "an", "set", "save", "=", ":",
        "হলো", "হল", "সেট", "করো", "করে", "কর", "করতে", "করবে", "করছি", "করুন", "হবে", "আমার", "এর", "টা", "দাও", "দিতে", "দিয়ে", "কে", "নামে", "নাম", "রাখো", "রাখুন",
    )
    private val connectors = setOf("and", "এবং", "আর", "ও", "তারপর", "then", "আর")

    // Service hints → the best-fit vault template and a clean title.
    private val services: List<Triple<List<String>, SecretTemplate, String>> = listOf(
        Triple(listOf("github", "গিটহাব"), SecretTemplate.GITHUB, "GitHub"),
        Triple(listOf("gmail", "জিমেইল", "google", "গুগল"), SecretTemplate.EMAIL_ACCOUNT, "Gmail"),
        Triple(listOf("ubuntu", "উবুন্টু", "server", "সার্ভার", "ssh", "vps", "linux", "লিনাক্স"), SecretTemplate.SERVER, "Server"),
        Triple(listOf("wifi", "wi-fi", "ওয়াইফাই", "রাউটার", "router"), SecretTemplate.WIFI, "Wi-Fi"),
        Triple(listOf("bkash", "বিকাশ", "nagad", "নগদ", "rocket", "রকেট"), SecretTemplate.MOBILE_BANKING, "Mobile banking"),
        Triple(listOf("bank", "ব্যাংক", "card", "কার্ড"), SecretTemplate.BANK_CARD, "Bank card"),
        Triple(listOf("database", "ডাটাবেজ", "db", "postgres", "mysql", "supabase"), SecretTemplate.DATABASE, "Database"),
    )

    fun detect(text: String): SecretDraft? {
        if (text.isBlank()) return null
        var t = " ${text.lowercase()} "
        collapse.forEach { (from, to) -> t = t.replace(from, to) }
        // The original case is kept for the values; "ইউজার নেম" becomes one word so "নেম" never lands in the value.
        var raw = text
        collapse.forEach { (from, to) -> raw = raw.replace(from, to, ignoreCase = true) }

        val tokens = raw.split(Regex("[\\s,;।]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        fun keyOf(tok: String): Key? {
            val low = tok.lowercase().trim('=', ':', '.')
            return keys.firstOrNull { k -> k.words.any { it == low } }
        }
        // Walk tokens: a keyword takes the following non-filler, non-connector, non-keyword tokens as its value.
        val found = LinkedHashMap<FieldType, Pair<String, String>>() // type -> (label, value)
        var i = 0
        while (i < tokens.size) {
            val k = keyOf(tokens[i])
            if (k == null) { i++; continue }
            val value = StringBuilder()
            var j = i + 1
            while (j < tokens.size) {
                val tj = tokens[j]
                val low = tj.lowercase().trim('=', ':', '.')
                if (keyOf(tj) != null || low in connectors) break
                if (low in fillers || low == "=" || low == ":") { j++; continue }
                if (value.isNotEmpty()) value.append(' ')
                value.append(tj)
                j++
            }
            val v = value.toString().trim()
            if (v.isNotEmpty() && k.type !in found) found[k.type] = k.label to v
            i = maxOf(j, i + 1)
        }
        if (found.isEmpty()) return null
        // Only a strong credential signal routes to the Vault: a password/pin/key, or a username with something else.
        val strong = found.keys.any { it == FieldType.PASSWORD || it == FieldType.PIN || it == FieldType.SECRET || it == FieldType.OTP } ||
            (FieldType.USERNAME in found && found.size >= 2)
        if (!strong) return null

        val service = services.firstOrNull { (words, _, _) -> words.any { t.contains(it) } }
        val template = service?.second ?: SecretTemplate.LOGIN
        val title = service?.third ?: "Login"

        var transliterated = false
        val fields = found.map { (type, pair) ->
            val (label, value) = pair
            val needsLatin = type == FieldType.USERNAME || type == FieldType.PASSWORD || type == FieldType.EMAIL ||
                type == FieldType.URL || type == FieldType.SECRET || type == FieldType.OTP
            val out = if (needsLatin && BanglaLatin.hasBangla(value)) {
                transliterated = true
                BanglaLatin.romanize(value)
            } else {
                BanglaLatin.digitsToAscii(value)
            }
            SecretFieldDraft(type, label, out)
        }
        return SecretDraft(template, title, fields, transliterated)
    }
}

/** A small, on-device Bangla→Latin romaniser for login values. Rough by design — the user reviews the result. */
object BanglaLatin {
    private const val DIGITS = "০১২৩৪৫৬৭৮৯"

    fun hasBangla(s: String): Boolean = s.any { it in '\u0980'..'\u09FF' && it !in DIGITS }

    fun digitsToAscii(s: String): String = s.map { c -> DIGITS.indexOf(c).let { if (it >= 0) ('0' + it) else c } }.joinToString("")

    private val vowels = mapOf(
        'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "i", 'উ' to "u", 'ঊ' to "u", 'ঋ' to "ri",
        'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
    )
    private val signs = mapOf(
        'া' to "a", 'ি' to "i", 'ী' to "i", 'ু' to "u", 'ূ' to "u", 'ৃ' to "ri",
        'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou",
    )
    private val cons = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
        'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
        'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
        'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
        'প' to "p", 'ফ' to "ph", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
        'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh",
        'স' to "s", 'হ' to "h", 'ৎ' to "t",
    )
    // Nukta letters are two code points, so they are replaced as strings before the char-by-char pass.
    private val pairs: List<Pair<String, String>> = listOf("ড়" to "r", "ঢ়" to "rh", "য়" to "y")
    private const val HASANT = '\u09CD'
    private val anusvara = mapOf('ং' to "ng", 'ঃ' to "h", 'ঁ' to "")

    // The English letters as they are said (and written) in Bangla.
    private val letters = mapOf(
        "এ" to "a", "বি" to "b", "সি" to "c", "ডি" to "d", "ই" to "e", "এফ" to "f", "জি" to "g", "এইচ" to "h", "আই" to "i",
        "জে" to "j", "কে" to "k", "এল" to "l", "এম" to "m", "এন" to "n", "ও" to "o", "পি" to "p", "কিউ" to "q", "আর" to "r",
        "এস" to "s", "টি" to "t", "ইউ" to "u", "ভি" to "v", "ডাব্লিউ" to "w", "ডব্লিউ" to "w", "এক্স" to "x", "ওয়াই" to "y", "জেড" to "z",
    ).mapKeys { (k, _) -> k.replace("\u09AF\u09BC", "\u09DF") }

    /** "এইচএম" → "hm": a word made only of letter names; null for any other word. */
    internal fun spelled(word: String): String? {
        val w = word.replace("\u09AF\u09BC", "\u09DF")
        fun go(at: Int, out: String): String? {
            if (at == w.length) return out.ifEmpty { null }
            return letters.keys.filter { w.startsWith(it, at) }.sortedByDescending { it.length }.firstNotNullOfOrNull { go(at + it.length, out + letters[it]) }
        }
        return go(0, "")
    }

    /** Letters said one by one in [text], as said and as typed: "আর কে রহমান" → ("আর কে", "rk"). */
    fun saidLetters(text: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val run = ArrayList<String>()
        (text.split(Regex("[\\s,;।]+")) + "").forEach { w ->
            if (w.isNotEmpty() && spelled(w) != null) run += w else {
                val typed = run.joinToString("") { spelled(it).orEmpty() }
                if (typed.length >= 2) out += run.joinToString(" ") to typed
                run.clear()
            }
        }
        return out
    }

    /** Two or more letters said one after another ("এ বি সি" or "এবিসি") are letters; everything else goes by its sound. */
    fun romanize(input: String): String {
        val out = ArrayList<String>()
        val run = ArrayList<String>()
        fun flush() {
            val letters = run.joinToString("") { spelled(it).orEmpty() }
            if (letters.length >= 2) out += letters else run.forEach { out += bySound(it) }
            run.clear()
        }
        input.split(' ').forEach { w -> if (spelled(w) != null) run += w else { flush(); out += bySound(w) } }
        flush()
        return out.joinToString(" ")
    }

    private fun bySound(input: String): String {
        val sb = StringBuilder()
        var s = input
        pairs.forEach { (from, to) -> s = s.replace(from, to) }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c in cons -> {
                    sb.append(cons[c])
                    val next = s.getOrNull(i + 1)
                    // Inherent 'a' only before another consonant (not before a vowel sign, hasant, space or end).
                    if (next != null && next in cons) sb.append('a')
                }
                c in signs -> sb.append(signs[c])
                c in vowels -> sb.append(vowels[c])
                c in anusvara -> sb.append(anusvara[c])
                c == HASANT -> {} // joiner: drop (keeps the cluster tight)
                DIGITS.indexOf(c) >= 0 -> sb.append('0' + DIGITS.indexOf(c))
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}
