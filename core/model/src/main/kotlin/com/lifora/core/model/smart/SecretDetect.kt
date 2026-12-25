package com.lifora.core.model.smart

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate

/**
 * One field of a [SecretDraft]: its vault field type, a label (a built-in key such as "api_key", or words) and the value,
 * already as it is typed. An empty value is one the user still has to fill in.
 */
data class SecretFieldDraft(val type: FieldType, val label: String, val value: String)

/**
 * A login / key (or facts about one) on its way to the Vault. Nothing here is ever stored as a plain record: it lives in
 * memory only until the user saves it (encrypted) or discards it.
 */
data class SecretDraft(
    val template: SecretTemplate,
    val title: String,
    val fields: List<SecretFieldDraft>,
    /** True when at least one value was transliterated from Bangla script, so the review should be shown. */
    val transliterated: Boolean = false,
    /** The user's own app, site or business it belongs to ("Lifora"); empty when it stands on its own. */
    val project: String = "",
    /** Who gave it out ("Gemini"). */
    val service: String = "",
    /** What it is used for ("Voice"). */
    val purpose: String = "",
    /** Which part of the project it goes in, when that was clear. */
    val section: SectionTemplate? = null,
    val note: String = "",
    /** The part of the project it goes in, by its name in the Vault, when the user chose one that is there. */
    val into: String = "",
    /** The user wants it next to the one that is already there, not in its place. */
    val separate: Boolean = false,
) {
    /** Something is known besides the title: a value, whose it is, or a note. */
    val hasFacts: Boolean get() = fields.any { it.value.isNotBlank() } || project.isNotBlank() || service.isNotBlank() || purpose.isNotBlank() || note.isNotBlank()
}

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
        "pin code" to "pin", "পিন কোড" to "pin", "পিন নম্বর" to "pin", "পিন নাম্বার" to "pin",
    ).map { (a, b) -> BanglaLatin.oneForm(a) to BanglaLatin.oneForm(b) }

    private val keys: List<Key> = listOf(
        Key(FieldType.USERNAME, "username", listOf("username", "ইউজারনেম", "ইউজার", "user", "login", "লগইন")),
        Key(FieldType.PASSWORD, "password", listOf("password", "pass", "পাসওয়ার্ড", "পাস")),
        Key(FieldType.PIN, "pin", listOf("pin", "পিন")),
        Key(FieldType.EMAIL, "email", listOf("email", "mail", "ইমেইল", "মেইল")),
        Key(FieldType.OTP, "otp", listOf("otp", "2fa")),
        Key(FieldType.SECRET, "key", listOf("apikey", "token", "key", "টোকেন", "কী", "কি")),
        Key(FieldType.URL, "website", listOf("url", "website", "site", "host", "server", "সার্ভার", "ওয়েবসাইট", "হোস্ট", "লিংক", "লিঙ্ক")),
    ).map { k -> k.copy(words = k.words.map { BanglaLatin.oneForm(it) }) }

    // Words between a keyword and its value that carry no value themselves.
    private val fillers = setOf(
        "is", "to", "my", "the", "a", "an", "set", "save", "=", ":",
        "হলো", "হল", "সেট", "করো", "করে", "কর", "করতে", "করবে", "করছি", "করুন", "হবে", "আমার", "এর", "টা", "দাও", "দিতে", "দিয়ে", "কে", "নামে", "নাম", "রাখো", "রাখুন",
        "হইলো", "হইল", "হচ্ছে", "হইতেছে", "দিবা", "নতুন", "এখন", "new", "now", "was", "will", "be",
    ).map { BanglaLatin.oneForm(it) }.toSet()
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
    ).map { (words, t, title) -> Triple(words.map { BanglaLatin.oneForm(it) }, t, title) }

    /** Said about a password, not a password: "পাসওয়ার্ড ভুলে গেছি", "change the password". */
    private val notValues = listOf(
        "ভুল", "চেঞ্জ", "পরিবর্তন", "বদল", "রিসেট", "লাগ", "জানি", "মনে", "নাই", "নেই", "কত", "কোথায়", "কোনটা", "যেন", "যদি", "চাই", "হারি", "দেখ", "ম্যানেজার", "সহ", "গুলা", "গুলো",
        "forgot", "forget", "change", "reset", "manager", "need", "lost", "what", "where", "when", "for", "of", "in", "on",
    ).map { BanglaLatin.oneForm(it) }
    /** The value is over here: what follows is said to the app, or is about the login. */
    private val ends = setOf(
        "সেভ", "রাখো", "রেখো", "রাইখো", "রেখে", "রাখবা", "রাখবে", "রাখ", "দিও", "দিয়ো", "ভল্টে", "ভল্ট", "এটা", "এইটা", "এটাকে", "জন্য", "আচ্ছা", "আচ্ছা।", "বুঝছো",
        "for", "in", "into", "from", "please", "keep", "store", "remember", "vault", "it", "this", "on",
    ).map { BanglaLatin.oneForm(it) }.toSet()

    /** One value found in a text and where it stands in it. */
    private class Hit(val key: Key, val said: String, val range: IntRange)

    /** Spellings of two words made one, so "নেম" never lands in the value; the case is kept for the values. */
    private fun tidy(text: String): String = collapse.fold(BanglaLatin.oneForm(text)) { t, (from, to) -> t.replace(from, to, ignoreCase = true) }

    private val keyWord: Key get() = keys.first { it.type == FieldType.SECRET }

    /** The keyword [w] is, also with a Bangla ending ("পাসওয়ার্ডটা"). */
    private fun keyFor(w: String): Key? = keys.firstOrNull { k -> k.words.any { x -> w == x || (x.length >= 3 && x !in shortWords && w.startsWith(x) && w.substring(x.length) in endings) } }

    private fun bare(token: String) = token.trim('=', ':', '.', '"', '\'', '“', '”', '(', ')')

    private val prefixes = listOf("sk-", "sk_", "pk_", "ghp_", "gho_", "github_pat_", "glpat-", "xox", "aiza", "eyj", "akia", "sbp_", "aq.")

    /** A machine-made key or token: nobody writes such a word for any other reason. */
    fun looksLikeKey(token: String): Boolean {
        val t = bare(token)
        if (t.any { it.code > 126 } || "://" in t || '@' in t || t.startsWith("www.") || '/' in t && '.' in t.substringBefore('/')) return false
        if (t.none { it.isDigit() } || t.none { it.isLetter() }) return false
        return t.length >= 20 || (t.length >= 12 && prefixes.any { t.lowercase().startsWith(it) })
    }

    /** Every value that follows its keyword in [t] (already [tidy]), in the order said, and keys standing on their own. */
    private fun hits(t: String): List<Hit> {
        val tokens = Regex("[^\\s,;।]+").findAll(t).toList()
        fun low(i: Int) = bare(tokens[i].value.lowercase())
        /** A letter of the password that is also a small word ("কে", "আর"): said between other letters. */
        fun letter(i: Int): Boolean {
            if (BanglaLatin.spelled(tokens[i].value) == null || !BanglaLatin.isKeySaid(tokens[i - 1].value)) return false
            return tokens.getOrNull(i + 1)?.let { BanglaLatin.isKeySaid(it.value) } ?: (low(i) == "কে")
        }
        fun typedOnKeys(v: String) = v.length >= 4 && v.all { it.code < 127 } && v.any { !it.isLetter() }
        val out = ArrayList<Hit>()
        var i = 0
        while (i < tokens.size) {
            val glued = Regex("^([^=:]+)[=:](.+)$").find(tokens[i].value)?.takeIf { "://" !in it.value }
            val gluedKey = glued?.let { g -> keyFor(g.groupValues[1].lowercase()) }
            if (glued != null && gluedKey != null) {
                // "password:abcd1234"
                out += Hit(gluedKey, glued.groupValues[2], tokens[i].range.first + glued.groupValues[1].length + 1..tokens[i].range.last)
                i++
                continue
            }
            val k = keyFor(low(i))
            if (k == null) {
                if (looksLikeKey(tokens[i].value)) out += Hit(keyWord, tokens[i].value, tokens[i].range)
                i++
                continue
            }
            // The words that can belong to it: up to the next keyword or "and".
            var end = i + 1
            val run = ArrayList<Int>()
            while (end < tokens.size && keyFor(low(end)) == null) {
                val spoken = run.isNotEmpty() && letter(end)
                if (low(end) in connectors && !spoken) break
                if (low(end).isNotEmpty() && (spoken || low(end) !in fillers || run.isNotEmpty())) run += end
                end++
            }
            val value = when (k.type) {
                // "কি" is also "what", "key" also an ordinary word: only something that can be a key counts.
                FieldType.SECRET -> run.take(1).filter { n -> bare(tokens[n].value).let { v -> v.length >= 8 && v.all { it.code < 127 } && v.any { it.isDigit() } } }
                FieldType.PIN, FieldType.OTP -> {
                    val first = run.firstOrNull { BanglaLatin.typed(tokens[it].value).all { c -> c.isDigit() } }
                    val digits = if (first == null) emptyList() else run.dropWhile { it != first }.takeWhile { BanglaLatin.typed(tokens[it].value).all { c -> c.isDigit() } }
                    val money = digits.isNotEmpty() && tokens.getOrNull(digits.last() + 1)?.value?.lowercase().orEmpty().let { w -> moneyWords.any { w.startsWith(it) } }
                    digits.takeIf { !money && (first == run.first() || digits.joinToString("") { n -> BanglaLatin.typed(tokens[n].value) }.length in 4..8) }.orEmpty()
                }
                else -> words(run, k, { tokens[it].value }, ::low, ::letter, ::typedOnKeys, short = low(i) in shortWords)
            }
            if (value.isNotEmpty()) {
                val r = tokens[value.first()].range.first..tokens[value.last()].range.last
                out += Hit(k, t.substring(r.first, r.last + 1), r)
                i = value.last() + 1
            } else i++
        }
        return out
    }

    /** The words of a [run] that are the user name, password, address… itself. */
    private fun words(run: List<Int>, k: Key, at: (Int) -> String, low: (Int) -> String, letter: (Int) -> Boolean, typedOnKeys: (String) -> Boolean, short: Boolean): List<Int> {
        if (run.isEmpty()) return emptyList()
        val secret = k.type == FieldType.PASSWORD
        if (secret) {
            // One word with digits or signs in it, typed on a keyboard: the rest is about something else.
            if (typedOnKeys(at(run.first()))) return run.take(1)
            // "পাসওয়ার্ড ভুলে গেছি" has none; "পাসওয়ার্ড বদলে abcd1234 দিলাম" has one.
            if (notValues.any { w -> if (w[0].code < 127) low(run.first()) == w else low(run.first()).startsWith(w) }) return run.filter { typedOnKeys(at(it)) }.take(1)
        }
        val kept = ArrayList<Int>()
        for (n in run) {
            if (kept.isNotEmpty() && !letter(n) && (low(n) in ends || low(n) in fillers || services.any { (l, _, _) -> l.any { low(n).startsWith(it) } })) break
            kept += n
            if (k.type != FieldType.USERNAME && typedOnKeys(at(n)) && kept.size == 1) break
        }
        // "পরীক্ষায় পাস করেছে": the short word alone only stands for a password with digits in it.
        if (secret && short && kept.none { n -> BanglaLatin.typed(at(n)).any { it.isDigit() } }) return emptyList()
        return kept
    }

    private val shortWords = setOf("পাস", "pass")
    private val moneyWords = listOf("টাকা", "taka", "tk", "৳", "হাজার", "লাখ", "শ")
    private val endings = listOf("টা", "টি", "টার", "টাও", "র", "ের", "ও", "খানা")

    private val strongTypes = setOf(FieldType.PASSWORD, FieldType.PIN, FieldType.SECRET, FieldType.OTP)

    /** The first login in [text]; null when there is none. */
    fun detect(text: String): SecretDraft? = detectAll(text).firstOrNull()

    /** Every login in [text]: a second password (or user name) after the first starts the next login. */
    fun detectAll(text: String): List<SecretDraft> {
        if (text.isBlank()) return emptyList()
        val t = tidy(text)
        val groups = ArrayList<MutableList<Hit>>()
        hits(t).forEach { h -> if (groups.isEmpty() || groups.last().any { it.key.type == h.key.type }) groups += mutableListOf(h) else groups.last() += h }
        var start = 0
        return groups.mapIndexedNotNull { n, g ->
            val end = if (n == groups.lastIndex) t.length else g.last().range.last + 1
            val part = t.substring(start, end).lowercase()
            start = end
            draft(g, if (groups.size == 1) t.lowercase() else part)
        }
    }

    private fun draft(found: List<Hit>, about: String): SecretDraft? {
        // Only a strong credential signal routes to the Vault: a password/pin/key, or a username with something else.
        val types = found.map { it.key.type }
        if (types.none { it in strongTypes } && !(FieldType.USERNAME in types && types.size >= 2)) return null
        val service = services.firstOrNull { (words, _, _) -> words.any { about.contains(it) } }
        var transliterated = false
        val fields = found.map { h ->
            val needsLatin = h.key.type != FieldType.TEXT
            if (needsLatin && BanglaLatin.hasBangla(h.said)) transliterated = true
            val value = when (h.key.type) {
                FieldType.PASSWORD, FieldType.PIN, FieldType.OTP, FieldType.SECRET -> BanglaLatin.typed(h.said)
                else -> if (BanglaLatin.hasBangla(h.said)) BanglaLatin.romanize(h.said) else BanglaLatin.digitsToAscii(h.said)
            }
            SecretFieldDraft(h.key.type, h.key.label, value)
        }
        val template = service?.second ?: if (types.all { it == FieldType.SECRET }) SecretTemplate.API_KEY else SecretTemplate.LOGIN
        return SecretDraft(template, service?.third ?: "Login", fields, transliterated)
    }

    /**
     * [text] as it may be sent to the AI: every password, PIN, code and key is taken out and a mark stands in its place.
     * The values stay on the phone ([hidden]: mark → what is typed) and are put back into the login the AI arranged.
     */
    class Masked(val text: String, val hidden: Map<String, SecretFieldDraft>) {
        /** [s] with the marks in it replaced by the values they stand for. */
        fun restore(s: String): String = hidden.entries.fold(s) { t, (mark, f) -> t.replace(mark, f.value, ignoreCase = true) }

        /** [s] with the marks made unreadable, for everything that is not a login. */
        fun blank(s: String): String = hidden.keys.fold(s) { t, mark -> t.replace(mark, "•••", ignoreCase = true) }
        fun marksIn(s: String): List<String> = hidden.keys.filter { s.contains(it, ignoreCase = true) }
    }

    /** [from]: marks already in use, so the new ones get other names. */
    fun mask(text: String, from: Int = 0): Masked {
        val t = tidy(text)
        val found = hits(t).filter { it.key.type in strongTypes }
        if (found.isEmpty()) return Masked(text, emptyMap())
        val hidden = LinkedHashMap<String, SecretFieldDraft>()
        val out = StringBuilder()
        var at = 0
        found.forEachIndexed { i, h ->
            // Letters, not a number: a digit would be read as an amount.
            val mark = mark(from + i)
            hidden[mark] = SecretFieldDraft(h.key.type, h.key.label, BanglaLatin.typed(h.said))
            out.append(t, at, h.range.first).append(mark)
            at = h.range.last + 1
        }
        // The same value said or pasted again elsewhere is taken out as well.
        var rest = out.append(t.substring(at)).toString()
        found.forEachIndexed { i, h -> if (h.said.length >= 4) rest = rest.replace(h.said, hidden.keys.elementAt(i)) }
        return Masked(rest, hidden)
    }

    fun mark(i: Int): String = "[[hidden" + (if (i < 26) "" else ('A' + i / 26 - 1).toString()) + ('A' + i % 26) + "]]"

    /** [text] as it may be shown and kept while a talk goes on: what is secret in it is gone for good. */
    fun veil(text: String): String = mask(text).let { it.blank(it.text) }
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
    private val pairs: List<Pair<String, String>> = listOf("\u09DC" to "r", "\u09DD" to "rh", "\u09DF" to "y")

    /** The nukta letters (ড় ঢ় য়) can be written in two ways that look the same; this is always the one-character way. */
    fun oneForm(s: String): String = s.replace("\u09A1\u09BC", "\u09DC").replace("\u09A2\u09BC", "\u09DD").replace("\u09AF\u09BC", "\u09DF")
    private const val HASANT = '\u09CD'
    private val anusvara = mapOf('ং' to "ng", 'ঃ' to "h", 'ঁ' to "")

    // The English letters as they are said (and written) in Bangla.
    private val letters = mapOf(
        "এ" to "a", "বি" to "b", "সি" to "c", "ডি" to "d", "ই" to "e", "এফ" to "f", "জি" to "g", "এইচ" to "h", "আই" to "i",
        "জে" to "j", "কে" to "k", "এল" to "l", "এম" to "m", "এন" to "n", "ও" to "o", "পি" to "p", "কিউ" to "q", "আর" to "r",
        "এস" to "s", "টি" to "t", "ইউ" to "u", "ভি" to "v", "ডাব্লিউ" to "w", "ডব্লিউ" to "w", "এক্স" to "x", "ওয়াই" to "y", "জেড" to "z",
    ).mapKeys { (k, _) -> oneForm(k) }

    /** "এইচএম" → "hm": a word made only of letter names; null for any other word. */
    internal fun spelled(word: String): String? {
        val w = oneForm(word)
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

    private val symbols = mapOf(
        "অ্যাট" to "@", "এট" to "@", "এ্যাট" to "@", "এটদারেট" to "@", "at" to "@", "ডট" to ".", "dot" to ".", "আন্ডারস্কোর" to "_", "underscore" to "_", "ড্যাশ" to "-", "ড্যাস" to "-", "হাইফেন" to "-", "dash" to "-",
        "হ্যাশ" to "#", "hash" to "#", "স্টার" to "*", "star" to "*", "ডলার" to "$", "dollar" to "$", "প্লাস" to "+", "plus" to "+",
    )
    private val digitWords = mapOf(
        "শূন্য" to "0", "জিরো" to "0", "zero" to "0", "এক" to "1", "ওয়ান" to "1", "one" to "1", "দুই" to "2", "টু" to "2", "two" to "2", "তিন" to "3", "থ্রি" to "3", "three" to "3", "চার" to "4", "ফোর" to "4", "four" to "4",
        "পাঁচ" to "5", "পাচ" to "5", "ফাইভ" to "5", "five" to "5", "ছয়" to "6", "সিক্স" to "6", "six" to "6", "সাত" to "7", "সেভেন" to "7", "seven" to "7", "আট" to "8", "এইট" to "8", "eight" to "8", "নয়" to "9", "নাইন" to "9", "nine" to "9",
    )
    private val spokenKeys = (symbols + digitWords).mapKeys { (k, _) -> oneForm(k) }

    /** One key of the keyboard said aloud: a letter's name, a digit or a sign. */
    internal fun isKeySaid(word: String): Boolean = spelled(word) != null || oneForm(word.lowercase()) in spokenKeys || digitsToAscii(word).let { d -> d.isNotEmpty() && d.all { it in '0'..'9' } }

    /**
     * What is typed for a password or code said aloud, in one piece: "এবিসি এক দুই অ্যাট" → "abc12@". One written word is
     * kept as it is (except for Bangla letters and digits).
     */
    fun typed(said: String): String {
        val words = said.trim().split(Regex("\\s+"))
        if (words.size == 1 && !hasBangla(said)) return digitsToAscii(said.trim())
        // Several plain English words are a pass phrase as written.
        if (!hasBangla(said) && words.none { it.lowercase() in spokenKeys }) return digitsToAscii(said.trim())
        return words.joinToString("") { w ->
            spokenKeys[oneForm(w.lowercase())] ?: if (hasBangla(w)) spelled(w)?.takeIf { it.length >= 2 || words.size > 1 } ?: bySound(w) else digitsToAscii(w)
        }
    }

    private fun bySound(input: String): String {
        val sb = StringBuilder()
        var s = oneForm(input)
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
